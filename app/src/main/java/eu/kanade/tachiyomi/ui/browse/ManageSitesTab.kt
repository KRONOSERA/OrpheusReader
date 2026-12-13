package eu.kanade.tachiyomi.ui.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.source.interactor.moveSite
import eu.kanade.domain.source.interactor.sourceRanks
import eu.kanade.presentation.browse.components.SourceIcon
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.tachiyomi.ui.browse.source.SourcesFilterScreen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreenModel.Listing
import kotlinx.collections.immutable.persistentListOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun manageSitesTab(): TabContent {
    val nav = LocalNavigator.currentOrThrow
    var picker by remember { mutableStateOf(false) }
    if (picker) SitePicker { picker = false }
    return TabContent(
        titleRes = MR.strings.om_sites,
        actions = persistentListOf(
            AppBar.Action(
                title = stringResource(MR.strings.oms_transfer),
                icon = Icons.Outlined.ImportExport,
                onClick = { nav.push(SiteTransferScreen()) },
            ),
            AppBar.Action(
                title = stringResource(MR.strings.action_filter),
                icon = Icons.Outlined.FilterList,
                onClick = { nav.push(SourcesFilterScreen()) },
            ),
        ),
        content = { padding, _ ->
            val directory = remember { SiteDirectory() }
            var attempt by remember { mutableIntStateOf(0) }
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(MR.strings.om_manage),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    TextButton(onClick = { picker = true }) { Text(stringResource(MR.strings.orpheus_find)) }
                }
                key(attempt) {
                    val state by remember { directory.observe() }.collectAsState(initial = null)
                    val result = state
                    when {
                        result == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        result.failed -> {
                            Text(stringResource(MR.strings.om_site_error))
                            Button(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                        }
                        result.rows.isEmpty() -> {
                            Text(stringResource(MR.strings.om_empty_sites))
                            Button(onClick = { BrowseTab.showExtension() }) {
                                Text(stringResource(MR.strings.label_extensions))
                            }
                        }
                        else -> SiteList(result.rows, directory)
                    }
                }
            }
        },
    )
}

@Composable
private fun SiteList(sites: List<SiteEntry>, directory: SiteDirectory) {
    val nav = LocalNavigator.currentOrThrow
    var input by remember { mutableStateOf("") }
    var pendingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val needsLanguage = sites.firstOrNull { it.id == pendingId && it.languageOff }
    if (needsLanguage != null) {
        AlertDialog(
            onDismissRequest = { pendingId = null },
            title = { Text(needsLanguage.source.visualName) },
            text = { Text(stringResource(MR.strings.om_language_notice)) },
            confirmButton = {
                TextButton(onClick = {
                    directory.setEnabled(needsLanguage, true)
                    pendingId = null
                }) { Text(stringResource(MR.strings.om_enable)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingId = null }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
    OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(stringResource(MR.strings.om_search_sites)) },
    )
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val repeated = remember(sites) { duplicateHosts(sites.map { it.host to it.source.lang }) }
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val filters = listOf(MR.strings.omf_all, MR.strings.o2_ar, MR.strings.o2_enabled,
            MR.strings.o2_disabled, MR.strings.latest, MR.strings.o2_overlap)
        items(filters.size) { index ->
            androidx.compose.material3.FilterChip(filter == index, { filter = index },
                { Text(stringResource(filters[index])) })
        }
    }
    if (filter == 1) {
        if (sites.any { it.enabled && it.source.lang == "ar" }) {
            TextButton(onClick = { nav.push(eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen(language = "ar")) }) {
                Text(stringResource(MR.strings.o2_arsearch))
            }
        } else Text(stringResource(MR.strings.o2_noar))
    }
    val list = rememberLazyListState()
    val ids = remember(sites) { sites.map { it.id } }
    var draft by remember(ids) { mutableStateOf(ids) }
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        draft = moveSite(draft, from.key as Long, to.key as Long)
    }
    LaunchedEffect(reorder.isAnyItemDragging, draft) {
        if (!reorder.isAnyItemDragging && draft != ids) directory.saveOrder(draft)
    }
    val rows = remember(sites, draft, input, filter) {
        val ranks = sourceRanks(draft)
        sites.filter { site ->
            site.matches(input) && when (filter) {
                1 -> site.source.lang == "ar"
                2 -> site.enabled
                3 -> !site.enabled
                4 -> site.source.supportsLatest
                5 -> (site.host to site.source.lang) in repeated
                else -> true
            }
        }.sortedBy { ranks[it.id] }
    }
    val up = stringResource(MR.strings.om_up)
    val down = stringResource(MR.strings.om_down)
    if (rows.isEmpty()) Text(stringResource(MR.strings.om_no_sites))
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(rows, key = { _, site -> site.id }) { index, site ->
            ReorderableItem(reorder, site.id) { dragging ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (dragging) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    shadowElevation = if (dragging) 6.dp else 0.dp,
                ) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (input.isBlank() && filter == 0) {
                                Icon(
                                    Icons.Outlined.DragHandle,
                                    stringResource(MR.strings.om_reorder) + " " + site.source.visualName,
                                    Modifier.size(48.dp).longPressDraggableHandle().semantics {
                                        customActions = buildList {
                                            if (index > 0) add(CustomAccessibilityAction(up) {
                                                draft = moveSite(draft, site.id, rows[index - 1].id)
                                                true
                                            })
                                            if (index < rows.lastIndex) add(CustomAccessibilityAction(down) {
                                                draft = moveSite(draft, site.id, rows[index + 1].id)
                                                true
                                            })
                                        }
                                    }.padding(12.dp),
                                )
                            }
                            Row(
                                Modifier.weight(1f).clickable(enabled = site.enabled) {
                                    nav.push(BrowseSourceScreen(site.id, Listing.Popular.query))
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SourceIcon(site.source)
                                Column(Modifier.weight(1f)) {
                                    Text(site.source.visualName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        site.host ?: stringResource(MR.strings.om_no_host),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            IconButton(onClick = { directory.togglePin(site) }) {
                                Icon(
                                    if (site.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                    stringResource(if (site.pinned) MR.strings.action_unpin else MR.strings.action_pin) +
                                        " " + site.source.visualName,
                                    tint = if (site.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = site.enabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && site.languageOff) pendingId = site.id else directory.setEnabled(site, enabled)
                                },
                                modifier = Modifier.padding(end = 10.dp).semantics { contentDescription = site.source.visualName },
                            )
                        }
                        if (site.enabled) SiteCheck(site)
                    }
                }
            }
        }
    }
}
