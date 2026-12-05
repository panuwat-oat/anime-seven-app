package local.animeseven.download

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import local.animeseven.AppContainer
import local.animeseven.container
import local.animeseven.data.Episode
import local.animeseven.data.FairyCatalog
import local.animeseven.data.FourHdCatalog
import local.animeseven.data.HdrCatalog

@UnstableApi
class PrefetchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val status = c.prefetchStatus
        var failures = 0
        if (!c.prefs.prefetchAuto.value) {
            status.refreshTotal()
            return Result.success()
        }
        try {
            val now = System.currentTimeMillis()
            val history = c.history.history.value

            // series episode lists for the recent series
            val episodes = HashMap<String, List<Episode>>()
            for ((slug, rec) in PrefetchPlanner.candidates(history, now).take(PrefetchPlanner.MAX_TOTAL)) {
                val url = rec.seriesUrl ?: continue
                try {
                    episodes[slug] = episodesOf(c, slug, url)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures++
                }
            }

            // episodes the user downloaded by hand are theirs: never queued, re-downloaded or evicted here
            val plan = PrefetchPlanner.plan(history, episodes, now) { slug, ep -> status.statusFor(slug, ep)?.manual == true }
            for (p in plan) {
                val cur = status.statusFor(p.slug, p.ep)
                if (cur == null || cur.state != EpState.Done) {
                    status.set(p.slug, p.ep, EpStatus(EpState.Queued, updatedMs = now, playId = p.playId, url = p.url))
                }
            }

            for (p in plan) {
                if (isStopped) break
                val cur = status.statusFor(p.slug, p.ep)
                if (cur?.state == EpState.Done || cur?.manual == true) continue
                if (!download(c, p)) failures++
            }

            evict(c)
        } finally {
            status.refreshTotal()
        }
        return if (failures > 0 && runAttemptCount < 3) Result.retry() else Result.success()
    }

    /** Returns true on success. Cancellation leaves the episode queued and rethrows. */
    private suspend fun download(c: AppContainer, p: PlannedEpisode): Boolean {
        val status = c.prefetchStatus
        fun mark(state: EpState, bytes: Long = 0L, percent: Float = 0f, persist: Boolean = true, offlineUri: String = "") =
            status.set(p.slug, p.ep, EpStatus(state, bytes, percent, System.currentTimeMillis(), p.playId, p.url, offlineUri = offlineUri), persist)

        mark(EpState.Downloading)
        try {
            val r = EpisodeDownloader.download(c, p) { bytes, percent -> mark(EpState.Downloading, bytes, percent, persist = false) }
            mark(EpState.Done, r.bytes, 100f, offlineUri = r.uri)
            status.refreshTotal()
            return true
        } catch (e: CancellationException) {
            mark(EpState.Queued)
            throw e
        } catch (e: Exception) {
            mark(EpState.Failed)
            return false
        }
    }

    /** FairyAnime series come from the bundled catalog (no page to fetch); 4hd from its show page; everything else from anime-seven. */
    private suspend fun episodesOf(c: AppContainer, slug: String, seriesUrl: String): List<Episode> {
        if (slug.startsWith("4hd-")) {
            return FourHdCatalog.idForSlug(slug)?.let { c.client.fourHd.series(it) }?.episodes ?: emptyList()
        }
        if (slug.startsWith("hdr-")) {
            return HdrCatalog.idForSlug(slug)?.let { c.client.hdr.series(it) }?.episodes ?: emptyList()
        }
        if (slug.startsWith("fa-")) {
            return FairyCatalog.idForSlug(slug)?.let { FairyCatalog.detail(it) }?.episodes ?: emptyList()
        }
        return c.client.seriesBySlugUrl(seriesUrl).episodes
    }

    /** Best effort: drop cached segments of watched episodes older than the 2 most recent watched ones. Manual downloads are never touched. */
    private suspend fun evict(c: AppContainer) {
        val status = c.prefetchStatus
        val held = PrefetchPlanner.autoHeld(status.statuses.value)
        val victims = PrefetchPlanner.evictable(c.history.history.value, held)
        for ((slug, ep) in victims) {
            try {
                EpisodeDownloader.removeEpisode(c, slug, ep)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // keep it; try again next run
            }
        }
    }
}
