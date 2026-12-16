package eu.kanade.tachiyomi.data.updater

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tachiyomi.data.release.UpdateHttp
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import uy.kohesive.injekt.injectLazy
import java.io.IOException

class AppUpdateDownloadJob(private val context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val notifier = AppUpdateNotifier(context)
    private val network: NetworkHelper by injectLazy()
    private val updates: AppUpdateChecker by injectLazy()

    override suspend fun getForegroundInfo() = ForegroundInfo(
        Notifications.ID_APP_UPDATER,
        notifier.downloading(-1),
        if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sha = inputData.getString(DIGEST) ?: return@withContext Result.failure()
        try {
            setForegroundSafely()
            val saved = updates.save(sha) { release ->
                notifier.clearResults()
                download(release)
            }
            if (saved) Result.success() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            val problem = (e as? UpdateFailure)?.problem ?: UpdateProblem.NETWORK
            updates.problem(problem)
            notifier.failed()
            Result.failure(workDataOf(ERROR to problem.name, DIGEST to sha))
        } finally {
            context.cancelNotification(Notifications.ID_APP_UPDATER)
        }
    }

    private suspend fun download(release: Release) {
        var reported = 0L
        UpdateHttp(network.nonCloudflareClient).open(release.downloadLink).use { response ->
            val length = response.body.contentLength()
            if (length >= 0 && length != release.size) throw UpdateFailure(UpdateProblem.HASH)
            try {
                updates.files.prune(null)
                updates.files.save(
                    release, response.body.byteStream(),
                    progress = { percent ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - reported >= 350 || percent == 100) {
                            reported = now
                            setProgress(workDataOf(PROGRESS to percent))
                            context.notify(Notifications.ID_APP_UPDATER, notifier.downloading(percent))
                        }
                    },
                    inspect = { UpdatePackage.checkAndroid(context, it, release) },
                )
            } catch (e: UpdateFailure) {
                throw e
            } catch (_: IOException) {
                throw UpdateFailure(UpdateProblem.STORAGE)
            }
        }
    }

    companion object {
        private const val TAG = "AppUpdateDownload"
        private const val DIGEST = "release_sha256"
        private const val PROGRESS = "update_progress"
        private const val ERROR = "update_error"

        internal fun start(context: Context, release: Release) {
            val request = OneTimeWorkRequestBuilder<AppUpdateDownloadJob>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInputData(workDataOf(DIGEST to release.sha256))
                .build()
            context.workManager.enqueueUniqueWork(TAG, ExistingWorkPolicy.KEEP, request)
        }

        internal fun observe(context: Context) = context.workManager.getWorkInfosForUniqueWorkFlow(TAG).map { jobs ->
            jobs.firstOrNull { !it.state.isFinished }?.let { job ->
                if (job.state == WorkInfo.State.ENQUEUED) -1 else job.progress.getInt(PROGRESS, 0)
            }
        }

        fun stop(context: Context) {
            context.workManager.cancelUniqueWork(TAG)
        }
    }
}
