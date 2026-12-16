package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import eu.kanade.presentation.theme.activeArt
import eu.kanade.presentation.theme.ThemeStudio
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import coil3.compose.AsyncImage
import eu.kanade.domain.base.BasePreferences
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.BrowseTab
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreenModel.Listing
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.download.OfflineScreen
import tachiyomi.presentation.core.util.collectAsState
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.stats.StatsScreen
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

data object DownloadsTab : Tab {
    override val options: TabOptions
        @Composable
        get() = TabOptions(
            index = 3u,
            title = stringResource(MR.strings.pref_category_downloads),
            icon = rememberVectorPainter(Icons.Outlined.Download),
        )

    @Composable
    override fun Content() {
        DownloadQueueScreen.Content()
    }
}

data object OrpheusTab : Tab {
    override val options: TabOptions
        @Composable
        get() = TabOptions(
            index = 0u,
            title = stringResource(MR.strings.orpheus_home),
            icon = rememberVectorPainter(Icons.Outlined.Home),
        )

    @Composable
    override fun Content() {
        val context = LocalContext.current
        LaunchedEffect(Unit) { (context as? MainActivity)?.ready = true }
        val prefs = remember { Injekt.get<BasePreferences>() }
        val offline by remember { prefs.downloadedOnly.changes() }.collectAsState(prefs.downloadedOnly.get())
        val privateMode by remember { prefs.incognitoMode.changes() }.collectAsState(prefs.incognitoMode.get())
        var retry by remember { mutableIntStateOf(0) }
        val hide = remember { Injekt.get<eu.kanade.tachiyomi.core.security.PrivacyPreferences>().hideHomePreviews }
        val hidden by remember { hide.changes() }.collectAsState(hide.get())
        if (privateMode || hidden) {
            HomeFeed(ReadingShelf(), offline, masked = true) {}
            return
        }
        key(offline, privateMode, retry) {
            val shelf by remember { ReadingShelfModel().observe(offline) }.collectAsState(initial = null)
            HomeFeed(shelf, offline) { retry++ }
        }
    }
}

@Composable
private fun HomeFeed(shelf: ReadingShelf?, offline: Boolean, masked: Boolean = false, retry: () -> Unit) {
    val nav = LocalNavigator.currentOrThrow
    val tabs = LocalTabNavigator.current
    val prefs = remember { Injekt.get<eu.kanade.domain.ui.UiPreferences>() }
    val sidebar by prefs.sidebarLayout.collectAsState()
    val feed by prefs.homeLayout.collectAsState()
    val destinations = remember(sidebar) { NavigationLayout.decode(sidebar, NavigationLayout.drawer).filter { it.visible } }
    val sections = remember(feed) {
        NavigationLayout.decode(feed, NavigationLayout.home, prefs.hiddenShelves.get()).filter { it.visible }.map { it.id }
    }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (drawer.isOpen || drawer.targetValue == DrawerValue.Open) {
                    Image(
                        painterResource(R.drawable.ic_launcher_foreground), stringResource(MR.strings.app_name),
                        Modifier.fillMaxWidth().height(122.dp).activeArt(true).padding(12.dp),
                    )
                } else {
                    Spacer(Modifier.height(122.dp))
                }
                destinations.forEach { entry ->
                    NavigationDrawerItem(
                        label = { Text(stringResource(layoutTitle(entry.id))) }, selected = false,
                        onClick = {
                            scope.launch {
                                drawer.close()
                                when (entry.id) {
                                    "library" -> tabs.current = LibraryTab
                                    "offline" -> nav.push(OfflineScreen)
                                    "explore" -> tabs.current = BrowseTab
                                    "queue" -> nav.push(DownloadQueueScreen)
                                    "history" -> tabs.current = HistoryTab
                                    "updates" -> tabs.current = UpdatesTab
                                    "smart" -> nav.push(SmartShelves())
                                    "local" -> nav.push(BrowseSourceScreen(LocalSource.ID, Listing.Popular.query))
                                    "sites" -> { BrowseTab.showSites(); tabs.current = BrowseTab }
                                    "extensions" -> { BrowseTab.showExtension(); tabs.current = BrowseTab }
                                    "themes" -> nav.push(ThemeStudio())
                                    "stats" -> nav.push(StatsScreen())
                                }
                            }
                        },
                    )
                }
                androidx.compose.material3.HorizontalDivider(Modifier.padding(16.dp))
                NavigationDrawerItem(
                    label = { Text(stringResource(MR.strings.om22_layout)) }, selected = false,
                    onClick = { scope.launch { drawer.close(); nav.push(LayoutSettingsScreen) } },
                )
            }
        },
    ) {
        HomeList(shelf, offline, masked, retry, nav, tabs, sections) { scope.launch { drawer.open() } }
    }
}

