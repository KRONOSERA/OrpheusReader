package eu.kanade.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource

internal enum class EffectType { GRADIENT, NEON_DRIFT, PETAL_FALL, GOLD_SHIMMER, SLOW_TIDE, STARFIELD, SLOW_BLOOM }

internal data class GradientStop(val position: Float, val color: Color) {
    init {
        require(position in 0f..1f && color != Color.Unspecified)
    }
}

internal data class ThemeEffects(
    val type: EffectType,
    val stops: List<GradientStop>,
    val fallback: List<GradientStop>,
    val speed: Float = 1f,
    val intensity: Float = 1f,
) {
    init {
        require(speed.isFinite() && speed > 0f && intensity.isFinite() && intensity >= 0f)
        for (gradient in listOf(stops, fallback)) {
            require(gradient.size in 2..16)
            require(gradient.first().position == 0f && gradient.last().position == 1f)
            require(gradient.zipWithNext().all { (a, b) -> a.position < b.position })
        }
    }
}

/** ColorScheme carries the complete Material 3 role set, including fixed colors. */
internal data class ThemeVariant(
    val colors: ColorScheme,
    val readerBackground: Color,
    val success: Color,
    val warning: Color,
) {
    fun blackSurfaces(): ThemeVariant = if (colors.background == Color.Black && colors.surface == Color.Black) this else copy(
        readerBackground = Color.Black,
        colors = colors.copy(
            background = Color.Black,
            onBackground = Color.White,
            surface = Color.Black,
            onSurface = Color.White,
            surfaceDim = Color.Black,
            surfaceBright = Color(0xFF232323),
            surfaceVariant = Color(0xFF101010),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF080808),
            surfaceContainer = Color(0xFF0C0C0C),
            surfaceContainerHigh = Color(0xFF131313),
            surfaceContainerHighest = Color(0xFF1B1B1B),
        ).readablePairs(),
    )
}

internal data class ThemeSpec(
    val id: String,
    val name: StringResource,
    val light: ThemeVariant,
    val dark: ThemeVariant,
    val cornerRadius: Dp = 12.dp,
    val effects: ThemeEffects? = null,
    val customName: String? = null,
) {
    init {
        require(id.isNotBlank() && cornerRadius.value in 0f..64f)
    }

    fun variant(isDark: Boolean, amoled: Boolean): ThemeVariant = when {
        !isDark -> light
        amoled -> dark.blackSurfaces()
        else -> dark
    }
}

internal val LocalThemeSpec = staticCompositionLocalOf<ThemeSpec> { error("ThemeSpec missing") }
internal val LocalThemeVariant = staticCompositionLocalOf<ThemeVariant> { error("ThemeVariant missing") }

internal fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

internal fun Color.readableOn(background: Color): Color {
    if (contrast(this, background) >= 4.5f) return this
    val target = ink(background)
    var low = 0f
    var high = 1f
    repeat(10) {
        val t = (low + high) / 2
        if (contrast(mix(this, target, t), background) >= 4.55f) high = t else low = t
    }
    return mix(this, target, high)
}

/** Retain original foreground colors wherever they meet AA on their paired fill. */
internal fun ColorScheme.readablePairs(): ColorScheme = copy(
    onPrimary = onPrimary.readableOn(primary),
    onPrimaryContainer = onPrimaryContainer.readableOn(primaryContainer),
    onSecondary = onSecondary.readableOn(secondary),
    onSecondaryContainer = onSecondaryContainer.readableOn(secondaryContainer),
    onTertiary = onTertiary.readableOn(tertiary),
    onTertiaryContainer = onTertiaryContainer.readableOn(tertiaryContainer),
    onBackground = onBackground.readableOn(background),
    onSurface = onSurface.readableOn(surface),
    onSurfaceVariant = onSurfaceVariant.readableOn(surfaceVariant),
    inverseOnSurface = inverseOnSurface.readableOn(inverseSurface),
    onError = onError.readableOn(error),
    onErrorContainer = onErrorContainer.readableOn(errorContainer),
    onPrimaryFixed = onPrimaryFixed.readableOn(primaryFixedDim),
    onPrimaryFixedVariant = onPrimaryFixedVariant.readableOn(primaryFixedDim),
    onSecondaryFixed = onSecondaryFixed.readableOn(secondaryFixedDim),
    onSecondaryFixedVariant = onSecondaryFixedVariant.readableOn(secondaryFixedDim),
    onTertiaryFixed = onTertiaryFixed.readableOn(tertiaryFixedDim),
    onTertiaryFixedVariant = onTertiaryFixedVariant.readableOn(tertiaryFixedDim),
)

internal fun ColorScheme.toVariant(dark: Boolean): ThemeVariant = ThemeVariant(
    colors = readablePairs(),
    readerBackground = background,
    success = (if (dark) Color(0xFF8DDEA6) else Color(0xFF065B34)).readableOn(surface),
    warning = (if (dark) Color(0xFFFFCE75) else Color(0xFF784500)).readableOn(surface),
)
