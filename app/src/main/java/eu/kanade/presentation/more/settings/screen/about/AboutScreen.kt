package eu.kanade.presentation.more.settings.screen.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import eu.kanade.tachiyomi.R
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.LocalBackPress
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.ui.more.NewUpdateScreen
import eu.kanade.tachiyomi.util.CrashLogUtil
import eu.kanade.tachiyomi.util.lang.toDateTimestampString
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.isPreviewBuildType
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.updaterEnabled
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.icons.CustomIcons
import tachiyomi.presentation.core.icons.Facebook
import tachiyomi.presentation.core.icons.Github
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

object AboutScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val uriHandler = LocalUriHandler.current
        val handleBack = LocalBackPress.current
        val navigator = LocalNavigator.currentOrThrow
        var detail by remember { mutableStateOf<String?>(null) }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.pref_category_about),
                    navigateUp = if (handleBack != null) handleBack::invoke else null,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            ScrollbarLazyColumn(
                contentPadding = contentPadding,
            ) {
                item {
                    val colors = MaterialTheme.colorScheme
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(148.dp).background(
                                Brush.radialGradient(listOf(colors.primary.copy(alpha = .18f), Color.Transparent)),
                            ),
                        )
                        Text(stringResource(MR.strings.app_name), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            stringResource(MR.strings.or7_developer) + " · CRONOS",
                            color = colors.primary,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                item {
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.version),
                        subtitle = if (updaterEnabled) {
                            val label = if ('-' in BuildConfig.VERSION_NAME) MR.strings.up_beta else MR.strings.up_stable
                            stringResource(label) + " " + BuildConfig.VERSION_NAME + " (" + getFormattedBuildTime() + ")"
                        } else {
                            getVersionName(withBuildDate = true)
                        },
                        onPreferenceClick = {
                            context.copyToClipboard("Orpheus Manga", CrashLogUtil(context).getDebugInfo())
                        },
                    )
                }
                if (updaterEnabled) {
                    item {
                        TextPreferenceWidget(
                            title = stringResource(MR.strings.channel_app_updates),
                            subtitle = stringResource(MR.strings.check_for_updates),
                            onPreferenceClick = { navigator.push(NewUpdateScreen(refresh = true)) },
                        )
                    }
                }
                item {
                    val failure = stringResource(MR.strings.or7_link_error)
                    fun visit(url: String) {
                        try {
                            uriHandler.openUri(url)
                        } catch (_: Exception) {
                            context.toast(failure)
                        }
                    }
                    Text(
                        stringResource(MR.strings.or7_profile),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    ) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            TextPreferenceWidget(
                                title = "Facebook", subtitle = "Cronos.661", icon = CustomIcons.Facebook,
                                onPreferenceClick = { visit("https://www.facebook.com/Cronos.661") },
                            )
                            TextPreferenceWidget(
                                title = "Instagram", subtitle = "@cronos_661", icon = Icons.Outlined.PhotoCamera,
                                onPreferenceClick = { visit("https://www.instagram.com/cronos_661") },
                            )
                            TextPreferenceWidget(
                                title = "GitHub", subtitle = "KRONOSERA", icon = CustomIcons.Github,
                                onPreferenceClick = { visit("https://github.com/KRONOSERA") },
                            )
                        }
                    }
                }

                item {
                    TextPreferenceWidget(
                        modifier = Modifier.padding(top = 10.dp),
                        title = stringResource(MR.strings.whats_new),
                        onPreferenceClick = { detail = "changes" },
                    )
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.privacy_policy),
                        onPreferenceClick = { detail = "privacy" },
                    )
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.or7_credits),
                        onPreferenceClick = { navigator.push(OpenSourceLicensesScreen()) },
                    )
                }
            }
        }
        if (detail != null) {
            val privacy = detail == "privacy"
            AlertDialog(
                onDismissRequest = { detail = null },
                title = { Text(stringResource(if (privacy) MR.strings.privacy_policy else MR.strings.whats_new)) },
                text = { Text(stringResource(if (privacy) MR.strings.up_privacy else MR.strings.up_notes)) },
                confirmButton = {
                    TextButton(onClick = { detail = null }) { Text(stringResource(MR.strings.or7_close)) }
                },
            )
        }
    }

    fun getVersionName(withBuildDate: Boolean): String {
        return when {
            BuildConfig.DEBUG -> {
                "Debug ${BuildConfig.COMMIT_SHA}".let {
                    if (withBuildDate) {
                        "$it (${getFormattedBuildTime()})"
                    } else {
                        it
                    }
                }
            }
            isPreviewBuildType -> {
                "Beta r${BuildConfig.COMMIT_COUNT}".let {
                    if (withBuildDate) {
                        "$it (${BuildConfig.COMMIT_SHA}, ${getFormattedBuildTime()})"
                    } else {
                        "$it (${BuildConfig.COMMIT_SHA})"
                    }
                }
            }
            else -> {
                val channel = if ('-' in BuildConfig.VERSION_NAME) "Beta" else "Stable"
                "$channel ${BuildConfig.VERSION_NAME}".let {
                    if (withBuildDate) {
                        "$it (${getFormattedBuildTime()})"
                    } else {
                        it
                    }
                }
            }
        }
    }

    internal fun getFormattedBuildTime(): String {
        return try {
            LocalDateTime.ofInstant(
                Instant.parse(BuildConfig.BUILD_TIME),
                ZoneId.systemDefault(),
            )
                .toDateTimestampString(
                    UiPreferences.dateFormat(
                        Injekt.get<UiPreferences>().dateFormat.get(),
                    ),
                )
        } catch (e: Exception) {
            BuildConfig.BUILD_TIME
        }
    }
}
