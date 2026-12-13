package eu.kanade.tachiyomi.ui.browse

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.source.model.Source

class SiteTransferTest {
    private val english = SiteEntry(
        Source(1, "en", "Books", true, false), "books.example.org", enabled = true, pinned = true,
    )
    private val arabic = SiteEntry(
        Source(2, "ar", "كتب", true, false), "books.example.org", languageOff = true,
    )
    private val other = SiteEntry(
        Source(3, "ar", "قصص", false, false), "stories.example.org", languageOff = true,
    )
    private val rows = listOf(english, arabic, other)
    private val existing = SiteChanges(listOf(1, 99, 2, 3), setOf("99"), setOf("1", "99"), setOf("en"))

    private fun parse(text: String) = SiteTransfer.read(text.byteInputStream())

    private fun review(request: SiteRequest) = SiteReview(request, SiteTransfer.match(request, rows))

    private fun apply(review: SiteReview, current: SiteChanges = existing) =
        SiteTransfer.changes(rows, review.matches, review.selected, current)

    @Test
    fun normalizesTextAndNeverRetainsPathOrQuery() {
        val list = parse(
            "\uFEFF# comment\r\n https://WWW.Books.Example.org/title?secret=token#fragment \n" +
                "books.example.org\n\nhttp://stories.example.org:80/04\nnot a url\n",
        )
        assertEquals(listOf("books.example.org", "stories.example.org"), list.sites.map { it.host })
        assertEquals(1, list.duplicates)
        assertEquals(1, list.invalid)
        assertFalse(list.toString().contains("secret"))
    }

    @Test
    fun refusesCredentialsAndLookalikes() {
        val list = parse("https://user:pass@books.example.org\nfile:///books.example.org\nbooks.example.org.evil.test")
        assertEquals(2, list.invalid)
        val review = review(list)
        assertTrue(review.selected.isEmpty())
        assertEquals(1, review.missing)
        assertThrows(IllegalArgumentException::class.java) { apply(review) }
    }

    @Test
    fun ambiguousHostsRequireExplicitChoice() {
        val review = review(parse("books.example.org"))
        assertTrue(review.selected.isEmpty())
        assertEquals(listOf(1L, 2L), review.matches.single().candidates.map { it.id })
        assertEquals(setOf(2L), review.toggled(2).selected)
        assertEquals(review, review.toggled(2).toggled(2))
    }

    @Test
    fun onlySelectedSitesBecomeVisibleAndPinsSurviveTextImport() {
        val review = review(parse("books.example.org")).toggled(2)
        val result = apply(review)
        assertEquals(setOf("en", "ar"), result.languages)
        assertEquals(setOf("3", "99"), result.disabled)
        assertEquals(existing.pins, result.pins)
        assertEquals(listOf(2L, 99L, 1L, 3L), result.order)
        assertEquals(result, apply(review, result))
    }

    @Test
    fun exportsOnlyDomainAndPreferencesInDirectoryOrder() {
        val bytes = SiteTransfer.export(listOf(other, english, arabic, english.copy(host = null)))
        val json = bytes.decodeToString()
        assertFalse(json.contains("قصص"))
        assertFalse(json.contains("Books"))
        val request = SiteTransfer.read(bytes.inputStream())
        assertEquals(listOf(3L, 1L, 2L), request.sites.map { it.id })
        assertEquals(listOf(false, true, false), request.sites.map { it.enabled })
        assertEquals(listOf(false, true, false), request.sites.map { it.pinned })
        assertEquals(listOf("ar", "en", "ar"), request.sites.map { it.language })
    }

    @Test
    fun restoresPinsAndDisabledStateWithoutEnablingAHiddenLanguage() {
        val imported = listOf(other.copy(pinned = true), english.copy(enabled = false, pinned = false))
        val review = review(SiteTransfer.read(SiteTransfer.export(imported).inputStream()))
        val result = apply(review)
        assertEquals(setOf("en"), result.languages)
        assertEquals(setOf("1", "3", "99"), result.disabled)
        assertEquals(setOf("3", "99"), result.pins)
        assertEquals(listOf(3L, 99L, 1L, 2L), result.order)
    }

    @Test
    fun rejectsSelectionOutsideReviewedMatches() {
        val reviewed = review(parse("stories.example.org"))
        assertEquals(setOf(3L), reviewed.selected)
        assertThrows(IllegalArgumentException::class.java) { apply(reviewed.toggled(1)) }
    }

    @Test
    fun jsonRequiresMatchingIdLanguageAndHost() {
        val request = SiteTransfer.read(SiteTransfer.export(listOf(english)).inputStream())
        val row = request.sites.single()
        val wrong = listOf(row.copy(id = 9), row.copy(host = other.host!!), row.copy(language = "ar"))
        for (site in wrong) {
            val review = review(request.copy(sites = listOf(site)))
            assertEquals(1, review.missing)
            assertTrue(review.selected.isEmpty())
        }
    }

    @Test
    fun rejectsMalformedOrFutureLists() {
        val json = SiteTransfer.export(listOf(english)).decodeToString()
        val bad = listOf(
            "", "# empty", "{", "[]", json.replace("\"version\":1", "\"version\":2"),
            json.replace("books.example.org", "books.example.org/?secret=test"),
            json.replace("\"enabled\":true", "\"enabled\":true,\"install\":true"),
        )
        for (text in bad) assertThrows(IllegalArgumentException::class.java) { parse(text) }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            SiteTransfer.read(byteArrayOf(0xc3.toByte(), 40).inputStream())
        }
    }

    @Test
    fun rejectsOversizeInputAndDuplicateSourceIds() {
        assertThrows(SiteLimitExceeded::class.java) { parse("books.example.org\n".repeat(2001)) }
        assertThrows(SiteLimitExceeded::class.java) { parse("a".repeat(1024 * 1024 + 1)) }
        val record = SiteTransfer.export(listOf(english)).decodeToString()
        val one = record.substringAfter('[').substringBeforeLast(']')
        assertThrows(IllegalArgumentException::class.java) { parse(record.replace(one, "$one,$one")) }
    }
}
