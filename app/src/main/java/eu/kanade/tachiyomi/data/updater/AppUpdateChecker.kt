package eu.kanade.tachiyomi.data.updater

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.util.system.updaterEnabled
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import uy.kohesive.injekt.injectLazy
import java.io.File
import java.util.concurrent.TimeUnit

internal data class UpdateState(
    val automatic: Boolean,
    val includeBeta: Boolean,
    val checkedAt: Long = 0L,
    val release: Release? = null,
    val ready: Boolean = false,
    val checking: Boolean = false,
    val error: UpdateProblem? = null,
)

internal fun automaticCheckDue(enabled: Boolean, lastCheck: Long, now: Long): Boolean =
    enabled && (lastCheck <= 0L || now < lastCheck || now - lastCheck >= TimeUnit.HOURS.toMillis(23))

/** One owner for foreground checks, periodic checks and the currently selected signed asset. */
internal class AppUpdateChecker(private val context: Context) {
    private val lookup: GetApplicationRelease by injectLazy()
    private val prefs = context.getSharedPreferences("orpheus_updates", Context.MODE_PRIVATE)
    internal val files = UpdateFiles(File(context.cacheDir, "app-updates"))
    private val notifier = AppUpdateNotifier(context)
    private val gate = Mutex()
    private val snapshot = MutableStateFlow(restore())
    val state = snapshot.asStateFlow()

    private fun restore(): UpdateState {
        val beta = prefs.getBoolean("beta", false)
        val automatic = prefs.getBoolean("automatic", true)
        if (prefs.getString("installed", null) != BuildConfig.VERSION_NAME) return UpdateState(automatic, beta)
        val release = prefs.getString("candidate", null)?.let {
            runCatching { Json.decodeFromString<Release>(it) }.getOrNull()
                ?.takeIf { item -> item.eligible(BuildConfig.VERSION_NAME, beta) }
        }
        return UpdateState(
            automatic, beta, prefs.getLong("checked", 0L), release,
            ready = release != null && files.file(release).length() == release.size,
        )
    }

    fun schedule() {
        val work = context.workManager
        if (!updaterEnabled || !state.value.automatic) {
            work.cancelUniqueWork(CHECK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AppUpdateCheckJob>(24, TimeUnit.HOURS)
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .build()
        work.enqueueUniquePeriodicWork(CHECK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun setAutomatic(enabled: Boolean) {
        prefs.edit { putBoolean("automatic", enabled) }
        snapshot.update { it.copy(automatic = enabled) }
        schedule()
    }

    suspend fun channel(beta: Boolean) = withContext(Dispatchers.IO) {
        gate.withLock {
            if (beta == state.value.includeBeta) return@withLock
            prefs.edit {
                putBoolean("beta", beta)
                remove("candidate")
                remove("checked")
                remove("notified")
            }
            snapshot.update { UpdateState(it.automatic, beta) }
            notifier.clearResults()
            files.prune(null)
        }
    }

    suspend fun check(manual: Boolean) = withContext(Dispatchers.IO) {
        if (!updaterEnabled) return@withContext
        gate.withLock {
            val before = state.value
            if (!manual && !automaticCheckDue(before.automatic, before.checkedAt, System.currentTimeMillis())) {
                return@withLock
            }
            snapshot.update { it.copy(checking = true, error = null) }
            try {
                val found = lookup.await(GetApplicationRelease.Arguments(BuildConfig.VERSION_NAME, before.includeBeta))
                currentCoroutineContext().ensureActive()
                val now = System.currentTimeMillis()
                val ready = found != null && files.file(found).length() == found.size
                prefs.edit {
                    putString("installed", BuildConfig.VERSION_NAME)
                    putString("candidate", found?.let { Json.encodeToString(it) })
                    putLong("checked", now)
                }
                snapshot.update { it.copy(checkedAt = now, release = found, ready = ready) }
                files.prune(found)
                if (before.release?.sha256 != found?.sha256 || found == null) notifier.clearResults()
                if (found != null && !ready && !manual && state.value.automatic &&
                    prefs.getString("notified", null) != found.sha256 && notifier.available(found)
                ) {
                    prefs.edit { putString("notified", found.sha256) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem((e as? UpdateFailure)?.problem ?: UpdateProblem.NETWORK)
            } finally {
                snapshot.update { it.copy(checking = false) }
            }
        }
    }

    fun problem(error: UpdateProblem?) {
        snapshot.update { it.copy(error = error) }
    }

    suspend fun save(sha: String, transfer: suspend (Release) -> Unit): Boolean = gate.withLock {
        val current = state.value
        val release = current.release ?: return@withLock false
        if (!updaterEnabled || release.sha256 != sha ||
            !release.eligible(BuildConfig.VERSION_NAME, current.includeBeta)
        ) return@withLock false
        problem(null)
        transfer(release)
        snapshot.update { it.copy(ready = true, error = null) }
        notifier.ready(release)
        true
    }

    suspend fun prepareInstall(release: Release): File = withContext(Dispatchers.IO) {
        gate.withLock {
            val current = state.value
            if (!updaterEnabled || release != current.release || !current.ready ||
                !release.eligible(BuildConfig.VERSION_NAME, current.includeBeta)
            ) throw UpdateFailure(UpdateProblem.PACKAGE)
            val file = files.file(release)
            try {
                files.verify(file, release)
                UpdatePackage.checkAndroid(context, file, release)
                file
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                file.delete()
                snapshot.update { it.copy(ready = false) }
                notifier.clearResults()
                throw e
            }
        }
    }

    private companion object {
        const val CHECK = "OrpheusReleaseCheck"
    }
}

class AppUpdateCheckJob(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val updates: AppUpdateChecker by injectLazy()
        updates.check(manual = false)
        return Result.success()
    }
}
