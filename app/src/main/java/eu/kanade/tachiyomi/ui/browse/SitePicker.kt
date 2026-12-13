package eu.kanade.tachiyomi.ui.browse

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import eu.kanade.presentation.browse.components.SourceIcon
import eu.kanade.presentation.more.settings.screen.browse.ExtensionReposScreen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreenModel.Listing
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun SitePicker(onDismiss: () -> Unit) {
    val navigator = LocalNavigator.currentOrThrow
    val tabs = LocalTabNavigator.current
    val context = LocalContext.current
    val directory = remember { SiteDirectory() }
    var attempt by remember { mutableIntStateOf(0) }
    val state by key(attempt) { remember { directory.observe() }.collectAsState(initial = null) }
    var input by remember { mutableStateOf("") }
    var pasteError by remember { mutableStateOf(false) }
    val host = remember(input) { siteHost(input) }
    val invalid = input.isNotBlank() && host == null
    val matches = remember(host, state) {
        if (host == null) emptyList() else state?.rows.orEmpty().filter { it.host == host }
    }
    val missing = host != null && state?.failed == false && matches.isEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MR.strings.orpheus_find)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        pasteError = false
                        input = it.take(4097)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    label = { Text(stringResource(MR.strings.orpheus_url)) },
                    trailingIcon = {
                        IconButton(onClick = {
                            val pasted = runCatching {
                                context.getSystemService<ClipboardManager>()?.primaryClip
                                    ?.getItemAt(0)?.text?.take(4097)?.toString()
                            }.getOrNull()
                            pasteError = pasted.isNullOrBlank()
                            input = pasted.orEmpty()
                        }) {
                            Icon(Icons.Outlined.ContentPaste, stringResource(MR.strings.oms_paste))
                        }
                    },
                    isError = invalid || pasteError,
                    supportingText = {
                        val hint = when {
                            pasteError -> MR.strings.oms_clipboard
                            invalid -> MR.strings.orpheus_invalid
                            else -> MR.strings.orpheus_privacy
                        }
                        Text(stringResource(hint))
                    },
                )
                when {
                    state == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    state?.failed == true -> {
                        Text(stringResource(MR.strings.om_site_error))
                        TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                    }
                    missing -> Text(stringResource(MR.strings.oms_missing))
                    else -> matches.forEach { site ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SourceIcon(site.source)
                                    Text(site.source.visualName, style = MaterialTheme.typography.titleSmall)
                                }
                                if (site.enabled) {
                                    fun open(listing: Listing) {
                                        onDismiss()
                                        navigator.push(BrowseSourceScreen(site.id, listing.query))
                                    }
                                    Row {
                                        TextButton(onClick = { open(Listing.Popular) }) {
                                            Text(stringResource(MR.strings.popular))
                                        }
                                        if (site.source.supportsLatest) {
                                            TextButton(onClick = { open(Listing.Latest) }) {
                                                Text(stringResource(MR.strings.latest))
                                            }
                                        }
                                    }
                                } else {
                                    val message = if (site.languageOff) MR.strings.om_language_notice else MR.strings.oms_disabled
                                    Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { directory.setEnabled(site, true) }) {
                                        Text(stringResource(if (site.languageOff) MR.strings.om_enable else MR.strings.oms_enable))
                                    }
                                }
                            }
                        }
                    }
                }
                if (missing || host == null) {
                    TextButton(onClick = {
                        onDismiss()
                        navigator.push(ExtensionReposScreen())
                    }) { Text(stringResource(MR.strings.label_extension_repos)) }
                }
            }
        },
        confirmButton = {
            if (missing) {
                TextButton(onClick = {
                    onDismiss()
                    BrowseTab.showExtension("https://$host")
                    tabs.current = BrowseTab
                }) { Text(stringResource(MR.strings.orpheus_lookup)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
