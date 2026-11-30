package local.animeseven.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import local.animeseven.AppContainer
import local.animeseven.MainActivity
import local.animeseven.container

/**
 * Downloads the episodes the user chose (`manual && Queued`, oldest first, one at a time) as a
 * foreground worker with a progress notification. Unique work [WORK]; enqueue it with [schedule].
 */
@UnstableApi
class ManualDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private var lastNotify = 0L

    override suspend fun getForegroundInfo(): ForegroundInfo = info("กำลังเตรียมโหลด…", -1)

    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val st = c.prefetchStatus
        try {
            while (true) {
                val metered = Downloads.isMetered(applicationContext)
                val key = ManualQueue.next(st.statuses.value, metered, c.prefs.downloadMetered.value) ?: break
                val (slug, ep) = PrefetchPlanner.parseKey(key) ?: break
                val s = st.statusFor(slug, ep) ?: continue
                process(c, slug, ep, s)
            }
            // queued items that could not run on this (metered) network: wake up again when Wi-Fi is back
            val metered = Downloads.isMetered(applicationContext)
            val left = ManualQueue.queued(st.statuses.value).map { it.second }
            if (left.isNotEmpty() && metered) {
                schedule(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE, left, c.prefs.downloadMetered.value)
            }
        } finally {
            st.refreshTotal()
        }
        return Result.success()
    }

    private suspend fun process(c: AppContainer, slug: String, ep: Int, s: EpStatus) {
        val st = c.prefetchStatus
        val label = "${s.seriesTitle.ifEmpty { slug }} ตอน $ep"
        val running = s.copy(state = EpState.Downloading, bytes = 0L, percent = 0f, error = "")
        if (!st.setIf(slug, ep, setOf(EpState.Queued), running)) return
        try {
            setForeground(info("กำลังโหลด $label", 0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // not allowed to start a foreground service right now: keep downloading without the notification
        }
        try {
            val r = EpisodeDownloader.download(c, PlannedEpisode(slug, ep, s.playId, s.url)) { bytes, percent ->
                st.setIf(slug, ep, setOf(EpState.Downloading), running.copy(bytes = bytes, percent = percent), persist = false)
                notifyProgress("กำลังโหลด $label", percent.toInt())
            }
            c.pins.pin(slug, ep, r.keys)
            val done = s.copy(state = EpState.Done, bytes = r.bytes, percent = 100f, error = "", offlineUri = r.uri)
            if (!st.setIf(slug, ep, setOf(EpState.Downloading, EpState.Paused), done) && st.statusFor(slug, ep) == null) {
                // cancelled / deleted while the last bytes came in: leave nothing behind
                for (k in r.keys) c.mediaCache.removeResource(k)
                c.pins.unpin(slug, ep)
            }
            st.refreshTotal()
        } catch (e: CancellationException) {
            // stopped from outside: back in the queue unless the user paused / cancelled it
            st.setIf(slug, ep, setOf(EpState.Downloading), s.copy(state = EpState.Queued))
            throw e
        } catch (e: Exception) {
            st.setIf(slug, ep, setOf(EpState.Downloading), s.copy(state = EpState.Failed, error = EpisodeDownloader.errorReason(e)))
        }
    }

    private fun notifyProgress(text: String, percent: Int) {
        val now = System.currentTimeMillis()
        if (now - lastNotify < 1000) return
        lastNotify = now
        try {
            val nm = applicationContext.getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, notification(text, percent))
        } catch (e: Exception) {
            // no notification permission
        }
    }

    private fun info(text: String, percent: Int): ForegroundInfo {
        val n = notification(text, percent)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, n)
    }

    private fun notification(text: String, percent: Int): android.app.Notification {
        val ctx = applicationContext
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "การโหลด", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (percent >= 0) "$text · $percent%" else text)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        const val WORK = "manual-download"
        const val CHANNEL = "downloads"
        const val NOTIFICATION_ID = 4107

        /**
         * Enqueues the unique work. Network: any (CONNECTED) when some of [items] may use mobile data or
         * the pref is on, else unmetered only. Storage must not be low.
         */
        fun schedule(
            context: Context,
            policy: ExistingWorkPolicy,
            items: Collection<EpStatus>,
            prefMetered: Boolean,
        ) {
            val net = if (ManualQueue.needsAnyNetwork(items, prefMetered)) NetworkType.CONNECTED else NetworkType.UNMETERED
            val constraints = Constraints.Builder().setRequiredNetworkType(net).setRequiresStorageNotLow(true).build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK, policy, OneTimeWorkRequestBuilder<ManualDownloadWorker>().setConstraints(constraints).build(),
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }
    }
}
