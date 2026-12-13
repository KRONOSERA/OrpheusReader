package eu.kanade.presentation.theme

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.UUID
import kotlin.math.roundToInt

internal class ImportTheme(private val shared: String = "") : Screen() {
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val resolver = LocalContext.current.contentResolver
        val scope = rememberCoroutineScope()
        var text by rememberSaveable { mutableStateOf(shared) }
        var source by rememberSaveable { mutableIntStateOf(0) }
        var scheme by rememberSaveable { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        fun open(load: suspend () -> ThemeFile) {
            if (busy) return
            busy = true
            failed = false
            scope.launch {
                try {
                    val json = withContext(Dispatchers.IO) { ThemeTransfer.encode(load()) }
                    nav.replace(ThemeEditor(json))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
        val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) open {
                require(uri.scheme == "content")
                checkNotNull(resolver.openInputStream(uri)).use { ThemeTransfer.parse(ThemeTransfer.read(it)) }
            }
        }
        Scaffold(topBar = {
            AppBar(title = stringResource(MR.strings.omf_import), navigateUp = nav::pop, scrollBehavior = it)
        }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(MR.strings.omf_hint))
                OutlinedButton(enabled = !busy, onClick = {
                    try { choose.launch(arrayOf("*/*")) } catch (_: Exception) { failed = true }
                }) { Text(stringResource(MR.strings.omf_file)) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("JSON / YAML / URL", "Base16", "Base24").forEachIndexed { index, title ->
                        FilterChip(source == index, { source = index }, { Text(title) }, enabled = !busy)
                    }
                }
                if (source == 0) {
                    OutlinedTextField(text, { if (it.length <= ThemeTransfer.LIMIT) text = it }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(MR.strings.omf_paste)) }, minLines = 3, maxLines = 6, enabled = !busy)
                } else {
                    Text("github.com/tinted-theming/schemes", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(scheme, { scheme = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(MR.strings.omf_loadbase)) }, placeholder = { Text("nord") }, enabled = !busy)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(MR.strings.omf_failed), color = MaterialTheme.colorScheme.error)
                Button(enabled = !busy && (if (source == 0) text else scheme).isNotBlank(), onClick = {
                    val value = text.trim()
                    val index = source
                    val slug = scheme
                    open {
                        when {
                            index != 0 -> ThemeTransfer.fetch(ThemeTransfer.repository(if (index == 1) "base16" else "base24", slug))
                            value.startsWith("https://", true) -> ThemeTransfer.fetch(value)
                            else -> ThemeTransfer.parse(value)
                        }
                    }
                }) { Text(stringResource(if (failed) MR.strings.action_retry else MR.strings.omf_load)) }
            }
        }
    }
}