@Composable
private fun HomeList(
    shelf: ReadingShelf?, offline: Boolean, masked: Boolean, retry: () -> Unit,
    nav: cafe.adriel.voyager.navigator.Navigator,
    tabs: cafe.adriel.voyager.navigator.tab.TabNavigator,
    sections: List<String>,
    openDrawer: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item("header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = openDrawer) {
                    Icon(Icons.Outlined.Menu, stringResource(MR.strings.omf_menu))
                }
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(42.dp))
                Text(
                    stringResource(MR.strings.app_name),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (!offline) {
                    IconButton(onClick = { nav.push(GlobalSearchScreen()) }) {
                        Icon(Icons.Outlined.Search, stringResource(MR.strings.action_global_search))
                    }
                }
            }
        }
        if (masked || shelf == null || shelf.failed) {
            item("status") {
                when {
                    masked -> Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(MR.strings.omx_hidden), style = MaterialTheme.typography.titleLarge)
                            Button(onClick = { tabs.current = LibraryTab }) { Text(stringResource(MR.strings.label_library)) }
                        }
                    }
                    shelf == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    shelf.failed -> Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(stringResource(MR.strings.orpheus_error))
                        TextButton(onClick = retry) { Text(stringResource(MR.strings.action_retry)) }
                    }
                }
            }
        } else {
            val rows = mapOf("recent" to shelf.recent, "updated" to shelf.updated, "suggestions" to shelf.suggestions)
            val available = sections.filter {
                it == "continue" || (!rows[it].isNullOrEmpty() && (it != "updated" || !offline))
            }
            available.forEach { part ->
                item(part) {
                    if (part == "continue") Spotlight(shelf, offline)
                    else CoverRow(stringResource(layoutTitle(part)), rows.getValue(part))
                }
            }
            if (available.isEmpty()) item {
                TextButton(onClick = { nav.push(LayoutSettingsScreen) }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(MR.strings.om22_layout))
                }
            }
        }
    }
}

@Composable
private fun Spotlight(shelf: ReadingShelf, offline: Boolean) {
    val context = LocalContext.current
    val tabs = LocalTabNavigator.current
    val nav = LocalNavigator.currentOrThrow
    val last = shelf.last
    val featured = shelf.added.firstOrNull()
    val cover = last?.coverData ?: featured?.manga?.asMangaCover()
    val title = last?.title ?: featured?.manga?.title
    val id = last?.mangaId ?: featured?.id
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0xFF171419)).heightIn(min = 208.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Image(
                painterResource(R.drawable.ic_launcher_foreground),
                null,
                Modifier.align(Alignment.TopEnd).size(144.dp),
                alpha = 0.35f,
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Color(0x99460D24), Color(0xF5100A10))),
            ),
        )
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val headingRes = when {
                last != null -> MR.strings.orpheus_continue
                offline -> MR.strings.orpheus_offline
                featured != null -> MR.strings.orpheus_added
                else -> MR.strings.orpheus_welcome
            }
            Text(
                stringResource(headingRes),
                color = Color(0xFFFFCEDA),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.semantics { heading() },
            )
            val fallback = if (offline) MR.strings.orpheus_offline_empty else MR.strings.orpheus_intro
            Text(
                title ?: stringResource(fallback),
                color = Color.White,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = if (title != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Button(
                onClick = {
                    when {
                        last != null -> context.startActivity(
                            ReaderActivity.newIntent(context, last.mangaId, shelf.resumeId ?: last.chapterId),
                        )
                        id != null -> nav.push(MangaScreen(id))
                        offline -> tabs.current = LibraryTab
                        else -> tabs.current = BrowseTab
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC143C), contentColor = Color.White),
            ) {
                val action = when {
                    last != null -> MR.strings.action_resume
                    id != null -> MR.strings.orpheus_details
                    offline -> MR.strings.label_library
                    else -> MR.strings.orpheus_explore
                }
                Text(stringResource(action))
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 18.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun CoverRow(title: String, entries: List<LibraryManga>) {
    val nav = LocalNavigator.currentOrThrow
    SectionTitle(title)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(entries, key = { it.id }) { entry ->
            Column(
                Modifier.width(116.dp).clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) { nav.push(MangaScreen(entry.id)) },
            ) {
                Box {
                    MangaCover.Book(
                        data = entry.manga.asMangaCover(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                    )
                    if (entry.unreadCount > 0) {
                        Surface(
                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                entry.unreadCount.toString(),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
                Text(
                    entry.manga.title,
                    modifier = Modifier.padding(top = 6.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
