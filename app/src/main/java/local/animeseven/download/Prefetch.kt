package local.animeseven.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import local.animeseven.AppContainer
import java.util.concurrent.TimeUnit

object Prefetch {
    const val PERIODIC = "prefetch-periodic"
    const val ONCE = "prefetch-once"

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.UNMETERED)
        .setRequiresStorageNotLow(true)
        .setRequiresBatteryNotLow(true)
        .build()

    /** Periodic (6 h, KEEP) work plus a one-shot run now (REPLACE). */
    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PrefetchWorker>(6, TimeUnit.HOURS).setConstraints(constraints).build(),
        )
        runSoon(context)
    }

    fun runSoon(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONCE,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<PrefetchWorker>().setConstraints(constraints).build(),
        )
    }

    /**
     * Called once from [AppContainer]: schedules the periodic work and re-runs 30 s after the
     * *set of episodes being watched* changes (position ticks every 5 s are ignored, otherwise the
     * debounce would never fire while playing).
     */
    @OptIn(FlowPreview::class)
    fun start(c: AppContainer) {
        try {
            schedule(c.app)
            c.scope.launch { c.prefetchStatus.refreshTotal() }
            c.scope.launch {
                c.history.history
                    .map { h -> h.mapValues { (_, r) -> Triple(r.ep, r.done, r.watched.size) } }
                    .distinctUntilChanged()
                    .drop(1)
                    .debounce(30_000)
                    .collect { runSoon(c.app) }
            }
        } catch (e: Exception) {
            // WorkManager unavailable (e.g. restricted environment): prefetch is optional
        }
    }
}
