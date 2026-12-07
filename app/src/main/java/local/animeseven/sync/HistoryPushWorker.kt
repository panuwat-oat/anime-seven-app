package local.animeseven.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import local.animeseven.container
import java.util.concurrent.TimeUnit

/** Last word after the app leaves the screen: sends the history even if the process is killed or the phone is offline now. */
class HistoryPushWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        applicationContext.container.gist.push()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        if (runAttemptCount < 5) Result.retry() else Result.failure() // the next app start heals the rest
    }

    companion object {
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "history-push",
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<HistoryPushWorker>()
                    .setInitialDelay(5, TimeUnit.SECONDS) // the in-process push normally gets there first
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build(),
            )
        }
    }
}
