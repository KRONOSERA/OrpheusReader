package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.lifecycle.asFlow
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.NetworkState
import eu.kanade.tachiyomi.util.system.activeNetworkState
import eu.kanade.tachiyomi.util.system.networkStateFlow
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import tachiyomi.domain.download.service.DownloadPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal fun NetworkState.downloadBlock(wifiOnly: Boolean): Int? = when {
    !isOnline -> R.string.download_notifier_no_network
    wifiOnly && !isWifi -> R.string.download_notifier_text_only_wifi
    else -> null
}

/**
 * This worker is used to manage the downloader. The system can decide to stop the worker, in
 * which case the downloader is also stopped. It's also stopped while there's no network available.
 */
class DownloadJob(context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {

    private val downloadManager: DownloadManager = Injekt.get()
    private val downloadPreferences: DownloadPreferences = Injekt.get()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = applicationContext.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_PROGRESS) {
            setContentTitle(applicationContext.getString(R.string.download_notifier_downloader_title))
            setSmallIcon(android.R.drawable.stat_sys_download)
        }.build()
        return ForegroundInfo(
            Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    override suspend fun doWork(): Result {
        val scheduled = inputData.getBoolean("deferred", false)
        val state = applicationContext.activeNetworkState()
        val wifi = downloadPreferences.downloadOnlyOverWifi.get()
        if (scheduled && state.downloadBlock(wifi) != null) return Result.retry()
        if (!checkNetworkState(state, wifi)) return Result.failure()
        val started = downloadManager.downloaderStart(
            retryErrors = !inputData.getBoolean("single", false),
            repairsOnly = inputData.getBoolean("repairsOnly", false),
        )
        if (!started) return Result.failure()
        setForegroundSafely()
        return coroutineScope {
            val networkLost = kotlinx.coroutines.CompletableDeferred<Boolean>()
            val monitor = launch {
                combine(applicationContext.networkStateFlow(), downloadPreferences.downloadOnlyOverWifi.changes()) {
                    current, wifiOnly -> current to wifiOnly
                }.first { (current, wifiOnly) ->
                    if (!downloadManager.isRunning) return@first true
                    if (checkNetworkState(current, wifiOnly)) false else {
                        networkLost.complete(true)
                        true
                    }
                }
            }
            try {
                while (!isStopped && downloadManager.isRunning && !networkLost.isCompleted) {
                    kotlinx.coroutines.delay(500)
                }
                if (networkLost.isCompleted && scheduled) Result.retry() else Result.success()
            } finally {
                monitor.cancel()
                networkLost.cancel()
            }
        }
    }

    private fun checkNetworkState(state: NetworkState, requireWifi: Boolean): Boolean {
        val blocked = state.downloadBlock(requireWifi) ?: return true
        downloadManager.downloaderStop(applicationContext.getString(blocked))
        return false
    }

    companion object {
        private const val TAG = "Downloader"

        fun scheduledAt(context: Context): Flow<Long?> = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkLiveData(TAG).asFlow().map { infos ->
                infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED && it.tags.any { tag -> tag.startsWith("at:") } }
                    ?.tags?.firstOrNull { it.startsWith("at:") }?.removePrefix("at:")?.toLongOrNull()
            }

        suspend fun schedule(context: Context, time: Long) {
            val request = OneTimeWorkRequestBuilder<DownloadJob>()
                .setInputData(androidx.work.workDataOf("deferred" to true))
                .setInitialDelay((time - System.currentTimeMillis()).coerceAtLeast(0L), java.util.concurrent.TimeUnit.MILLISECONDS)
                .setBackoffCriteria(androidx.work.BackoffPolicy.LINEAR, 5L, java.util.concurrent.TimeUnit.MINUTES)
                .addTag(TAG).addTag("at:$time").build()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                WorkManager.getInstance(context).enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request).result.get()
            }
        }

        fun start(context: Context, single: Boolean = false, repairsOnly: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<DownloadJob>()
                .setInputData(androidx.work.workDataOf("single" to single, "repairsOnly" to repairsOnly))
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context)
                .cancelUniqueWork(TAG)
        }

        fun isRunning(context: Context): Boolean {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(TAG)
                .get()
                .let { list -> list.count { it.state == WorkInfo.State.RUNNING } == 1 }
        }

        fun isRunningFlow(context: Context): Flow<Boolean> {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkLiveData(TAG)
                .asFlow()
                .map { list -> list.count { it.state == WorkInfo.State.RUNNING } == 1 }
        }
    }
}
