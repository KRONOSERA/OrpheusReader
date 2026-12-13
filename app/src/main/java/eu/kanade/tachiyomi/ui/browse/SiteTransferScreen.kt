package eu.kanade.tachiyomi.ui.browse

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.browse.components.SourceIcon
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

internal class SiteTransferScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val resolver = LocalContext.current.applicationContext.contentResolver
        val model = rememberScreenModel { SiteTransferModel(resolver) }
        val state by model.state.collectAsState()
        val review = state.review
        val export = state.export
        val select = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) model.read(it)
        }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
            if (it != null) model.write(it)
        }
        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.oms_transfer),
                    navigateUp = navigator::pop,
                    scrollBehavior = it,
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (state.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(MR.strings.oms_working), Modifier.padding(20.dp))
                    return@Column
                }
                key(review != null, export != null) {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val status = state.error ?: state.message
                        if (status != null) {
                            item {
                                Text(
                                    stringResource(status),
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    color = if (state.error == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        when {
                            review != null -> {
                                item {
                                    Text(
                                        stringResource(
                                            MR.strings.oms_summary,
                                            review.missing,
                                            review.request.invalid,
                                            review.request.duplicates,
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(stringResource(MR.strings.oms_review), Modifier.padding(top = 8.dp))
                                    if (review.matches.any { match ->
                                            match.request.enabled && match.candidates.any { it.languageOff && it.id in review.selected }
                                        }
                                    ) {
                                        Text(
                                            stringResource(MR.strings.oms_language),
                                            Modifier.padding(top = 8.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                items(review.matches) { match ->
                                    MatchCard(match, review.selected, model::toggle) {
                                        navigator.pop()
                                        BrowseTab.showExtension("https://" + match.request.host)
                                    }
                                }
                            }
                            export != null -> {
                                item {
                                    Text(
                                        stringResource(MR.strings.oms_count, export.included, export.skipped),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                                item { Text(stringResource(MR.strings.oms_warning)) }
                                item {
                                    Button(onClick = {
                                        try {
                                            save.launch("Orpheus-sites.json")
                                        } catch (_: Exception) {
                                            model.pickerError()
                                        }
                                    }) { Text(stringResource(MR.strings.oms_save)) }
                                }
                                item {
                                    TextButton(onClick = model::reset) { Text(stringResource(MR.strings.action_cancel)) }
                                }
                            }
                            else -> {
                                item {
                                    TransferCard(stringResource(MR.strings.oms_import), stringResource(MR.strings.oms_hint)) {
                                        Button(onClick = {
                                            try {
                                                select.launch(arrayOf("text/plain", "application/json", "application/octet-stream"))
                                            } catch (_: Exception) {
                                                model.pickerError()
                                            }
                                        }) { Text(stringResource(MR.strings.oms_choose)) }
                                    }
                                }
                                item {
                                    TransferCard(stringResource(MR.strings.oms_export), stringResource(MR.strings.oms_warning)) {
                                        OutlinedButton(onClick = model::prepareExport) {
                                            Text(stringResource(MR.strings.oms_preview))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (review != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = model::reset) { Text(stringResource(MR.strings.action_cancel)) }
                        Button(onClick = model::applySelection, enabled = review.selected.isNotEmpty()) {
                            Text(stringResource(MR.strings.oms_apply, review.selected.size))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferCard(title: String, description: String, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

@Composable
private fun MatchCard(match: SiteMatch, selected: Set<Long>, toggle: (Long) -> Unit, find: () -> Unit) {
    val request = match.request
    val description = when (match.candidates.size) {
        0 -> stringResource(MR.strings.oms_not_installed)
        1 -> stringResource(MR.strings.oms_match)
        else -> stringResource(MR.strings.oms_multiple)
    }
    TransferCard(request.host, description) {
        if (match.candidates.isEmpty()) {
            TextButton(onClick = find) { Text(stringResource(MR.strings.oms_lookup_exit)) }
        }
        match.candidates.forEach { site ->
            val checked = site.id in selected
            Row(
                Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { toggle(site.id) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SourceIcon(site.source)
                Column(Modifier.weight(1f)) {
                    Text(site.source.visualName)
                    val enabled = if (request.enabled) MR.strings.oms_enabled else MR.strings.oms_off
                    val pinned = if (request.pinned ?: site.pinned) MR.strings.oms_pin else MR.strings.oms_unpin
                    Text(
                        stringResource(enabled) + " · " + stringResource(pinned),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Checkbox(checked, onCheckedChange = null)
            }
        }
    }
}
