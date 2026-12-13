package eu.kanade.domain.source.interactor

import eu.kanade.domain.source.service.SourcePreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.repository.SourceRepository

class SiteVisibilityTest {
    private inline fun <reified T> pref(value: T): Preference<T> {
        val preference = mockk<Preference<T>>()
        every { preference.changes() } returns flowOf(value)
        return preference
    }

    @Test
    fun appliesPinLanguageAndHiddenRulesBeforeCustomOrder() = runBlocking {
        val prefs = mockk<SourcePreferences>()
        val repo = mockk<SourceRepository>()
        val pinned = pref(setOf("2"))
        val languages = pref(setOf("ar"))
        val hidden = pref(setOf("3"))
        val last = pref(-1L)
        val order = pref(listOf(4L, 3L, 1L, 2L, 5L))
        every { prefs.pinnedSources } returns pinned
        every { prefs.enabledLanguages } returns languages
        every { prefs.disabledSources } returns hidden
        every { prefs.lastUsedSource } returns last
        every { prefs.siteOrder } returns order
        every { repo.getSources() } returns flowOf(
            (1L..5L).map { Source(it, if (it == 5L) "fr" else "ar", "Site $it", true, false) },
        )
        val visible = GetEnabledSources(repo, prefs).subscribe().first()
        assertEquals(listOf(2L, 4L, 1L), visible.map { it.id })
    }
}
