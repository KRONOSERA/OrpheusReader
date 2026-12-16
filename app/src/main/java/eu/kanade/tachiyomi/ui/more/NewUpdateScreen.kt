package eu.kanade.tachiyomi.ui.more

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.more.UpdateContent
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.data.updater.AppUpdateDownloadJob
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class NewUpdateScreen(private val refresh: Boolean = false) : Screen() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val updates = remember { Injekt.get<AppUpdateChecker>() }
        val status by updates.state.collectAsState()
        val jobs = remember { AppUpdateDownloadJob.observe(context.applicationContext) }
        val progress by jobs.collectAsState(initial = null)
        val scope = rememberCoroutineScope()
        var entered by rememberSaveable { mutableStateOf(false) }
        var verifying by remember { mutableStateOf(false) }
        var askPermission by rememberSaveable { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            if (!entered) {
                entered = true
                if (refresh && !status.ready && !status.checking) updates.check(manual = true)
            }
        }

        fun launch(intent: Intent) {
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                updates.problem(UpdateProblem.INSTALL)
            }
        }

        fun install(release: Release) {
            if (verifying) return
            verifying = true
            updates.problem(null)
            scope.launch {
                try {
                    val apk = updates.prepareInstall(release)
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        askPermission = true
                    } else {
                        launch(
                            Intent(Intent.ACTION_VIEW)
                                .setDataAndType(apk.getUriCompat(context), "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    updates.problem((e as? UpdateFailure)?.problem ?: UpdateProblem.INSTALL)
                } finally {
                    verifying = false
                }
            }
        }

        UpdateContent(
            state = status,
            progress = progress,
            verifying = verifying,
            back = { navigator.pop() },
            automatic = updates::setAutomatic,
            selectBeta = { beta ->
                scope.launch {
                    updates.channel(beta)
                    updates.check(manual = true)
                }
            },
            check = { scope.launch { updates.check(manual = true) } },
            download = {
                updates.problem(null)
                AppUpdateDownloadJob.start(context, it)
            },
            cancel = { AppUpdateDownloadJob.stop(context) },
            install = ::install,
            viewRelease = {
                context.openInBrowser(status.release?.releaseLink ?: "${Release.WEB}/releases")
            },
            notifications = {
                launch(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            },
        )
        if (askPermission) {
            AlertDialog(
                onDismissRequest = { askPermission = false },
                title = { Text(stringResource(MR.strings.up_permission)) },
                text = { Text(stringResource(MR.strings.up_permission_hint)) },
                confirmButton = {
                    TextButton(onClick = {
                        askPermission = false
                        launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                    }) { Text(stringResource(MR.strings.action_settings)) }
                },
                dismissButton = {
                    TextButton(onClick = { askPermission = false }) { Text(stringResource(MR.strings.action_cancel)) }
                },
            )
        }
    }
}
