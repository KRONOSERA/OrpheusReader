package eu.kanade.domain.ui.model

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

/** Stable wire IDs. The same string key also accepts enum names from old backups. */
internal object ThemeSelection {
    const val KEY = "pref_app_theme"
    const val DEFAULT = "default"
    const val DYNAMIC = "dynamic"

    private val aliases = mapOf(
        "DEFAULT" to DEFAULT,
        "MONET" to DYNAMIC,
        "GREEN_APPLE" to "green-apple",
        "CATPPUCCIN" to "catppuccin",
        "LAVENDER" to "lavender",
        "MIDNIGHT_DUSK" to "midnight-dusk",
        "NORD" to "nord",
        "STRAWBERRY_DAIQUIRI" to "strawberry-daiquiri",
        "TAKO" to "tako",
        "TEALTURQUOISE" to "teal-turquoise",
        "TIDAL_WAVE" to "tidal-wave",
        "YINYANG" to "yin-yang",
        "YOTSUBA" to "yotsuba",
        "MONOCHROME" to "monochrome",
        "DARK_BLUE" to "midnight-dusk",
        "HOT_PINK" to "strawberry-daiquiri",
        "BLUE" to "tidal-wave",
    )

    fun canonical(value: String): String = aliases[value] ?: value

    fun preference(store: PreferenceStore): Preference<String> {
        val stored = store.getString(KEY, DEFAULT)
        val raw = stored.get()
        val id = canonical(raw)
        if (raw != id) stored.set(id)
        // A restore can write a legacy name after the singleton has already been created.
        return store.getObjectFromString(KEY, DEFAULT, ::canonical, ::canonical)
    }
}
