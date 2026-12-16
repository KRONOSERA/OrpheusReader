package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal fun layoutTitle(id: String) = when (id) {
    "library" -> MR.strings.label_library
    "queue" -> MR.strings.label_download_queue
    "offline" -> MR.strings.om22_offline
    "explore" -> MR.strings.om22_explore
    "history" -> MR.strings.label_recent_manga
    "updates" -> MR.strings.label_recent_updates
    "sites" -> MR.strings.om_manage
    "extensions" -> MR.strings.label_extensions
    "local" -> MR.strings.label_local
    "smart" -> MR.strings.o2_collections
    "stats" -> MR.strings.label_stats
    "themes" -> MR.strings.omf_studio
    "continue" -> MR.strings.orpheus_continue
    "updated" -> MR.strings.om22_chapters
    "recent" -> MR.strings.om22_recent
    "suggestions" -> MR.strings.orpheus_suggested
    "drawer" -> MR.strings.om22_sidebar
    else -> MR.strings.orpheus_home
}

internal object LayoutSettingsScreen : Screen() {
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val prefs = remember { Injekt.get<UiPreferences>() }
        val start by prefs.startPage.collectAsState()
        var panel by rememberSaveable { mutableStateOf("drawer") }
        Scaffold(topBar = {
            AppBar(title = stringResource(MR.strings.om22_layout), navigateUp = nav::pop, scrollBehavior = it)
        }) { padding ->
            key(panel) {
                val isHome = panel == "home"
                val target = if (isHome) prefs.homeLayout else prefs.sidebarLayout
                val defaults = if (isHome) NavigationLayout.home else NavigationLayout.drawer
                var rows by remember {
                    mutableStateOf(NavigationLayout.decode(target.get(), defaults, if (isHome) prefs.hiddenShelves.get() else emptySet()))
                }
                fun save(value: List<LayoutItem>) {
                    rows = value
                    target.set(NavigationLayout.encode(value))
                }
                val state = rememberLazyListState()
                val reorder = rememberReorderableLazyListState(state) { from, to ->
                    save(NavigationLayout.move(rows, rows.indexOfFirst { it.id == from.key }, rows.indexOfFirst { it.id == to.key }))
                }
                val up = stringResource(MR.strings.om_up)
                val down = stringResource(MR.strings.om_down)
                LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), state = state) {
                    item {
                        Text(stringResource(MR.strings.om22_start), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("home", "library", "explore").forEach { id ->
                                FilterChip(start == id, onClick = { prefs.startPage.set(id) },
                                    label = { Text(stringResource(layoutTitle(id))) })
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 12.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("drawer", "home").forEach { id ->
                                FilterChip(panel == id, onClick = { panel = id },
                                    label = { Text(stringResource(layoutTitle(id))) })
                            }
                            TextButton(onClick = { save(defaults) }) { Text(stringResource(MR.strings.action_reset)) }
                        }
                        Text(stringResource(MR.strings.om22_layout_tip), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                    }
                    itemsIndexed(rows, key = { _, item -> item.id }) { index, item ->
                        ReorderableItem(reorder, item.id) { dragging ->
                            Surface(tonalElevation = if (dragging) 4.dp else 0.dp, shape = MaterialTheme.shapes.medium) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    val title = stringResource(layoutTitle(item.id))
                                    Icon(Icons.Outlined.DragHandle, stringResource(MR.strings.om_reorder) + " " + title,
                                        Modifier.size(48.dp).longPressDraggableHandle().semantics {
                                            customActions = buildList {
                                                if (index > 0) add(CustomAccessibilityAction(up) {
                                                    save(NavigationLayout.move(rows, index, index - 1))
                                                    true
                                                })
                                                if (index < rows.lastIndex) add(CustomAccessibilityAction(down) {
                                                    save(NavigationLayout.move(rows, index, index + 1))
                                                    true
                                                })
                                            }
                                        }.padding(12.dp))
                                    Row(Modifier.weight(1f).heightIn(min = 56.dp).toggleable(item.visible, role = Role.Switch) { shown ->
                                        save(rows.map { if (it.id == item.id) it.copy(visible = shown) else it })
                                    }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(title, Modifier.weight(1f))
                                        Switch(checked = item.visible, onCheckedChange = null)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
