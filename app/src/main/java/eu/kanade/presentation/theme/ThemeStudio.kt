package eu.kanade.presentation.theme

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
internal fun ThemeStudioLink() {
    val nav = LocalNavigator.currentOrThrow
    val spec = LocalThemeSpec.current
    Row(
        Modifier.fillMaxWidth().clickable { nav.push(ThemeStudio()) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MiniLibrary(spec, LocalThemeVariant.current, Modifier.width(102.dp).height(86.dp))
        Column(Modifier.weight(1f)) {
            Text(spec.customName ?: stringResource(spec.name), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(MR.strings.omf_browse), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun MiniLibrary(spec: ThemeSpec, variant: ThemeVariant, modifier: Modifier = Modifier) {
    val c = variant.colors
    Column(modifier.clip(RoundedCornerShape(spec.cornerRadius)).background(c.background)) {
        Row(
            Modifier.fillMaxWidth().height(27.dp).background(c.surface).themeArt(spec, true, c.surface, c.primary)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c.primary))
            Box(Modifier.weight(.65f).height(4.dp).background(c.onSurface, CircleShape))
            Spacer(Modifier.weight(.35f))
            Box(Modifier.size(7.dp).border(1.dp, c.onSurface, CircleShape))
        }
        Row(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { index ->
                val colors = when (index) {
                    0 -> listOf(c.primary, c.primaryContainer, c.inverseSurface)
                    1 -> listOf(c.secondaryContainer, c.secondary, c.surface)
                    else -> listOf(c.tertiary, c.inverseSurface, c.primary)
                }
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                    .background(Brush.linearGradient(colors))
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val peak = when (index) { 0 -> .64f; 1 -> .18f; else -> .89f }
                        val ridge = Path().apply {
                            moveTo(0f, .72f * h)
                            lineTo(peak * w, .32f * h)
                            lineTo(w, .68f * h)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        val near = Path().apply {
                            moveTo(0f, .53f * h)
                            lineTo(.58f * w, .78f * h)
                            lineTo(w, .64f * h)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        val sun = Offset((1f - peak) * w, h * .32f)
                        val radius = minOf(w, h) * (.18f + .05f * index)
                        onDrawBehind {
                            drawCircle(c.onPrimary, radius, sun, alpha = .85f)
                            drawPath(ridge, c.secondary, alpha = .8f)
                            drawPath(near, c.primary)
                        }
                    }) {
                    Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(6.dp).background(c.secondary, CircleShape))
                    Box(Modifier.align(Alignment.BottomStart).padding(4.dp).fillMaxWidth(.68f).height(3.dp).background(c.onPrimary, CircleShape))
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(c.surfaceContainer).padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            repeat(4) { index ->
                Box(Modifier.size(if (index == 0) 20.dp else 6.dp, 6.dp)
                    .background(if (index == 0) c.primary else c.onSurfaceVariant, CircleShape))
            }
        }
    }
}

private data class ThemeTile(val id: String, val title: String, val custom: SavedTheme?, val animated: Boolean)

internal class ThemeStudio : Screen() {
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val prefs = remember { Injekt.get<UiPreferences>() }
        val current by prefs.themeId.collectAsState()
        val customs by prefs.customThemes.collectAsState()
        val fav by prefs.themeFavorites.collectAsState()
        val recent by prefs.recentThemes.collectAsState()
        val amoled by prefs.themeDarkAmoled.collectAsState()
        val saved = remember(customs) { ThemeTransfer.saved(customs) }
        val selectedId = if (saved.any { it.id == current }) current else ThemeRegistry.effectiveId(current)
        val favorites = remember(fav) { fav.split(",").filter(String::isNotBlank).toSet() }
        val titles = ThemeRegistry.ids().map { id ->
            ThemeTile(id, stringResource(ThemeRegistry.title(id)), null, ThemeRegistry.data(id)?.effect?.isNotEmpty() == true)
        } + saved.map { ThemeTile(it.id, it.file.name, it, it.file.effect.isNotBlank() && it.file.effect != "GRADIENT") }
        var query by rememberSaveable { mutableStateOf("") }
        var filter by rememberSaveable { mutableIntStateOf(0) }
        val dark = when (filter) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
        val matches = titles.filter {
            it.title.contains(query.trim(), true) || it.id.replace('-', ' ').contains(query.trim(), true)
        }.filter { (filter != 3 || it.animated) && (filter != 4 || it.custom != null) }
        val byId = matches.associateBy { it.id }
        val selectedTile = titles.first { it.id == selectedId }
        val actions = stringResource(MR.strings.omf_selected)
        val all = stringResource(MR.strings.omf_all)
        val stars = stringResource(MR.strings.omf_favs)
        val history = stringResource(MR.strings.omf_recent)
        val groups = buildList {
            if (filter == 0 && query.isBlank()) {
                add(stars to matches.filter { it.id in favorites })
                add(history to recent.split(",").mapNotNull(byId::get).distinct())
            }
            add(all to matches)
        }
        Scaffold(topBar = {
            AppBar(title = stringResource(MR.strings.omf_studio), navigateUp = nav::pop, scrollBehavior = it)
        }) { padding ->
            LazyVerticalGrid(
                columns = GridCells.Adaptive(148.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(actions, style = MaterialTheme.typography.labelLarge)
                        ThemeActions(selectedTile, prefs, saved)
                        MotionControls(prefs)
                        OutlinedTextField(
                            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text(stringResource(MR.strings.omf_search)) },
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(MR.strings.omf_all, MR.strings.omf_dark, MR.strings.omf_light, MR.strings.omf_animated, MR.strings.omf_custom)
                                .forEachIndexed { index, res ->
                                    FilterChip(filter == index, { filter = index }, { Text(stringResource(res)) })
                                }
                        }
                        if (filter in 1..2) Text(stringResource(MR.strings.omf_modehint), style = MaterialTheme.typography.bodySmall)
                        if (matches.isEmpty()) Text(stringResource(if (filter == 4) MR.strings.omf_customhint else MR.strings.omf_empty))
                    }
                }
                groups.forEachIndexed { group, (label, entries) ->
                    if (entries.isEmpty()) return@forEachIndexed
                    if (filter == 0 && query.isBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    }
                    items(entries, key = { "$group-" + it.id }) { tile ->
                        val checked = tile.id == selectedId
                        val spec = if (tile.custom != null) remember(tile.custom) { tile.custom.file.spec(tile.id) }
                            else rememberThemeSpec(tile.id)
                        val variant = remember(spec, dark, amoled) { spec.variant(dark, amoled) }
                        val starred = tile.id in favorites
                        Surface(
                            modifier = Modifier.fillMaxWidth().semantics { selected = checked },
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = if (checked) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            onClick = {
                                prefs.selectTheme(tile.id)
                                if (filter in 1..2) prefs.themeMode.set(if (dark) eu.kanade.domain.ui.model.ThemeMode.DARK else eu.kanade.domain.ui.model.ThemeMode.LIGHT)
                            },
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                Box {
                                    MiniLibrary(spec, variant, Modifier.fillMaxWidth().height(122.dp))
                                    if (checked) Icon(
                                        Icons.Filled.CheckCircle, null,
                                        Modifier.align(Alignment.TopEnd).padding(4.dp).background(variant.colors.onPrimary, CircleShape),
                                        tint = variant.colors.primary,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(tile.title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
                                    IconButton(onClick = {
                                        prefs.themeFavorites.set((if (starred) favorites - tile.id else favorites + tile.id).joinToString(","))
                                    }) {
                                        Icon(if (starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                            stringResource(if (starred) MR.strings.omf_unstar else MR.strings.omf_star, tile.title))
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
private fun ThemeActions(tile: ThemeTile, prefs: UiPreferences, saved: List<SavedTheme>) {
    val nav = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spec = LocalThemeSpec.current
    val file = tile.custom?.file ?: ThemeRegistry.data(tile.id)?.copy(name = tile.title)
        ?: ThemeFile(tile.title, Swatches.from(spec.light.colors), Swatches.from(spec.dark.colors))
    var deleting by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }
    var pending by rememberSaveable { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            result = withContext(Dispatchers.IO) {
                runCatching {
                    require(pending.isNotEmpty() && uri.scheme == "content")
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(pending.encodeToByteArray()) }
                }.isSuccess
            }
            pending = ""
        }
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(tile.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { nav.push(ThemeEditor(ThemeTransfer.encode(file.copy(name = tile.title)))) }) {
                    Text(stringResource(if (tile.custom == null) MR.strings.omf_edit else MR.strings.omf_create))
                }
                OutlinedButton(onClick = { nav.push(ImportTheme()) }) { Text(stringResource(MR.strings.omf_import)) }
                if (tile.custom != null) OutlinedButton(onClick = { nav.push(ThemeEditor(ThemeTransfer.encode(file), tile.id)) }) {
                    Text(stringResource(MR.strings.omf_modify))
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    pending = ThemeTransfer.encode(file)
                    try { export.launch("Orpheus-theme.json") } catch (_: Exception) { result = false }
                }) { Text(stringResource(MR.strings.omf_export)) }
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, ThemeTransfer.encode(file))
                        }, null))
                    } catch (_: Exception) { result = false }
                }) { Text(stringResource(MR.strings.omf_share)) }
                if (tile.custom != null) TextButton(onClick = { deleting = true }) { Text(stringResource(MR.strings.omf_remove)) }
            }
            result?.let { Text(stringResource(if (it) MR.strings.omf_written else MR.strings.omf_ioerror)) }
        }
    }
    if (deleting && tile.custom != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(MR.strings.omf_confirm, tile.title)) },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                prefs.selectTheme("default")
                prefs.themeFavorites.set(prefs.themeFavorites.get().split(",").filterNot { it == tile.id }.joinToString(","))
                prefs.recentThemes.set(prefs.recentThemes.get().split(",").filterNot { it == tile.id }.joinToString(","))
                prefs.customThemes.set(ThemeTransfer.save(saved.filterNot { it.id == tile.id }))
            }) { Text(stringResource(MR.strings.omf_remove)) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}

internal class ThemeSamples : PreviewParameterProvider<String> {
    override val values: Sequence<String> get() = ThemeRegistry.ids(31).asSequence()
}

@Preview(widthDp = 320, heightDp = 396, apiLevel = 35)
@Composable
private fun CatalogPreview(@PreviewParameter(ThemeSamples::class) id: String) {
    val spec = rememberThemeSpec(id)
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(spec.name))
        MiniLibrary(spec, spec.dark, Modifier.fillMaxWidth().height(154.dp))
        MiniLibrary(spec, spec.light, Modifier.fillMaxWidth().height(154.dp))
    }
}
