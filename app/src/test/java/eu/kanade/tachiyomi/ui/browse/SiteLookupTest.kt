package eu.kanade.tachiyomi.ui.browse

import eu.kanade.domain.extension.interactor.GetExtensionsByType
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SiteLookupTest {
    private val prefs = mockk<SourcePreferences>(relaxed = true)
    private val manager = mockk<ExtensionManager>()
    private val extensions = GetExtensionsByType(prefs, manager)

    init {
        val available = Extension.Available(
            name = "Reader",
            pkgName = "org.example.reader",
            versionName = "1",
            versionCode = 1,
            libVersion = 1.0,
            lang = "all",
            isNsfw = false,
            sources = listOf(
                Extension.Available.Source(1, "en", "Books", "https://books.example.org"),
                Extension.Available.Source(2, "ar", "كتب", "https://www.books.example.org"),
                Extension.Available.Source(3, "ar", "قصص", "https://other.example.org"),
            ),
            apkName = "test",
            iconUrl = "",
            repoUrl = "https://repo.example.org",
        )
        every { prefs.enabledLanguages.changes() } returns flowOf(setOf("en"))
        every { prefs.showNsfwSource.get() } returns false
        every { manager.installedExtensionsFlow } returns MutableStateFlow(emptyList())
        every { manager.untrustedExtensionsFlow } returns MutableStateFlow(emptyList())
        every { manager.availableExtensionsFlow } returns MutableStateFlow(
            listOf(available, available.copy(pkgName = "org.example.filtered", isNsfw = true)),
        )
    }

    @Test
    fun exactLookupIncludesOnlyMatchingLanguagesWithoutChangingFilters() {
        val host = siteHost("https://books.example.org/path")
        val results = runBlocking {
            extensions.subscribe { siteHost(it.baseUrl) == host }.first().available
        }
        assertEquals(listOf(1L, 2L), results.map { it.sources.single().id }.sorted())
        val languages = prefs.enabledLanguages
        verify(exactly = 0) { languages.set(any()) }
    }

    @Test
    fun normalRepositoryBrowsingKeepsLanguageFilters() {
        val results = runBlocking { extensions.subscribe().first().available }
        assertEquals(listOf(1L), results.map { it.sources.single().id })
    }
}
