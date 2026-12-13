package eu.kanade.tachiyomi.ui.reader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ReadingMetricsTest {
    private val day = LocalDate.of(2026, 12, 12)

    @Test
    fun pageEntryUsesOneBasedNumbersAndArabicDigits() {
        assertEquals(0, pageIndex(" 1 ", 15))
        assertEquals(11, pageIndex("١٢", 15))
        assertEquals(14, pageIndex("۱۵", 15))
    }

    @Test
    fun invalidPagesNeverSelectAnotherPage() {
        for (text in listOf("", "-1", "0", "000", "١٦", "1.2", "3a", "99999999999")) {
            assertNull(pageIndex(text, 15))
        }
        assertNull(pageIndex("1", -1))
    }

    @Test
    fun savedPageKeysSeparateSourcesAndDifferentPaths() {
        val first = ReadingJournal.chapterKey(1, "ab", "c")
        assertEquals(64, first.length)
        assertEquals(first, ReadingJournal.chapterKey(1, "ab", "c"))
        assertNotEquals(first, ReadingJournal.chapterKey(2, "ab", "c"))
        assertNotEquals(first, ReadingJournal.chapterKey(1, "a", "bc"))
    }

    @Test
    fun timerExcludesHiddenIntervalsAndDoesNotBackfillAfterResume() {
        val timer = ReadingClock()
        timer.interact(0)
        assertEquals(0L, timer.sample(0, true, false))
        assertEquals(1000L, timer.sample(1000, true, false))
        assertEquals(0L, timer.sample(2000, false, false))
        assertEquals(0L, timer.sample(3000, true, false))
        assertEquals(1000L, timer.sample(4000, true, false))
        timer.pause()
        assertEquals(0L, timer.sample(5000, true, false))
        assertEquals(0L, timer.sample(25000, true, false))
        assertEquals(2000L, timer.elapsed)
    }

    @Test
    fun inactivityStopsTheClockAndTouchRestartsIt() {
        val timer = ReadingClock()
        timer.interact(0)
        for (i in 0L..155L) timer.sample(i * 1000L, true, false)
        assertEquals(120_000L, timer.elapsed)
        timer.interact(156_000L)
        assertEquals(0L, timer.sample(156_000, true, false))
        assertEquals(1000L, timer.sample(157_000, true, false))
    }

    @Test
    fun privateTimeCanTriggerReminderButNeverAddsToJournal() {
        val timer = ReadingClock()
        timer.interact(0)
        timer.schedule(1)
        for (i in 0L..60L) assertEquals(0L, timer.sample(1000L * i, true, true))
        assertTrue(timer.due)
        assertEquals(0L, timer.sample(61_000, true, true))
        timer.schedule(5)
        assertFalse(timer.due)
        assertEquals(300_000L, timer.remaining)
        assertEquals(0L, timer.sample(62_000, true, false))
        timer.schedule(0)
        assertNull(timer.remaining)
    }

    @Test
    fun midnightSplitsOnlyTheIntervalActuallyRead() {
        val zone = ZoneId.of("Africa/Casablanca")
        val midnight = day.atStartOfDay(zone).toInstant()
        assertEquals(mapOf(day.minusDays(1) to 750L, day to 250L), splitReadingTime(midnight.plusMillis(250), 1000, zone))
        assertEquals(mapOf(day.minusDays(1) to 1000L), splitReadingTime(midnight, 1000, zone))
        assertTrue(splitReadingTime(Instant.EPOCH, 0, zone).isEmpty())
    }

    @Test
    fun weeklyTotalsUseSevenLocalDatesAndRetainYesterdayStreak() {
        val week = readingWeek(
            day,
            mapOf(
                day to 59000L,
                day.minusDays(1) to MINUTE_MS,
                day.minusDays(2) to MINUTE_MS,
                day.minusDays(4) to MINUTE_MS,
                day.minusDays(7) to 90 * MINUTE_MS,
            ),
        )
        assertEquals(7, week.days.size)
        assertEquals(239000L, week.total)
        assertEquals(2, week.streak)
        assertEquals(day, week.days.last().date)
    }

    @Test
    fun goalProgressIsBoundedAndEmptyHistoryShowsZeros() {
        val empty = readingWeek(day, emptyMap())
        assertEquals(0L, empty.total)
        assertEquals(0, empty.streak)
        assertEquals(0f, empty.goalProgress(20))
        val week = readingWeek(day, mapOf(day to 10 * MINUTE_MS))
        assertEquals(1, week.streak)
        assertEquals(0.5f, week.goalProgress(20))
        assertEquals(1f, week.goalProgress(5))
    }
}