internal class ThemeEditor(private val initial: String, private val editing: String? = null) : Screen() {
    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val prefs = remember { Injekt.get<UiPreferences>() }
        var raw by rememberSaveable { mutableStateOf(initial) }
        val file = remember(raw) { ThemeTransfer.parse(raw) }
        fun change(next: ThemeFile) { raw = ThemeTransfer.encode(next) }
        var name by rememberSaveable { mutableStateOf(file.name) }
        var dark by rememberSaveable { mutableStateOf(true) }
        var seed by rememberSaveable { mutableStateOf(file.dark.primary) }
        var picker by rememberSaveable { mutableIntStateOf(-1) }
        var full by remember { mutableStateOf(false) }
        val palette = if (dark) file.dark else file.light
        val spec = remember(file) { file.spec("preview") }
        val validName = remember(name) { runCatching { file.copy(name = name.trim()).validate() }.isSuccess }
        val columns = listOf(MR.strings.omf_background, MR.strings.omf_surface, MR.strings.omf_text,
            MR.strings.omf_primary, MR.strings.omf_secondary, MR.strings.omf_error)
        val gradient = spec.effects?.stops?.map { it.color.hex() }.orEmpty()
        val values = palette.list() + seed + gradient
        if (picker in values.indices) {
            ColorDialog(values[picker], { picker = -1 }) { hex ->
                when (picker) {
                    6 -> seed = hex
                    in 0..5 -> {
                        val new = Swatches.of(palette.list().toMutableList().apply { set(picker, hex) })
                        change(if (dark) file.copy(dark = new, strict = false) else file.copy(light = new, strict = false))
                    }
                    else -> change(file.copy(gradient = gradient.toMutableList().apply { set(picker - 7, hex) }))
                }
                picker = -1
            }
        }
        Scaffold(topBar = {
            AppBar(title = stringResource(MR.strings.omf_studio), navigateUp = nav::pop, scrollBehavior = it)
        }) { padding ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp)) {
                val previewHeight = minOf(138.dp, maxHeight * .25f)
                Column {
                    if (previewHeight >= 68.dp) {
                        val preview = stringResource(MR.strings.omf_preview)
                        MiniLibrary(spec, spec.variant(dark, false),
                            Modifier.fillMaxWidth().height(previewHeight).semantics { contentDescription = preview })
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(name, { name = it.take(64) }, Modifier.fillMaxWidth(), isError = !validName, singleLine = true,
                            label = { Text(stringResource(MR.strings.omf_name)) })
                        SwatchButton(MR.strings.omf_seed, seed) { picker = 6 }
                        OutlinedButton(onClick = {
                            change(file.copy(light = Swatches.seed(seed, false), dark = Swatches.seed(seed, true), strict = false))
                        }) { Text(stringResource(MR.strings.omf_generate)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!dark, { dark = false }, { Text(stringResource(MR.strings.omf_light)) })
                            FilterChip(dark, { dark = true }, { Text(stringResource(MR.strings.omf_dark)) })
                        }
                        val ratio = palette.minimumContrast()
                        Text(stringResource(MR.strings.omf_contrast, "%.2f".format(ratio) + " ∶ 1"))
                        if (ratio < 4.5f) Text(stringResource(MR.strings.omf_warning), color = MaterialTheme.colorScheme.error)
                        columns.forEachIndexed { index, label ->
                            SwatchButton(label, values[index]) { picker = index }
                        }
                        val radiusLabel = stringResource(MR.strings.omf_radius, file.radius)
                        Text(radiusLabel)
                        Slider(file.radius.toFloat(), { change(file.copy(radius = it.roundToInt())) },
                            modifier = Modifier.semantics { contentDescription = radiusLabel }, valueRange = 0f..32f)
                        Text(stringResource(MR.strings.omf_effect), style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val labels = listOf(MR.strings.omf_none, MR.strings.omf_gradient, MR.strings.omf_drift,
                                MR.strings.omf_petals, MR.strings.omf_gold, MR.strings.omf_tide, MR.strings.omf_stars, MR.strings.omf_bloom)
                            labels.forEachIndexed { index, label ->
                                val type = EffectType.entries.getOrNull(index - 1)?.name.orEmpty()
                                FilterChip(file.effect == type, { change(file.copy(effect = type, gradient = emptyList())) },
                                    { Text(stringResource(label)) })
                            }
                        }
                        gradient.forEachIndexed { index, value ->
                            val label = when (index) {
                                0 -> MR.strings.omf_start
                                gradient.lastIndex -> MR.strings.omf_end
                                else -> MR.strings.omf_secondary
                            }
                            SwatchButton(label, value) { picker = 7 + index }
                        }
                        if (gradient.isNotEmpty()) {
                            if (file.effect != "GRADIENT") {
                                val speedLabel = stringResource(MR.strings.omf_speed, file.speed)
                                Text(speedLabel)
                                Slider(file.speed.toFloat(), { change(file.copy(speed = it.roundToInt())) },
                                    modifier = Modifier.semantics { contentDescription = speedLabel }, valueRange = 25f..200f)
                            }
                            val intensityLabel = stringResource(MR.strings.omf_strength, file.intensity)
                            Text(intensityLabel)
                            Slider(file.intensity.toFloat(), { change(file.copy(intensity = it.roundToInt())) },
                                modifier = Modifier.semantics { contentDescription = intensityLabel }, valueRange = 0f..150f)
                        }
                    }
                    if (full) Text(stringResource(MR.strings.omf_full))
                    Button(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), enabled = validName, onClick = {
                        val records = ThemeTransfer.saved(prefs.customThemes.get()).filterNot { it.id == editing }
                        if (records.size >= 50) {
                            full = true
                        } else {
                            val id = editing ?: "custom-" + UUID.randomUUID()
                            prefs.customThemes.set(ThemeTransfer.save(records + SavedTheme(id, file.copy(name = name.trim()))))
                            prefs.selectTheme(id)
                            nav.pop()
                        }
                    }) { Text(stringResource(if (editing == null) MR.strings.omf_save else MR.strings.omf_savechanges)) }
                }
            }
        }
    }
}

@Composable
private fun SwatchButton(title: StringResource, value: String, click: () -> Unit) {
    OutlinedButton(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.size(24.dp).background(value.rgb(), CircleShape))
        Text(stringResource(title), Modifier.weight(1f).padding(horizontal = 8.dp))
        Text("#" + value.removePrefix("#"))
    }
}

@Composable
private fun ColorDialog(start: String, close: () -> Unit, accept: (String) -> Unit) {
    var hex by rememberSaveable { mutableStateOf(start.removePrefix("#")) }
    val rgb = runCatching { hex.rgb() }.getOrNull()
    val color = rgb ?: start.rgb()
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(MR.strings.omf_hex)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(56.dp).background(color, MaterialTheme.shapes.medium))
                OutlinedTextField(hex, { hex = it.removePrefix("#").take(6) }, prefix = { Text("#") },
                    isError = rgb == null, singleLine = true, label = { Text(stringResource(MR.strings.omf_hex)) })
                listOf(MR.strings.omf_red, MR.strings.omf_green, MR.strings.omf_blue).forEachIndexed { index, label ->
                    val values = listOf(color.red, color.green, color.blue)
                    val channel = stringResource(label)
                    Text(channel + " · " + (values[index] * 255).roundToInt())
                    Slider(values[index], { f ->
                        val next = values.toMutableList().apply { set(index, f) }
                        hex = Color(next[0], next[1], next[2]).hex()
                    }, modifier = Modifier.semantics { contentDescription = channel }, steps = 254)
                }
            }
        },
        confirmButton = { TextButton(enabled = rgb != null, onClick = { accept(color.hex()) }) { Text(stringResource(MR.strings.action_apply)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}
