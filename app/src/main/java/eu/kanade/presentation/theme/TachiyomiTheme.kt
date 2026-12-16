package eu.kanade.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.ThemeSelection
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
fun TachiyomiTheme(content: @Composable () -> Unit) {
    val preferences = remember { Injekt.get<UiPreferences>() }
    val id by preferences.themeId.collectAsState()
    val amoled by preferences.themeDarkAmoled.collectAsState()
    val raw by preferences.customThemes.collectAsState()
    val saved = remember(raw) { ThemeTransfer.saved(raw) }
    val enabled by preferences.animatedThemes.collectAsState()
    val level by preferences.effectLevel.collectAsState()
    val strength = if (enabled) Strength.entries.getOrNull(level) ?: Strength.Off else Strength.Off
    CompositionLocalProvider(LocalStrength provides strength) {
        ApplyTheme(rememberThemeSpec(id, saved), amoled, content, animate = enabled && level > 0)
    }
}

@Composable
internal fun rememberThemeSpec(id: String, saved: List<SavedTheme> = emptyList()): ThemeSpec {
    val context = LocalContext.current
    val configuration = if (id == ThemeSelection.DYNAMIC) LocalConfiguration.current else null
    return remember(id, context, configuration, saved) { ThemeRegistry.resolve(context, id, saved) }
}

@Composable
fun TachiyomiPreviewTheme(
    themeId: String = ThemeSelection.DEFAULT,
    isAmoled: Boolean = false,
    content: @Composable () -> Unit,
) {
    ApplyTheme(rememberThemeSpec(themeId), isAmoled, content)
}

@Composable
private fun ApplyTheme(spec: ThemeSpec, isAmoled: Boolean, content: @Composable () -> Unit, animate: Boolean = false) {
    val dark = isSystemInDarkTheme()
    val variant = remember(spec, dark, isAmoled) { spec.variant(dark, isAmoled) }
    val colors = if (animate && !(dark && isAmoled)) transitionColors(variant.colors) else variant.colors
    val shapes = remember(spec.cornerRadius) {
        val radius = spec.cornerRadius
        Shapes(
            extraSmall = RoundedCornerShape(radius / 3f),
            small = RoundedCornerShape(radius * (2f / 3f)),
            medium = RoundedCornerShape(radius),
            large = RoundedCornerShape(radius * (4f / 3f)),
            extraLarge = RoundedCornerShape(radius * (7f / 3f)),
        )
    }
    CompositionLocalProvider(LocalThemeSpec provides spec, LocalThemeVariant provides variant, LocalPureBlack provides (dark && isAmoled)) {
        MaterialExpressiveTheme(colorScheme = colors, shapes = shapes, content = content)
    }
}
