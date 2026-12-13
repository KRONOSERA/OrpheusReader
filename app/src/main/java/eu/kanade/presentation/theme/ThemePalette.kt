package eu.kanade.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.theme.colorscheme.MonetCompatColorScheme
import kotlinx.serialization.Serializable
import tachiyomi.i18n.MR

internal fun String.rgb(): Color {
    val digits = removePrefix("#")
    require(digits.length == 6 && digits.all { it.digitToIntOrNull(16) != null })
    return Color(digits.toLong(16) or 0xFF000000L)
}

internal fun Color.hex() = (toArgb() and 0xffffff).toString(16).uppercase().padStart(6, '0')

internal fun mix(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t,
    a.green + (b.green - a.green) * t,
    a.blue + (b.blue - a.blue) * t,
)

internal fun ink(fill: Color) = if (contrast(fill, Color.White) > contrast(fill, Color.Black)) Color.White else Color.Black

@Serializable
internal data class Swatches(
    val background: String,
    val surface: String,
    val text: String,
    val primary: String,
    val secondary: String,
    val error: String,
) {
    fun list() = listOf(background, surface, text, primary, secondary, error)

    fun minimumContrast(): Float = minOf(contrast(text.rgb(), surface.rgb()), contrast(text.rgb(), background.rgb()))

    fun colors(dark: Boolean, strict: Boolean): ColorScheme {
        val bg = background.rgb()
        val panel = surface.rgb()
        val fg = text.rgb()
        val a = primary.rgb()
        val b = secondary.rgb()
        val c = mix(a, b, .5f)
        val e = if (strict) a else error.rgb()
        val readableInk = fg.readableOn(panel)
        fun tier(t: Float): Color {
            if (strict) return bg
            val candidate = mix(panel, fg, t)
            return if (contrast(readableInk, candidate) >= 4.5f) candidate else panel
        }
        fun container(color: Color) = if (strict) bg else mix(panel, color, if (dark) .24f else .14f)
        fun fixed(color: Color, t: Float) = if (strict) Color.White else mix(Color.White, color, t)
        val scheme = if (dark) darkColorScheme() else lightColorScheme()
        return scheme.copy(
            background = bg, onBackground = fg, surface = panel, onSurface = fg,
            primary = a, onPrimary = ink(a), primaryContainer = container(a), onPrimaryContainer = fg,
            secondary = b, onSecondary = ink(b), secondaryContainer = container(b), onSecondaryContainer = fg,
            tertiary = if (strict) b else c, onTertiary = ink(if (strict) b else c),
            tertiaryContainer = container(c), onTertiaryContainer = fg,
            error = e, onError = ink(e), errorContainer = container(e), onErrorContainer = fg,
            inverseSurface = fg, inverseOnSurface = bg, inversePrimary = bg,
            surfaceTint = a, surfaceVariant = tier(.06f), onSurfaceVariant = fg,
            surfaceDim = tier(if (dark) 0f else .08f), surfaceBright = tier(if (dark) .09f else 0f),
            surfaceContainerLowest = bg, surfaceContainerLow = panel, surfaceContainer = tier(.025f),
            surfaceContainerHigh = tier(.05f), surfaceContainerHighest = tier(.08f),
            outline = if (strict) fg else mix(panel, fg, .68f), outlineVariant = if (strict) fg else mix(panel, fg, .32f),
            scrim = Color.Black,
            primaryFixed = fixed(a, .20f), primaryFixedDim = fixed(a, .33f),
            onPrimaryFixed = Color.Black, onPrimaryFixedVariant = Color.Black,
            secondaryFixed = fixed(b, .20f), secondaryFixedDim = fixed(b, .33f),
            onSecondaryFixed = Color.Black, onSecondaryFixedVariant = Color.Black,
            tertiaryFixed = fixed(c, .20f), tertiaryFixedDim = fixed(c, .33f),
            onTertiaryFixed = Color.Black, onTertiaryFixedVariant = Color.Black,
        )
    }

    companion object {
        fun of(values: List<String>): Swatches {
            require(values.size == 6)
            values.forEach { it.rgb() }
            return Swatches(values[0], values[1], values[2], values[3], values[4], values[5])
        }

        fun from(c: ColorScheme) = Swatches(
            c.background.hex(), c.surface.hex(), c.onSurface.hex(), c.primary.hex(), c.secondary.hex(), c.error.hex(),
        )

        fun seed(hex: String, dark: Boolean) = from(MonetCompatColorScheme.generateColorSchemeFromSeed(hex.rgb(), dark))
    }
}

@Serializable
internal data class ThemeFile(
    val name: String,
    val light: Swatches,
    val dark: Swatches,
    val format: String = "orpheus-theme",
    val version: Int = 1,
    val radius: Int = 12,
    val strict: Boolean = false,
    val effect: String = "",
    val gradient: List<String> = emptyList(),
    val speed: Int = 100,
    val intensity: Int = 100,
) {
    fun validate(): ThemeFile {
        require(format == "orpheus-theme" && version == 1)
        require(name.isNotBlank() && name.length <= 64 && name.none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' })
        require(radius in 0..32 && speed in 25..200 && intensity in 0..150)
        require(effect.isEmpty() || EffectType.entries.any { it.name == effect })
        require(gradient.isEmpty() || gradient.size in 2..3)
        (light.list() + dark.list() + gradient).forEach { it.rgb() }
        return this
    }

    fun spec(id: String, title: StringResource = MR.strings.omf_custom, custom: Boolean = true): ThemeSpec {
        fun variant(swatches: Swatches, darkMode: Boolean): ThemeVariant {
            val v = swatches.colors(darkMode, strict).toVariant(darkMode)
            return if (strict) v.copy(success = v.colors.primary, warning = v.colors.secondary) else v
        }
        val fx = if (effect.isBlank()) null else {
            val type = EffectType.valueOf(effect)
            val values = gradient.ifEmpty { defaultStops(type, dark) }
            val stops = values.mapIndexed { index, value ->
                GradientStop(index.toFloat() / (values.size - 1), value.rgb())
            }
            ThemeEffects(type, stops, stops, speed / 100f, intensity / 100f)
        }
        return ThemeSpec(id, title, variant(light, false), variant(dark, true), radius.dp, fx, name.takeIf { custom })
    }
}

internal fun defaultStops(type: EffectType, swatches: Swatches): List<String> = when (type) {
    EffectType.NEON_DRIFT -> listOf("00F0FF", "7A2CFF", "FF2E97")
    EffectType.SLOW_BLOOM -> listOf("6050DC", "3B2FA0")
    EffectType.GOLD_SHIMMER -> listOf("E0B15A", "8C6BD1")
    EffectType.PETAL_FALL -> listOf("F6A5C0", "B39DDB")
    else -> listOf(swatches.primary, swatches.secondary)
}
