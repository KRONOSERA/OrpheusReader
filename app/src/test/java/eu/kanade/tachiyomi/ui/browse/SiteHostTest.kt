package eu.kanade.tachiyomi.ui.browse

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SiteHostTest {
    @Test
    fun normalizesWebAddresses() {
        for (input in listOf("  www.Example.org  ", "https://example.org:443/", "HTTP://www.EXAMPLE.org:80/a")) {
            assertEquals("example.org", siteHost(input))
        }
    }

    @Test
    fun discardsPathsAndPrivateParameters() {
        assertEquals("example.org", siteHost("https://example.org/book/5?key=secret#reader"))
        assertEquals("example.org", siteHost("example.org/chapter/2"))
    }

    @Test
    fun ignoresEmbeddedUrlsInBareDomainPathsAndQueries() {
        assertEquals("books.example.org", siteHost("books.example.org/?redirect=https://other.example.org"))
        assertEquals("books.example.org", siteHost("books.example.org/link/https://other.example.org"))
        assertNull(siteHost("malformed+app://example.org"))
    }

    @Test
    fun keepsDistinctSourcesSeparate() {
        val expected = siteHost("https://example.org")
        for (input in listOf("example.org.evil.test", "books.example.org", "badexample.org", "example-org.test")) {
            assertNotEquals(expected, siteHost(input))
        }
    }

    @Test
    fun rejectsCredentialsAndMalformedUrls() {
        for (input in listOf("", "not a url", "https://user:pw@example.org", "example.org@evil.test", "a..b.org", "https://")) {
            assertNull(siteHost(input), input)
        }
    }

    @Test
    fun rejectsNonWebSchemesAndNonstandardPorts() {
        for (input in listOf("javascript:alert(1)", "file:///example.org", "ftp://example.org", "example.org:8080")) {
            assertNull(siteHost(input), input)
        }
    }

    @Test
    fun rejectsLocalAndOversizedAddresses() {
        for (input in listOf("localhost", "127.0.0.1", "https://[::1]", "a".repeat(64) + ".org", "a.org/" + "a".repeat(4096))) {
            assertNull(siteHost(input), input.take(50))
        }
    }
}
