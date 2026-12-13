package eu.kanade.domain.ui

import android.content.Context
import android.content.SharedPreferences
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.ThemeSchedule
import eu.kanade.domain.ui.model.ThemeSelection
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.AndroidPreferenceStore
import java.time.LocalTime

class ThemeFoundationTest {
    private val values = mutableMapOf<String, Any>()

    private fun preferences(): UiPreferences {
        val prefs = mockk<SharedPreferences>()
        val edit = mockk<SharedPreferences.Editor>()
        every { prefs.edit() } returns edit
        every { prefs.contains(any()) } answers { values.containsKey(firstArg<String>()) }
        every { prefs.getString(any(), any()) } answers { values[firstArg<String>()] as? String ?: secondArg() }
        every { prefs.getInt(any(), any()) } answers { values[firstArg<String>()] as? Int ?: secondArg() }
        every { prefs.getBoolean(any(), any()) } answers { values[firstArg<String>()] as? Boolean ?: secondArg() }
        every { edit.putString(any(), any()) } answers { values[firstArg()] = secondArg<String>(); edit }
        every { edit.putInt(any(), any()) } answers { values[firstArg()] = secondArg<Int>(); edit }
        every { edit.putBoolean(any(), any()) } answers { values[firstArg()] = secondArg<Boolean>(); edit }
        every { edit.apply() } returns Unit
        return UiPreferences(AndroidPreferenceStore(mockk<Context>(), prefs))
    }

    @Test
    fun legacySelectionMigratesInPlaceAndRetainsOtherChoices() {
        values[ThemeSelection.KEY] = "GREEN_APPLE"
        values["pref_theme_mode_key"] = "LIGHT"
        values["pref_theme_dark_amoled_key"] = false
        val preferences = preferences()
        assertEquals("green-apple", values[ThemeSelection.KEY])
        assertEquals("green-apple", preferences.themeId.get())
        assertEquals(ThemeMode.LIGHT, preferences.themeMode.get())
        assertEquals(false, preferences.themeDarkAmoled.get())
        val saved = values.toMap()
        preferences()
        assertEquals(saved, values)
    }

    @Test
    fun legacyBackupCanBeRestoredAfterProcessInitialization() {
        val prefs = preferences()
        assertEquals("default", prefs.themeId.get())
        assertEquals(ThemeMode.DARK, prefs.themeMode.get())
        assertEquals(true, prefs.themeDarkAmoled.get())
        values[ThemeSelection.KEY] = "MONET"
        assertEquals("dynamic", prefs.themeId.get())
        values[ThemeSelection.KEY] = "custom-725"
        assertEquals("custom-725", preferences().themeId.get())
    }

    @Test
    fun selectionsSurviveRebuildingPreferenceStore() {
        val original = preferences()
        original.themeId.set("tidal-wave")
        original.themeMode.set(ThemeMode.SCHEDULED)
        original.themeDarkAmoled.set(false)
        original.themeSchedule.set(ThemeSchedule(360, 1290))
        assertEquals(360 * 1440 + 1290, values["orpheus_theme_schedule"])
        val restored = preferences()
        assertEquals("tidal-wave", restored.themeId.get())
        assertEquals(ThemeMode.SCHEDULED, restored.themeMode.get())
        assertEquals(false, restored.themeDarkAmoled.get())
        assertEquals(ThemeSchedule(360, 1290), restored.themeSchedule.get())
    }

    @Test
    fun defaultsAndBoundariesUseLocalTime() {
        val schedule = ThemeSchedule.DEFAULT
        assertEquals(ThemeMode.DARK, schedule.resolve(0))
        assertEquals(ThemeMode.DARK, schedule.resolve(419))
        assertEquals(ThemeMode.LIGHT, schedule.resolve(420))
        assertEquals(ThemeMode.LIGHT, schedule.resolve(1139))
        assertEquals(ThemeMode.DARK, schedule.resolve(1140))
        assertEquals(ThemeMode.DARK, schedule.resolve(1439))
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM)) {
            assertEquals(mode, schedule.effectiveMode(mode, LocalTime.MIDNIGHT))
        }
    }

    @Test
    fun supportsInvertedSchedulesAndOneMinuteRanges() {
        val inverted = ThemeSchedule(1100, 300)
        for (minute in 0..1439) {
            val expected = if (minute in 300 until 1100) ThemeMode.DARK else ThemeMode.LIGHT
            assertEquals(expected, inverted.resolve(minute))
        }
        val short = ThemeSchedule(0, 1439)
        assertEquals(ThemeMode.LIGHT, short.resolve(0))
        assertEquals(ThemeMode.DARK, short.resolve(1439))
        assertEquals(short, ThemeSchedule.decode(short.encode()))
    }

    @Test
    fun rejectsEqualTimesAndFallsBackOnDamagedBackups() {
        assertThrows(IllegalArgumentException::class.java) { ThemeSchedule(30, 30) }
        assertThrows(IllegalArgumentException::class.java) { ThemeSchedule(-1, 60) }
        assertThrows(IllegalArgumentException::class.java) { ThemeSchedule(0, 1440) }
        for (encoded in listOf(0, 1441, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals(ThemeSchedule.DEFAULT, ThemeSchedule.decode(encoded))
        }
    }
}
