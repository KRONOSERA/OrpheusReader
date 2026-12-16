package eu.kanade.presentation.more

import android.app.NotificationManager
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MarkdownRender
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.updater.UpdateState
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateProblem
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
internal fun UpdateContent(
    state: UpdateState,
    progress: Int?,
    verifying: Boolean,
    back: () -> Unit,
    automatic: (Boolean) -> Unit,
    selectBeta: (Boolean) -> Unit,
    check: () -> Unit,
    download: (Release) -> Unit,
    cancel: () -> Unit,
    install: (Release) -> Unit,
    viewRelease: () -> Unit,
    notifications: () -> Unit,
) {
    val context = LocalContext.current
    val release = state.release
    val busy = progress != null || state.checking || verifying
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var muted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val manager = NotificationManagerCompat.from(context)
        muted = !manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(Notifications.CHANNEL_APP_UPDATE)?.importance == NotificationManager.IMPORTANCE_NONE
        onPauseOrDispose {}
    }
    Scaffold(
        topBar = { behavior ->
            AppBar(
                title = stringResource(MR.strings.channel_app_updates),
                navigateUp = back,
                scrollBehavior = behavior,
            )
        },
    ) { padding ->
        ScrollbarLazyColumn(contentPadding = padding) {
            item {
                Card(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.NewReleases, null, tint = colors.primary)
                            Text(
                                stringResource(MR.strings.up_installed) + " · " + BuildConfig.VERSION_NAME,
                                style = type.labelLarge, color = colors.onSurfaceVariant,
                            )
                        }
                        val title = when {
                            verifying || progress == 100 -> MR.strings.up_verifying
                            progress == -1 -> MR.strings.up_waiting
                            progress != null -> MR.strings.update_check_notification_download_in_progress
                            state.checking -> MR.strings.up_checking
                            state.ready -> MR.strings.up_verified
                            release != null -> MR.strings.up_available
                            state.checkedAt > 0 && state.error == null -> MR.strings.up_current
                            else -> MR.strings.channel_app_updates
                        }
                        Text(
                            stringResource(title), style = type.headlineSmall,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (release != null) {
                            val size = remember(release.size) { Formatter.formatShortFileSize(context, release.size) }
                            Text("Orpheus Manga ${release.versionName} · $size", color = colors.primary, style = type.titleMedium)
                        }
                        if (progress != null && progress in 0..99) {
                            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                            Text(NumberFormat.getPercentInstance().format(progress / 100.0), style = type.labelLarge)
                        } else if (busy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (state.checkedAt > 0) {
                            val date = remember(state.checkedAt) {
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(state.checkedAt))
                            }
                            Text(stringResource(MR.strings.up_checked, date), style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                        state.error?.let { error ->
                            Text(
                                stringResource(errorMessage(error)), color = colors.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        if (progress != null) {
                            OutlinedButton(onClick = cancel, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(MR.strings.action_cancel))
                            }
                        } else if (!busy) {
                            if (release != null) {
                                Button(
                                    onClick = { if (state.ready) install(release) else download(release) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(if (state.ready) MR.strings.action_install else MR.strings.action_download))
                                }
                            }
                            OutlinedButton(onClick = check, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(if (state.checkedAt > 0) MR.strings.up_retry else MR.strings.check_for_updates))
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(stringResource(MR.strings.up_channel), style = type.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (beta in listOf(false, true)) {
                            FilterChip(
                                selected = state.includeBeta == beta,
                                onClick = { if (state.includeBeta != beta) selectBeta(beta) },
                                enabled = !busy,
                                label = { Text(stringResource(if (beta) MR.strings.up_beta else MR.strings.up_stable)) },
                            )
                        }
                    }
                    Text(
                        stringResource(if (state.includeBeta) MR.strings.up_beta_hint else MR.strings.up_stable_hint),
                        style = type.bodyMedium, color = colors.onSurfaceVariant,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = state.automatic, onValueChange = automatic, role = Role.Switch,
                    ).padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(MR.strings.up_automatic), style = type.titleMedium)
                        Text(stringResource(MR.strings.up_schedule), style = type.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Switch(checked = state.automatic, onCheckedChange = null)
                }
                if (muted) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(stringResource(MR.strings.up_alerts), style = type.bodyMedium)
                        TextButton(onClick = notifications) { Text(stringResource(MR.strings.up_notify_settings)) }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (release != null && release.info.isNotBlank()) {
                        Text(stringResource(MR.strings.up_release_notes), style = type.titleMedium)
                        MarkdownRender(
                            content = release.info,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            flavour = remember { GFMFlavourDescriptor() },
                            loadImages = false,
                        )
                    }
                    TextButton(onClick = viewRelease) { Text(stringResource(MR.strings.up_source)) }
                }
            }
        }
    }
}

private fun errorMessage(problem: UpdateProblem) = when (problem) {
    UpdateProblem.NETWORK -> MR.strings.up_network
    UpdateProblem.RATE_LIMIT -> MR.strings.up_limit
    UpdateProblem.CATALOG -> MR.strings.up_catalog
    UpdateProblem.STORAGE -> MR.strings.up_storage
    UpdateProblem.HASH -> MR.strings.up_hash
    UpdateProblem.PACKAGE -> MR.strings.up_package
    UpdateProblem.SIGNER -> MR.strings.up_signer
    UpdateProblem.INSTALL -> MR.strings.up_install_error
}
