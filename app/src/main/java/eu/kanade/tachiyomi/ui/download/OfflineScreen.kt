package eu.kanade.tachiyomi.ui.download

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.offline.OfflineCatalog
import eu.kanade.tachiyomi.data.offline.OfflineResult
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.debounce
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal object OfflineScreen : Screen() {
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val manager = remember { Injekt.get<DownloadManager>() }
        var result by remember { mutableStateOf<OfflineResult?>(null) }
        var reload by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(true) }
        var query by rememberSaveable { mutableStateOf("") }
        var order by rememberSaveable { mutableIntStateOf(0) }
        var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
        LaunchedEffect(lifecycle, reload) {
            if (lifecycle != Lifecycle.State.RESUMED) return@LaunchedEffect
            val catalog = OfflineCatalog()
            manager.completed.debounce(350).collect {
                loading = true
                result = try {
                    catalog.scan()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    OfflineResult(emptyList(), inaccessible = true)
                }
                loading = false
            }
        }
        fun read(id: Long, chapter: Long) {
            context.startActivity(ReaderActivity.newIntent(context, id, chapter).putExtra(ReaderActivity.OFFLINE_SHELF, true))
        }
        fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
        Scaffold(topBar = { behavior ->
            AppBar(
                title = stringResource(MR.strings.om22_offline), navigateUp = nav::pop, scrollBehavior = behavior,
                actions = {
                    IconButton(onClick = { reload++ }, enabled = !loading) {
                        Icon(Icons.Outlined.Refresh, stringResource(MR.strings.om22_refresh))
                    }
                },
            )
        }) { padding ->
            val current = result
            val shown = remember(current, query, order) {
                val rows = current?.titles.orEmpty().filter { it.manga.title.contains(query.trim(), ignoreCase = true) }
                when (order) {
                    1 -> rows.sortedByDescending { it.chapters.size }
                    2 -> rows.sortedByDescending { it.size }
                    else -> rows.sortedBy { it.manga.title.lowercase() }
                }
            }
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                item("link") {
                    TextButton(onClick = { nav.push(ImportScreen()) }) { Text(stringResource(MR.strings.om22_import)) }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (current?.inaccessible == true) {
                        Text(stringResource(MR.strings.om22_read_error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { reload++ }) { Text(stringResource(MR.strings.action_retry)) }
                    }
                }
                if (current == null) return@LazyColumn
                if (current.titles.isEmpty()) {
                    if (!current.inaccessible) item { Text(stringResource(MR.strings.om22_empty), Modifier.padding(vertical = 24.dp)) }
                    return@LazyColumn
                }
                item("search") {
                    Text(stringResource(MR.strings.om22_offline_stats, current.titles.size, current.count, size(current.size)),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(query, { query = it }, label = { Text(stringResource(MR.strings.action_search)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(MR.strings.om22_by_title, MR.strings.om22_count, MR.strings.om22_storage).forEachIndexed { index, label ->
                            FilterChip(order == index, onClick = { order = index }, label = { Text(stringResource(label)) })
                        }
                    }
                }
                if (shown.isEmpty()) item { Text(stringResource(MR.strings.om22_match_none)) }
                shown.forEach { row ->
                    val id = row.manga.id
                    item("t$id") {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Row(Modifier.fillMaxWidth().clickable { expanded = if (expanded == id) null else id },
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(74.dp, 108.dp).clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                                if (row.cover != null) AsyncImage(row.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Text(row.manga.title.take(1), style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(row.manga.title, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(MR.strings.om22_chapter_stats, row.chapters.size, size(row.size)),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { read(id, row.resume.chapter.id) }) {
                                    Text(stringResource(MR.strings.om22_resume) + " · " + row.resume.chapter.name)
                                }
                            }
                        }
                    }
                    if (expanded == id) items(row.chapters, key = { "c" + it.chapter.id }) { entry ->
                        ListItem(headlineContent = { Text(entry.chapter.name) },
                            supportingContent = { Text(listOfNotNull(entry.chapter.scanlator, size(entry.size)).joinToString(" · ")) },
                            modifier = Modifier.clickable { read(id, entry.chapter.id) })
                    }
                }
            }
        }
    }
}
