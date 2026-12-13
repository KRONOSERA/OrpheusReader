package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Default theme
 * Orpheus Manga adaptation of the Material 3 palette
 *
 * Key colors:
 * Primary #DC143C
 * Secondary #DC143C
 * Tertiary #47A84A
 * Neutral #919094
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFFF809C),
        onPrimary = Color(0xFF490016),
        primaryContainer = Color(0xFF7D1236),
        onPrimaryContainer = Color(0xFFFFD9E1),
        inversePrimary = Color(0xFFB20F3C),
        secondary = Color(0xFFFF809C), // Unread badge
        onSecondary = Color(0xFF490016), // Unread badge text
        secondaryContainer = Color(0xFF7D1236), // Navigation bar selector pill & pro
        onSecondaryContainer = Color(0xFFFFD9E1), // Navigation bar selector icon
        tertiary = Color(0xFF7ADC77), // Downloaded badge
        onTertiary = Color(0xFF003909), // Downloaded badge text
        tertiaryContainer = Color(0xFF005312),
        onTertiaryContainer = Color(0xFF95F990),
        background = Color(0xFF160F14),
        onBackground = Color(0xFFF8EFF2),
        surface = Color(0xFF160F14),
        onSurface = Color(0xFFF8EFF2),
        surfaceVariant = Color(0xFF23181E), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFDCC0CB),
        surfaceTint = Color(0xFFFF809C),
        inverseSurface = Color(0xFFF8EFF2),
        inverseOnSurface = Color(0xFF160F14),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFFA78C97),
        outlineVariant = Color(0xFF574048),
        surfaceContainerLowest = Color(0xFF120E11),
        surfaceContainerLow = Color(0xFF171419),
        surfaceContainer = Color(0xFF23181E), // Navigation bar background
        surfaceContainerHigh = Color(0xFF302129),
        surfaceContainerHighest = Color(0xFF3C2B33),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFFB20F3C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9E1),
        onPrimaryContainer = Color(0xFF410015),
        inversePrimary = Color(0xFFFF809C),
        secondary = Color(0xFFB20F3C), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFFFD9E1), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF410015), // Navigation bar selector icon
        tertiary = Color(0xFF006E1B), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFF95F990),
        onTertiaryContainer = Color(0xFF002203),
        background = Color(0xFFFFFAFB),
        onBackground = Color(0xFF160F14),
        surface = Color(0xFFFFFAFB),
        onSurface = Color(0xFF160F14),
        surfaceVariant = Color(0xFFFCECF0), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF574048),
        surfaceTint = Color(0xFFB20F3C),
        inverseSurface = Color(0xFF37262C),
        inverseOnSurface = Color(0xFFFFF0F4),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF876D77),
        outlineVariant = Color(0xFFDCC0CB),
        surfaceContainerLowest = Color(0xFFFFF5F7),
        surfaceContainerLow = Color(0xFFFFF1F4),
        surfaceContainer = Color(0xFFFCECF0), // Navigation bar background
        surfaceContainerHigh = Color(0xFFF8E5EB),
        surfaceContainerHighest = Color(0xFFF8E5EB),
    )
}
