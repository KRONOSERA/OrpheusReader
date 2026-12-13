package eu.kanade.tachiyomi.ui.browse

import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.online.HttpSource
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.repository.SourceRepository
import tachiyomi.domain.source.service.SourceManager

class SiteApplicationTest {
    private val prefs = mockk<SourcePreferences>()
    private val repository = mockk<SourceRepository>()
    private val manager = mockk<SourceManager>()
    private val directory = SiteDirectory(prefs, manager, repository, mockk(), mockk())
    private val sources = MutableStateFlow(
        listOf(Source(1, "ar", "كتب", true, false), Source(2, "ar", "قصص", false, false)),
    )
    private val request = SiteTransfer.read("books.example.org".byteInputStream())

    private inline fun <reified T : Any> preference(initial: T): Preference<T> {
        val values = MutableStateFlow(initial)
        val pref = mockk<Preference<T>>()
        every { pref.get() } answers { values.value }
        every { pref.changes() } returns values
        every { pref.set(any()) } answers { values.value = firstArg() }
        return pref
    }

    init {
        every { prefs.enabledLanguages } returns preference(setOf("en"))
        every { prefs.disabledSources } returns preference(emptySet())
        every { prefs.pinnedSources } returns preference(setOf("1"))
        every { prefs.siteOrder } returns preference(listOf(2L, 1L))
        every { repository.getOnlineSources() } returns sources
        every { manager.isInitialized } returns MutableStateFlow(true)
        val books = mockk<HttpSource>()
        val stories = mockk<HttpSource>()
        every { books.baseUrl } returns "https://www.books.example.org"
        every { stories.baseUrl } returns "https://stories.example.org"
        every { manager.get(1) } returns books
        every { manager.get(2) } returns stories
    }

    @Test
    fun applyingReviewUpdatesOrderAndVisibilityInTheDirectory() = runBlocking {
        val matches = SiteTransfer.match(request, directory.observe().first().rows)
        directory.applyReviewed(request, matches, setOf(1L))
        val rows = directory.observe().first().rows
        assertEquals(listOf(1L, 2L), rows.map { it.id })
        assertEquals(listOf(true, false), rows.map { it.enabled })
        assertEquals(listOf(true, false), rows.map { it.pinned })
        assertEquals(setOf("ar", "en"), prefs.enabledLanguages.get())
    }

    @Test
    fun removedSourceInvalidatesReviewBeforeAnyWrite() {
        val matches = runBlocking { SiteTransfer.match(request, directory.observe().first().rows) }
        assertEquals(1, matches.single().candidates.size)
        sources.value = sources.value.drop(1)
        assertThrows(StaleDirectory::class.java) {
            runBlocking { directory.applyReviewed(request, matches, setOf(1L)) }
        }
        val languages = prefs.enabledLanguages
        val disabled = prefs.disabledSources
        val pins = prefs.pinnedSources
        val order = prefs.siteOrder
        verify(exactly = 0) {
            languages.set(any())
            disabled.set(any())
            pins.set(any())
            order.set(any())
        }
    }
}
