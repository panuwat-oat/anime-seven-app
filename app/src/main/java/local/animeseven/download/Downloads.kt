package local.animeseven.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import androidx.media3.common.util.UnstableApi
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.animeseven.AppContainer
import local.animeseven.container
import local.animeseven.data.Episode
import java.util.concurrent.ConcurrentHashMap

/** Series fields stored with a manual download (downloads screen rows, tap -> `series/<id>`). */
data class SeriesRef(val id: Int, val slug: String, val title: String, val poster: String)

/** What the UI calls for manual downloads. All state lives in [PrefetchStatus] / [PinStore]. */
@UnstableApi
object Downloads {
    /** How long "ลบตอน N แล้ว · เลิกทำ" waits before the files are really removed. */
    const val UNDO_MS = 5_000L

    fun estimate(n: Int): Long = DownloadBudget.estimate(n)

    /** Bytes held by manual downloads (unfinished ones by estimate). */
    fun manualBytes(c: AppContainer): Long = DownloadBudget.manualBytes(c.prefetchStatus.statuses.value.values)

    fun cacheLimitBytes(c: AppContainer): Long = c.prefs.cacheLimitGb.value * 1024L * 1024L * 1024L

    fun freeDiskBytes(context: Context): Long = try {
        StatFs(context.filesDir.path).availableBytes
    } catch (e: Exception) {
        Long.MAX_VALUE
    }

