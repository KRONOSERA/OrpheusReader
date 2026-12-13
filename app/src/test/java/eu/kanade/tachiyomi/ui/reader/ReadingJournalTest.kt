package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReadingJournalTest {
    private val context = mockk<Context>()
    private val daily = mutableMapOf<String, Any>()
    private val pages = mutableMapOf<String, Any>()

    init {
        val dailyPrefs = preferences(daily)
        val pagePrefs = preferences(pages)
        every { context.getSharedPreferences("orpheus_daily", 0) } returns dailyPrefs
        every { context.getSharedPreferences("orpheus_saved_pages", 0) } returns pagePrefs
    }

    @Test
    fun clearingDailyTimeKeepsPageBookmarksAndGoals() {
        val key = ReadingJournal.chapterKey(12, "series", "chapter")
        ReadingJournal.togglePage(context, key, 15)
        ReadingJournal.togglePage(context, key, 3)
        ReadingJournal.setGoal(context, 45)
        ReadingJournal.add(context, mapOf(LocalDate.now() to 2 * MINUTE_MS))
        assertEquals(2 * MINUTE_MS, ReadingJournal.week(context).today)
        ReadingJournal.clear(context)
        assertEquals(0L, ReadingJournal.week(context).total)
        assertEquals(45, ReadingJournal.goal(context))
        assertEquals(listOf(3, 15), ReadingJournal.pages(context, key))
        assertTrue(ReadingJournal.pages(context, "different").isEmpty())
        ReadingJournal.togglePage(context, key, 15)
        ReadingJournal.togglePage(context, key, 3)
        assertTrue(pages.isEmpty())
    }

    @Test
    fun recordingCanBeDisabledWithoutErasingEarlierDays() {
        val today = LocalDate.now()
        ReadingJournal.add(context, mapOf(today to 2500L))
        ReadingJournal.setEnabled(context, false)
        ReadingJournal.add(context, mapOf(today to MINUTE_MS))
        assertFalse(ReadingJournal.enabled(context))
        assertEquals(2500L, ReadingJournal.week(context).today)
        ReadingJournal.setEnabled(context, true)
        ReadingJournal.add(context, mapOf(today to 500L))
        assertEquals(3000L, ReadingJournal.week(context).today)
    }

    @Test
    fun restoringTwicePreservesLocalMarksAndRecordingOptOut() {
        val key = ReadingJournal.chapterKey(11, "series", "chapter")
        ReadingJournal.togglePage(context, key, 7)
        ReadingJournal.setGoal(context, 35)
        ReadingJournal.add(context, mapOf(LocalDate.now() to 2 * MINUTE_MS))
        val export = ReadingJournal.snapshot(context)
        daily.clear()
        pages.clear()
        ReadingJournal.setEnabled(context, false)
        ReadingJournal.togglePage(context, key, 4)
        repeat(2) { ReadingJournal.restore(context, export) }
        assertFalse(ReadingJournal.enabled(context))
        assertEquals(2 * MINUTE_MS, ReadingJournal.week(context).today)
        assertEquals(35, ReadingJournal.goal(context))
        assertEquals(listOf(4, 7), ReadingJournal.pages(context, key))
    }

    @Test
    fun pruningKeepsTheLast365LocalDates() {
        val today = LocalDate.now()
        val old = "date:" + today.minusDays(365)
        val limit = "date:" + today.minusDays(364)
        daily[old] = MINUTE_MS
        daily[limit] = MINUTE_MS
        ReadingJournal.add(context, mapOf(today to MINUTE_MS))
        assertFalse(old in daily)
        assertTrue(limit in daily)
    }

    private fun preferences(values: MutableMap<String, Any>): SharedPreferences {
        val prefs = mockk<SharedPreferences>()
        val editor = mockk<SharedPreferences.Editor>()
        every { prefs.edit() } returns editor
        every { prefs.all } answers { values.toMutableMap() }
        every { prefs.getInt(any(), any()) } answers { values[firstArg<String>()] as? Int ?: secondArg() }
        every { prefs.getLong(any(), any()) } answers { values[firstArg<String>()] as? Long ?: secondArg() }
        every { prefs.getBoolean(any(), any()) } answers { values[firstArg<String>()] as? Boolean ?: secondArg() }
        every { prefs.getString(any(), any()) } answers { values[firstArg<String>()] as? String ?: secondArg() }
        every { prefs.getStringSet(any(), any()) } answers {
            (values[firstArg<String>()] as? Set<*>)?.filterIsInstance<String>()?.toMutableSet() ?: secondArg<Set<String>>().toMutableSet()
        }
        fun put(key: String, value: Any): SharedPreferences.Editor {
            values[key] = value
            return editor
        }
        every { editor.putInt(any(), any()) } answers { put(firstArg(), secondArg()) }
        every { editor.putLong(any(), any()) } answers { put(firstArg(), secondArg()) }
        every { editor.putBoolean(any(), any()) } answers { put(firstArg(), secondArg()) }
        every { editor.putString(any(), any()) } answers { put(firstArg(), secondArg()) }
        every { editor.putStringSet(any(), any()) } answers { put(firstArg(), secondArg()) }
        every { editor.remove(any()) } answers {
            values.remove(firstArg<String>())
            editor
        }
        every { editor.apply() } returns Unit
        every { editor.commit() } returns true
        return prefs
    }
}
