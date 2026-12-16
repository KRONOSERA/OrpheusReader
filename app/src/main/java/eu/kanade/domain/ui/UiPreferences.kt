package eu.kanade.domain.ui

import eu.kanade.domain.ui.model.TabletUiMode
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.ThemeSchedule
import eu.kanade.domain.ui.model.ThemeSelection
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class UiPreferences(
    preferenceStore: PreferenceStore,
) {

    val themeMode: Preference<ThemeMode> = preferenceStore.getEnum("pref_theme_mode_key", ThemeMode.DARK)

    val themeId: Preference<String> = ThemeSelection.preference(preferenceStore)

    val themeSchedule: Preference<ThemeSchedule> = preferenceStore.getObjectFromInt(
        "orpheus_theme_schedule",
        ThemeSchedule.DEFAULT,
        ThemeSchedule::encode,
        ThemeSchedule::decode,
    )

    fun effectiveThemeMode(): ThemeMode = themeSchedule.get().effectiveMode(themeMode.get())

    val themeDarkAmoled: Preference<Boolean> = preferenceStore.getBoolean("pref_theme_dark_amoled_key", true)

    val startPage = preferenceStore.getString("orpheus_start", "home")
    val homeLayout = preferenceStore.getString("orpheus_home_layout", "")
    val sidebarLayout = preferenceStore.getString("orpheus_sidebar_layout", "")
    val hiddenShelves = preferenceStore.getStringSet("orpheus_hidden_shelves", emptySet())
    val customThemes = preferenceStore.getString("orpheus_themes_v1", "[]")
    val themeFavorites = preferenceStore.getString("orpheus_theme_favorites", "")
    val recentThemes = preferenceStore.getString("orpheus_recent_themes", "")
    val animatedThemes = preferenceStore.getBoolean("orpheus_motion", true)
    val effectLevel = preferenceStore.getInt("orpheus_motion_level", 2)

    fun selectTheme(id: String) {
        themeId.set(id)
        recentThemes.set((listOf(id) + recentThemes.get().split(",")).filter { it.isNotBlank() }.distinct().take(6).joinToString(","))
    }

    val relativeTime: Preference<Boolean> = preferenceStore.getBoolean("relative_time_v2", true)

    val dateFormat: Preference<String> = preferenceStore.getString("app_date_format", "")

    val tabletUiMode: Preference<TabletUiMode> = preferenceStore.getEnum("tablet_ui_mode", TabletUiMode.AUTOMATIC)

    val imagesInDescription: Preference<Boolean> = preferenceStore.getBoolean("pref_render_images_description", true)

    companion object {
        fun dateFormat(format: String): DateTimeFormatter = when (format) {
            "" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
            else -> DateTimeFormatter.ofPattern(format, Locale.getDefault())
        }
    }
}
