package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.base.BasePreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.browse.migration.search.MigrateSearchScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.Normalizer

private val punctuation = Regex("[^\\p{L}\\p{N}]+")
internal fun titleKey(title: String) =
    Normalizer.normalize(title, Normalizer.Form.NFKD).lowercase().replace("ـ", "").replace(punctuation, "")

internal fun shelfItems(data: List<LibraryManga>, filter: Int, query: String): List<LibraryManga> {
    val all = data.distinctBy { it.id }
    val duplicates = if (filter == 6) all.groupingBy { titleKey(it.manga.title) }.eachCount() else emptyMap()
    val search = titleKey(query)
    val keys = all.associate { it.id to titleKey(it.manga.title) }
    val matches = all.filter { entry ->
        val manga = entry.manga
        val key = keys.getValue(entry.id)
        val inShelf = when (filter) {
            1 -> (entry.hasStarted || entry.lastRead > 0) && entry.unreadCount > 0
            2 -> !entry.hasStarted && entry.lastRead == 0L
            3 -> entry.totalChapters > 0 && entry.unreadCount == 0L
            4 -> entry.hasBookmarks
            5 -> entry.hasStarted && entry.unreadCount in 1L..5L
            6 -> key.isNotEmpty() && (duplicates[key] ?: 0) > 1
            else -> true
        }
        inShelf && (search.isEmpty() || key.contains(search) || titleKey(manga.author.orEmpty()).contains(search) ||
            manga.genre.orEmpty().any { titleKey(it).contains(search) })
    }
    return when (filter) {
        1 -> matches.sortedByDescending { it.lastRead }
        5 -> matches.sortedBy { it.unreadCount }
        else -> matches.sortedBy { keys.getValue(it.id) }
    }
}

private data class ShelfResult(
    val items: List<LibraryManga>,
    val failed: Boolean = false,
    val sources: List<Long> = emptyList(),
)

internal class SmartShelves(private val initial: Int = 0) : Screen() {
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val sources = remember { Injekt.get<SourceManager>() }
        val offlinePref = remember { Injekt.get<BasePreferences>().downloadedOnly }
        val offline by remember { offlinePref.changes() }.collectAsState(offlinePref.get())
        var attempt by remember { mutableIntStateOf(0) }
        var filter by rememberSaveable { mutableIntStateOf(initial) }
        var query by rememberSaveable { mutableStateOf("") }
        val indices = listOf(MR.strings.omf_all, MR.strings.o2_reading, MR.strings.o2_unopened,
            MR.strings.o2_caught, MR.strings.o2_saved, MR.strings.o2_near, MR.strings.o2_duplicates)
        val library = remember(attempt, offline) {
            val manager = Injekt.get<DownloadManager>()
            Injekt.get<GetLibraryManga>().subscribe().map { entries ->
                if (offline) entries.filter { it.manga.isLocal() || manager.getDownloadCount(it.manga) > 0 } else entries
            }.flowOn(Dispatchers.IO)
        }
        var selectedSource by rememberSaveable { mutableStateOf<Long?>(null) }
        val state = rememberLazyShelf(library, filter, query, selectedSource)
        Scaffold(topBar = {
            AppBar(title = stringResource(MR.strings.o2_collections), navigateUp = nav::pop, scrollBehavior = it)
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(MR.strings.o2_library_filter)) })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    indices.forEachIndexed { i, label ->
                        FilterChip(filter == i, { filter = i }, { Text(stringResource(label)) })
                    }
                }
                if (state != null && (state.sources.size > 1 || selectedSource != null)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selectedSource == null, { selectedSource = null }, { Text(stringResource(MR.strings.om22_sources)) })
                        state.sources.forEach { id ->
                            FilterChip(selectedSource == id, { selectedSource = if (selectedSource == id) null else id },
                                { Text(sources.getOrStub(id).toString()) })
                        }
                    }
                }
                if (filter == 6) Text(stringResource(MR.strings.o2_duplicate_hint), style = MaterialTheme.typography.bodySmall)
                when {
                    state == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.failed -> Button(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                    state.items.isEmpty() -> Text(stringResource(MR.strings.o2_empty))
                    else -> key(filter, query, selectedSource) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                            items(state.items, key = { it.id }) { entry ->
                                Surface(onClick = { nav.push(MangaScreen(entry.id)) }, shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainer) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        MangaCover.Book(data = entry.manga.asMangaCover(), modifier = Modifier.width(66.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(entry.manga.title, style = MaterialTheme.typography.titleMedium)
                                            Text(sources.getOrStub(entry.manga.source).name, style = MaterialTheme.typography.bodySmall)
                                            Text(stringResource(MR.strings.o2_unread, entry.unreadCount.toInt()),
                                                style = MaterialTheme.typography.labelMedium)
                                            if (!offline && filter == 6 && !entry.manga.isLocal()) {
                                                TextButton(onClick = { nav.push(MigrateSearchScreen(entry.id)) }) {
                                                    Text(stringResource(MR.strings.o2_migrate))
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
        }
    }
}

@Composable
private fun rememberLazyShelf(
    library: Flow<List<LibraryManga>>, filter: Int, query: String, source: Long?,
): ShelfResult? {
    val sourceFilter by rememberUpdatedState(source)
    val currentFilter by rememberUpdatedState(filter)
    val input by rememberUpdatedState(query)
    return key(library) {
        remember(library) {
            combine(library, snapshotFlow { Triple(currentFilter, input, sourceFilter) }) { entries, options ->
                val filtered = shelfItems(entries, options.first, options.second)
                ShelfResult(
                    items = if (options.third == null) filtered else filtered.filter { it.manga.source == options.third },
                    sources = entries.map { it.manga.source }.distinct(),
                )
            }.flowOn(Dispatchers.Default).catch { emit(ShelfResult(emptyList(), true)) }
        }.collectAsState(initial = null).value
    }
}
