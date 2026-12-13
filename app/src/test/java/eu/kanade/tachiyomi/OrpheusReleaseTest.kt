package eu.kanade.tachiyomi

import eu.kanade.tachiyomi.data.backup.models.ReadingBackup
import eu.kanade.tachiyomi.data.backup.models.ReadingDay
import eu.kanade.tachiyomi.data.download.nextDownload
import eu.kanade.tachiyomi.data.download.transferStats
import eu.kanade.tachiyomi.ui.browse.duplicateHosts
import eu.kanade.tachiyomi.ui.home.buildShelf
import eu.kanade.tachiyomi.ui.home.shelfItems
import eu.kanade.tachiyomi.ui.home.titleKey
import eu.kanade.tachiyomi.ui.reader.MINUTE_MS
import eu.kanade.tachiyomi.ui.reader.ReadingPace
import eu.kanade.tachiyomi.ui.reader.monthlyReport
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import java.time.LocalDate
import java.time.ZonedDateTime

class OrpheusReleaseTest {
    private fun book(id: Long, title: String, read: Long = 0, genre: String = "Drama") = LibraryManga(
        Manga.create().copy(id = id, title = title, genre = listOf(genre), author = "Writer $id"),
        listOf(1L), 6L, read, 0L, 0L, 0L, 0L,
    )
    private val today = LocalDate.of(2026, 12, 13)

    @Test
    fun frameRateIndependentScroll() {
        for (hz in listOf(60, 90, 120)) {
            val pace = ReadingPace(10)
            val travelled = (0 until 10 * hz).sumOf { pace.pixels(2400, 1_000_000_000L / hz) }
            assertTrue(travelled in 2399..2400)
        }
    }

    @Test
    fun stallCannotSkipAnEntireScreen() {
        val pace = ReadingPace(5)
        assertEquals(0, pace.pixels(1440, -1))
        assertTrue(pace.pixels(1440, 15_000_000_000L) in 28..29)
        assertThrows(IllegalArgumentException::class.java) { ReadingPace(0) }
    }

    @Test
    fun estimateRoundsUpAndIncludesCurrentPage() {
        assertEquals(2, ReadingPace(15).minutes(2, 6))
        assertEquals(1, ReadingPace(60).minutes(6, 6))
    }

    @Test
    fun directoryChecksCompareOnlyMatchingLanguages() {
        val rows = listOf("a" to "ar", "a" to "en", null to "en", null to "en")
        assertTrue(duplicateHosts(rows).isEmpty())
        assertEquals(setOf("a" to "ar"), duplicateHosts(rows + ("a" to "ar")))
    }

    @Test
    fun scheduleUsesNextLocalTime() {
        val now = ZonedDateTime.parse("2026-12-13T23:58:40+01:00[Africa/Casablanca]")
        assertEquals(14, nextDownload(now, 2, 0).dayOfMonth)
        assertEquals(13, nextDownload(now, 23, 59).dayOfMonth)
        assertEquals(14, nextDownload(now, 23, 58).dayOfMonth)
    }

    @Test
    fun scheduleSurvivesDstGap() {
        val now = ZonedDateTime.parse("2026-03-08T01:40:00-05:00[America/New_York]")
        val next = nextDownload(now, 2, 30)
        assertTrue(next.isAfter(now))
        assertEquals(3, next.hour)
    }

    @Test
    fun transferRateAndPartialResume() {
        val stats = transferStats(2000, 4000, 40, 60)
        assertEquals(500L, stats.bytesPerSecond)
        assertEquals(8, stats.secondsLeft)
    }

    @Test
    fun noEtaFromMissingOrStaleData() {
        assertNull(transferStats(1, 0, 0, 45).secondsLeft)
        assertNull(transferStats(1, 3000, 50, 30).secondsLeft)
        assertNull(transferStats(1, 3000, 20, 100).secondsLeft)
        assertNull(transferStats(0, 3000, 20, 40).secondsLeft)
    }

    @Test
    fun arabicDiacriticsAndPresentationFormsAreSearchable() {
        assertEquals(titleKey("أبطال الليل"), titleKey("ابطـال اللَّيل"))
        assertEquals(1, shelfItems(listOf(book(1, "سُيُوف")), 0, "سيوف").size)
        assertEquals(titleKey("The Book"), titleKey("THE—BOOK"))
    }

    @Test
    fun duplicateShelfDoesNotMatchTwoCategoriesOfTheSameBook() {
        val row = book(1, "One")
        val empty = book(2, "!")
        assertTrue(shelfItems(listOf(row, row, empty, book(3, "?")), 6, "").isEmpty())
        assertEquals(2, shelfItems(listOf(row, book(4, "ONE")), 6, "").size)
    }

    @Test
    fun shelvesAreDisjointForReadingProgressAndSupportMetadataSearch() {
        val entries = listOf(book(1, "one"), book(2, "two", 2), book(3, "three", 6).copy(bookmarkCount = 1))
        for (id in 1..3) {
            val expected = listOf(2L, 1L, 3L)[id - 1]
            assertEquals(expected, shelfItems(entries, id, "").single().id)
        }
        assertEquals(3L, shelfItems(entries, 4, "Writer 3").single().id)
        assertEquals(2L, shelfItems(entries, 5, "Drama").single().id)
    }

    @Test
    fun recommendationsWeightRecentGenresAndCollapseRepeatedTitles() {
        val rows = listOf(book(1, "read", 2), book(2, "older", 4, "Sci-fi"),
            book(3, "Space", genre = "sci fi"), book(4, "Stage"), book(5, "stage"))
        assertEquals(listOf(4L, 3L), buildShelf(rows, null, null, listOf(1, 2)).suggestions.map { it.id })
    }

    @Test
    fun rollingReportHasExactWindowAndCountsGoals() {
        val totals = (0..34).associate { today.minusDays(it.toLong()) to 20 * MINUTE_MS }
        val report = monthlyReport(today, totals, 20)
        assertEquals(30, report.days.size)
        assertEquals(30, report.active)
        assertEquals(30, report.reached)
        assertEquals(30, report.best)
        assertEquals(600L, report.minutes)
        assertEquals(0L, report.difference)
        assertEquals(31, report.csv().trim().lines().size)
    }

    @Test
    fun inactiveDaysBreakStreakAndFutureDataIsIgnored() {
        val report = monthlyReport(today, mapOf(today to MINUTE_MS, today.minusDays(2) to MINUTE_MS,
            today.plusDays(1) to 10 * MINUTE_MS, today.minusDays(8) to 5 * MINUTE_MS), 10)
        assertEquals(1, report.best)
        assertEquals(-3L, report.difference)
        assertEquals(0, report.reached)
    }

    @Test
    fun repeatingOldBackupKeepsInsightsIdempotent() {
        val old = ReadingBackup(days = listOf(ReadingDay(today.toString(), 12 * MINUTE_MS)))
        val local = ReadingBackup(days = listOf(ReadingDay(today.toString(), 30 * MINUTE_MS)))
        val restored = old.mergeInto(local, today)
        assertEquals(restored, old.mergeInto(restored, today))
        assertEquals(30 * MINUTE_MS, restored.days.single().millis)
    }
}
