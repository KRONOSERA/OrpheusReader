package eu.kanade.tachiyomi.ui.home

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover

class ReadingShelfTest {
    private fun entry(id: Long, vararg tags: String): LibraryManga {
        val manga = Manga.create().copy(id = id, dateAdded = id, genre = tags.toList())
        return LibraryManga(manga, emptyList(), 3, 0, 0, 0, id, 0)
    }

    @Test
    fun emptyShelfHasNoSampleTitles() {
        assertEquals(ReadingShelf(), buildShelf(emptyList(), null, null))
    }

    @Test
    fun updatesAreUnreadAndNewerThanTheLibraryEntry() {
        val rows = listOf(
            entry(1).copy(chapterFetchedAt = 12),
            entry(2).copy(chapterFetchedAt = 11),
            entry(3).copy(chapterFetchedAt = 13, readCount = 3),
            entry(4),
        )
        val shelf = buildShelf(rows, null, null)
        assertEquals(listOf(1L, 2L), shelf.updated.map { it.id })
        assertEquals(listOf(4L, 3L, 2L, 1L), shelf.added.map { it.id })
    }

    @Test
    fun noHistoryMeansNoPersonalizedRows() {
        val shelf = buildShelf(listOf(entry(1, "Space"), entry(2, "Space")), null, null)
        assertTrue(shelf.suggestions.isEmpty())
        assertNull(shelf.last)
        assertNull(shelf.resumeId)
    }

    @Test
    fun recommendationsPrioritizeSharedGenresAndExcludeStartedTitles() {
        val current = entry(1, "Space", "Mystery")
        val last = HistoryWithRelations(1, 4, 1, "Example", 1.0, null, 0, current.manga.asMangaCover())
        val rows = listOf(
            current,
            entry(2, "Mystery"),
            entry(3, "Space", "Mystery"),
            entry(4, "Comedy"),
            entry(5, "Space").copy(lastRead = 100),
            entry(6, "Space").copy(readCount = 2),
        )
        val result = buildShelf(rows, last, 5L)
        assertEquals(5L, result.resumeId)
        assertEquals(listOf(3L, 2L), result.suggestions.map { it.id })
    }
}
