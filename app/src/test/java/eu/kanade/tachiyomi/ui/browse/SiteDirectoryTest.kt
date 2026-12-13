package eu.kanade.tachiyomi.ui.browse

import eu.kanade.domain.source.interactor.mergeSiteOrder
import eu.kanade.domain.source.interactor.moveSite
import eu.kanade.domain.source.interactor.sourceRanks
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.source.model.Source

class SiteDirectoryTest {
    private val site = SiteEntry(Source(1, "ar", "قصص", true, false), "books.example.org")

    @Test
    fun acceptsNamesLanguagesAndFullAddresses() {
        assertTrue(site.matches("قصص"))
        assertTrue(site.matches("AR"))
        assertTrue(site.matches("books"))
        assertTrue(site.matches("https://books.example.org/manga?a=1"))
        assertFalse(site.matches("https://example.org"))
        assertFalse(site.matches("books.example.org.evil.example"))
    }

    @Test
    fun movesSitesWithLongIdentifiersInEitherDirection() {
        val order = listOf(1L, Long.MAX_VALUE, -23L, 7L)
        val changed = moveSite(order, Long.MAX_VALUE, 7L)
        assertEquals(listOf(1L, -23L, 7L, Long.MAX_VALUE), changed)
        assertEquals(order, moveSite(changed, Long.MAX_VALUE, -23L))
        assertEquals(order, moveSite(order, 100L, 1L))
    }

    @Test
    fun retainsMissingExtensionPositionsAndAppendsNewSources() {
        val saved = listOf(11L, 12L, 13L, 11L)
        assertEquals(listOf(13L, 12L, 11L, 21L), mergeSiteOrder(saved, listOf(13L, 11L, 21L)))
        assertEquals(listOf(11L, 12L, 13L), mergeSiteOrder(saved, emptyList()))
        assertEquals(mapOf(11L to 0, 12L to 1, 13L to 2), sourceRanks(saved))
    }

    @Test
    fun dragDoesNotDuplicateOrDropRows() {
        val ids = (1L..12L).toList()
        for (from in ids) {
            for (to in ids) {
                val result = moveSite(ids, from, to)
                assertEquals(ids, result.sorted())
                assertEquals(ids.indexOf(to), result.indexOf(from))
            }
        }
    }
}
