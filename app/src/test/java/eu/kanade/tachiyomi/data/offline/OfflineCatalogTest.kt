package eu.kanade.tachiyomi.data.offline

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.download.VerifiedStorage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OfflineCatalogTest {
    @Test
    fun temporaryFilesAndIncompleteFolderOrArchiveAreNeverPublished() {
        val published = setOf("1_tmp", "2", "3.cbz", "4", "5.cbz",
            VerifiedStorage.chapterReceipt("2"), VerifiedStorage.chapterReceipt("3.cbz"))
        val rows = mapOf(1L to listOf("1_tmp"), 2L to listOf("2"), 3L to listOf("3.cbz"),
            4L to listOf("4"), 5L to listOf("5.cbz"))
        assertEquals(mapOf(4L to "4", 5L to "5.cbz"), FileMatches.match(rows, published))
    }

    @Test
    fun sameLegacyNameCannotBindToTwoChapters() {
        val rows = mapOf(1L to listOf("a_444444", "a"), 2L to listOf("a_555555", "a"))
        assertTrue(FileMatches.match(rows, setOf("a")).isEmpty())
        assertEquals(mapOf(1L to "a_444444"), FileMatches.match(rows, setOf("a", "a_444444")))
    }

    @Test
    fun handlesMoreThanFiftyWithOneFilePerChapter() {
        val rows = (1L..321L).associateWith { listOf("ch$it", "ch$it.cbz", "ch$it") }
        val result = FileMatches.match(rows, rows.values.flatten().toSet())
        assertEquals(321, result.size)
        assertEquals("ch321", result[321])
    }

    @Test
    fun neverGuessBetweenTwoSourceLanguages() {
        val names = setOf("Example (AR)", "Example (EN)")
        assertNull(FileMatches.source("123", "Example", names))
        assertEquals("Example (AR)", FileMatches.source("Example (AR)", "Example", names))
        assertEquals("Example (AR)", FileMatches.source("123", "Example", setOf("Example (AR)")))
    }

    @Test
    fun importKeepsExistingTitlesAndSeparatesSameUrlAcrossSources() {
        val entry = BackupManga(2, "/title", "Bravo")
        val original = entry.copy(source = 1, title = "Alpha")
        val backup = Backup(listOf(original, entry, entry.copy(title = "Latest", lastModifiedAt = 7),
            entry.copy(url = ""), entry.copy(url = "/other", title = "")))
        val plan = prepareImport(backup, listOf(original.getMangaImpl()))
        assertEquals(4, plan.skipped)
        assertEquals("Latest", plan.entries.single().title)
        assertEquals(2L, plan.entries.single().source)
        assertTrue(prepareImport(backup, listOf(original.getMangaImpl(), entry.getMangaImpl())).entries.isEmpty())
    }

    @Test
    fun importPreservesReadingProgressBookmarksAndNewestHistory() {
        val chapter = BackupChapter("/a", "a", lastPageRead = 10, bookmark = true)
        val entry = BackupManga(1, "/title", "Story",
            chapters = listOf(chapter, chapter.copy(lastPageRead = 1, read = true, bookmark = false)),
            categories = listOf(1L, 1L),
            history = listOf(BackupHistory("/a", 123), BackupHistory("/a", 124), BackupHistory("/b", -1)))
        val plan = prepareImport(Backup(listOf(entry), listOf(BackupCategory("A"), BackupCategory("A"))), emptyList())
        val imported = plan.entries.single()
        assertTrue(imported.chapters.single().bookmark && imported.chapters.single().read)
        assertEquals(10L, imported.chapters.single().lastPageRead)
        assertEquals(124L, imported.history.single().lastRead)
        assertEquals(listOf(1L), imported.categories)
        assertEquals(1, plan.categories.size)
        assertEquals(2, entry.chapters.size)
    }
}