    fun isMetered(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.isActiveNetworkMetered
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Queues [eps] of [series] for manual download (oldest = lowest episode number first). [allowMetered]
     * = these items may use mobile data (the user said so for this batch, or the pref is on).
     */
    fun enqueue(context: Context, series: SeriesRef, eps: List<Episode>, allowMetered: Boolean) {
        val c = context.container
        val now = System.currentTimeMillis()
        eps.sortedBy { it.ep }.forEachIndexed { i, e ->
            c.prefetchStatus.set(
                series.slug, e.ep,
                EpStatus(
                    EpState.Queued, updatedMs = now + i, playId = e.playId, url = e.url,
                    manual = true, allowMetered = allowMetered || c.prefs.downloadMetered.value,
                    seriesId = series.id, seriesTitle = series.title, poster = series.poster,
                ),
            )
        }
        reschedule(c, restartRunning = false)
    }

    fun pause(context: Context, slug: String, ep: Int) {
        val c = context.container
        c.prefetchStatus.update(slug, ep) { if (it.manual && it.state in ACTIVE) it.copy(state = EpState.Paused) else it }
        reschedule(c, restartRunning = true)
    }

    fun resume(context: Context, slug: String, ep: Int) {
        val c = context.container
        c.prefetchStatus.update(slug, ep) {
            if (it.manual && it.state == EpState.Paused) it.copy(state = EpState.Queued, updatedMs = System.currentTimeMillis()) else it
        }
        reschedule(c, restartRunning = false)
    }

    /** Failed -> queued again (lets the item use mobile data only if [allowMetered] / the pref says so). */
    fun retry(context: Context, slug: String, ep: Int, allowMetered: Boolean = false) {
        val c = context.container
        c.prefetchStatus.update(slug, ep) {
            if (it.manual && it.state == EpState.Failed) {
                it.copy(
                    state = EpState.Queued, error = "", bytes = 0L, percent = 0f, updatedMs = System.currentTimeMillis(),
                    allowMetered = it.allowMetered || allowMetered || c.prefs.downloadMetered.value,
                )
            } else it
        }
        reschedule(c, restartRunning = false)
    }

    /** Stops and forgets a queued / running / paused / failed manual download. Already cached bytes stay as ordinary (evictable) cache. */
    fun cancel(context: Context, slug: String, ep: Int) {
        val c = context.container
        val cur = c.prefetchStatus.statusFor(slug, ep) ?: return
        if (cur.state == EpState.Done) return
        c.prefetchStatus.remove(slug, ep)
        reschedule(c, restartRunning = true)
    }

    /** Removes an episode's files, pins and status. Returns false (nothing changed) if the files could not be removed. */
    suspend fun delete(context: Context, slug: String, ep: Int): Boolean {
        val c = context.container
        val cur = c.prefetchStatus.statusFor(slug, ep) ?: return true
        if (cur.state != EpState.Done) {
            cancel(context, slug, ep)
            return true
        }
        val ok = withContext(Dispatchers.IO) { EpisodeDownloader.removeEpisode(c, slug, ep) }
        c.prefetchStatus.refreshTotal()
        return ok
    }

    /** Deletes every finished episode of a series (manual and automatic); returns how many were removed. */
    suspend fun deleteSeries(context: Context, slug: String): Int {
        val c = context.container
        val mine = c.prefetchStatus.statuses.value.entries
            .filter { it.value.state == EpState.Done }
            .mapNotNull { (k, _) -> PrefetchPlanner.parseKey(k) }
            .filter { it.first == slug }
        var n = 0
        for ((s, ep) in mine) if (delete(context, s, ep)) n++
        return n
    }

    /** "ให้ลบเองหลังดูจบ": the episode becomes an automatic one (evictable once watched). */
    fun makeAuto(context: Context, slug: String, ep: Int) {
        val c = context.container
        c.prefetchStatus.update(slug, ep) { if (it.manual) it.copy(manual = false) else it }
        c.pins.unpin(slug, ep)
    }

    // --- delete with undo ---------------------------------------------------------------------

    private val _pendingDeletes = MutableStateFlow<Set<String>>(emptySet())

    /** `slug#ep` keys whose delete is waiting out the undo window (the UI shows them as already gone). */
    val pendingDeletes: StateFlow<Set<String>> = _pendingDeletes.asStateFlow()
    private val deleteJobs = ConcurrentHashMap<String, Job>()

    /** Hides the episode now and deletes it for real after [UNDO_MS] unless [undoDelete] is called. */
    fun deleteLater(context: Context, slug: String, ep: Int) {
        val c = context.container
        val key = PrefetchPlanner.key(slug, ep)
        _pendingDeletes.value = _pendingDeletes.value + key
        deleteJobs.remove(key)?.cancel()
        deleteJobs[key] = c.scope.launch {
            delay(UNDO_MS)
            try {
                delete(c.app, slug, ep)
            } finally {
                deleteJobs.remove(key)
                _pendingDeletes.value = _pendingDeletes.value - key
            }
        }
    }

    fun undoDelete(slug: String, ep: Int) {
        val key = PrefetchPlanner.key(slug, ep)
        deleteJobs.remove(key)?.cancel()
        _pendingDeletes.value = _pendingDeletes.value - key
    }

    // --- scheduling ---------------------------------------------------------------------------

    private val ACTIVE = setOf(EpState.Queued, EpState.Downloading)

    /**
     * (Re)starts the worker for the current queue. [restartRunning] true = replace a running worker
     * (needed to stop one whose item was paused / cancelled); false = leave a running worker alone, it
     * re-reads the queue after each episode. No Queued / Downloading item left = cancel the work.
     */
    private fun reschedule(c: AppContainer, restartRunning: Boolean) {
        val context = c.app
        try {
            val items = c.prefetchStatus.statuses.value.values.filter { it.manual && it.state in ACTIVE }
            if (items.isEmpty()) {
                ManualDownloadWorker.cancel(context)
                return
            }
            val running = items.any { it.state == EpState.Downloading }
            val policy = if (running && !restartRunning) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE
            ManualDownloadWorker.schedule(context, policy, items, c.prefs.downloadMetered.value)
        } catch (e: Exception) {
            // WorkManager unavailable: the queue is kept and retried at the next app start
        }
    }

    /** The mobile-data preference changed: the pending work needs different network constraints. */
    fun refreshSchedule(context: Context) = reschedule(context.container, restartRunning = false)

    /** Called from [AppContainer]'s init: queued manual items survive an app restart. */
    fun resumeAtStart(c: AppContainer) {
        val has = c.prefetchStatus.statuses.value.values.any { it.manual && it.state in ACTIVE }
        if (has) reschedule(c, restartRunning = true)
    }
}
