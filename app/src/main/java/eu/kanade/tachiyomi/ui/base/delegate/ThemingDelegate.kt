package eu.kanade.tachiyomi.ui.base.delegate

import android.app.Activity
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.theme.ThemeRegistry
import eu.kanade.tachiyomi.R
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

interface ThemingDelegate {
    fun applyAppTheme(activity: Activity)

    companion object {
        fun getThemeResIds(id: String, isAmoled: Boolean): List<Int> = buildList(2) {
            add(ThemeRegistry.viewStyle(id))
            if (isAmoled) add(R.style.ThemeOverlay_Tachiyomi_Amoled)
        }
    }
}

class ThemingDelegateImpl : ThemingDelegate {
    override fun applyAppTheme(activity: Activity) {
        val prefs = Injekt.get<UiPreferences>()
        val id = prefs.themeId.get()
        val amoled = prefs.themeDarkAmoled.get()
        ThemingDelegate.getThemeResIds(id, amoled).forEach(activity::setTheme)
    }
}
