package eu.kanade.presentation.theme

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.*

/** Interpolate roles without composing a second navigator, reader or activity. */
@Composable
internal fun transitionColors(target: ColorScheme): ColorScheme {
    var current by remember { mutableStateOf(target) }
    val live = MotionClock.policy.allowed
    LaunchedEffect(target, live) {
        val start = current
        if (live && start !== target) {
            animate(0f, 1f, animationSpec = tween(220)) { progress, _ ->
                current = start.blend(target, progress)
            }
        }
        current = target
    }
    return if (live) current else target
}

private fun ColorScheme.blend(next: ColorScheme, t: Float) = copy(
    primary = mix(primary, next.primary, t),
    onPrimary = mix(onPrimary, next.onPrimary, t),
    primaryContainer = mix(primaryContainer, next.primaryContainer, t),
    onPrimaryContainer = mix(onPrimaryContainer, next.onPrimaryContainer, t),
    inversePrimary = mix(inversePrimary, next.inversePrimary, t),
    secondary = mix(secondary, next.secondary, t),
    onSecondary = mix(onSecondary, next.onSecondary, t),
    secondaryContainer = mix(secondaryContainer, next.secondaryContainer, t),
    onSecondaryContainer = mix(onSecondaryContainer, next.onSecondaryContainer, t),
    tertiary = mix(tertiary, next.tertiary, t),
    onTertiary = mix(onTertiary, next.onTertiary, t),
    tertiaryContainer = mix(tertiaryContainer, next.tertiaryContainer, t),
    onTertiaryContainer = mix(onTertiaryContainer, next.onTertiaryContainer, t),
    background = mix(background, next.background, t),
    onBackground = mix(onBackground, next.onBackground, t),
    surface = mix(surface, next.surface, t),
    onSurface = mix(onSurface, next.onSurface, t),
    surfaceVariant = mix(surfaceVariant, next.surfaceVariant, t),
    onSurfaceVariant = mix(onSurfaceVariant, next.onSurfaceVariant, t),
    surfaceTint = mix(surfaceTint, next.surfaceTint, t),
    inverseSurface = mix(inverseSurface, next.inverseSurface, t),
    inverseOnSurface = mix(inverseOnSurface, next.inverseOnSurface, t),
    error = mix(error, next.error, t),
    onError = mix(onError, next.onError, t),
    errorContainer = mix(errorContainer, next.errorContainer, t),
    onErrorContainer = mix(onErrorContainer, next.onErrorContainer, t),
    outline = mix(outline, next.outline, t),
    outlineVariant = mix(outlineVariant, next.outlineVariant, t),
    scrim = mix(scrim, next.scrim, t),
    surfaceBright = mix(surfaceBright, next.surfaceBright, t),
    surfaceDim = mix(surfaceDim, next.surfaceDim, t),
    surfaceContainer = mix(surfaceContainer, next.surfaceContainer, t),
    surfaceContainerHigh = mix(surfaceContainerHigh, next.surfaceContainerHigh, t),
    surfaceContainerHighest = mix(surfaceContainerHighest, next.surfaceContainerHighest, t),
    surfaceContainerLow = mix(surfaceContainerLow, next.surfaceContainerLow, t),
    surfaceContainerLowest = mix(surfaceContainerLowest, next.surfaceContainerLowest, t),
    primaryFixed = mix(primaryFixed, next.primaryFixed, t),
    primaryFixedDim = mix(primaryFixedDim, next.primaryFixedDim, t),
    onPrimaryFixed = mix(onPrimaryFixed, next.onPrimaryFixed, t),
    onPrimaryFixedVariant = mix(onPrimaryFixedVariant, next.onPrimaryFixedVariant, t),
    secondaryFixed = mix(secondaryFixed, next.secondaryFixed, t),
    secondaryFixedDim = mix(secondaryFixedDim, next.secondaryFixedDim, t),
    onSecondaryFixed = mix(onSecondaryFixed, next.onSecondaryFixed, t),
    onSecondaryFixedVariant = mix(onSecondaryFixedVariant, next.onSecondaryFixedVariant, t),
    tertiaryFixed = mix(tertiaryFixed, next.tertiaryFixed, t),
    tertiaryFixedDim = mix(tertiaryFixedDim, next.tertiaryFixedDim, t),
    onTertiaryFixed = mix(onTertiaryFixed, next.onTertiaryFixed, t),
    onTertiaryFixedVariant = mix(onTertiaryFixedVariant, next.onTertiaryFixedVariant, t),
).readablePairs()
