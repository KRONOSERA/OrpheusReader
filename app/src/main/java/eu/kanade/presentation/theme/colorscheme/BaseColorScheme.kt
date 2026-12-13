package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.ColorScheme

/** Existing palette providers. Application and preview selection live in ThemeRegistry. */
internal abstract class BaseColorScheme {
    abstract val darkScheme: ColorScheme
    abstract val lightScheme: ColorScheme
}
