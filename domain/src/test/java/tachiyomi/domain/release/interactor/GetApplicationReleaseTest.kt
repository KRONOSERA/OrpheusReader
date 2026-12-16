package tachiyomi.domain.release.interactor

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.ReleaseVersion
import tachiyomi.domain.release.service.ReleaseService

class GetApplicationReleaseTest {
    private suspend fun check(tag: String, beta: Boolean = false, installed: String = "2.1.0"): Release? {
        val source = object : ReleaseService {
            override suspend fun latest(arguments: GetApplicationRelease.Arguments) =
                Release(tag, "", 100, "ab".repeat(32))
        }
        return GetApplicationRelease(source).await(GetApplicationRelease.Arguments(installed, beta))
    }

    @Test
    fun stableAcceptsNewerVersions() = runTest {
        assertEquals("v2.1.1", check("v2.1.1")?.version)
        assertEquals("v2.10.0", check("v2.10.0", installed = "2.9.10")?.version)
        assertEquals("v3.0.0", check("v3.0.0")?.version)
    }

    @Test
    fun neverOfferADowngradeOrReinstall() = runTest {
        for (old in listOf("v2.0.8", "v2.1.0", "v1.99.99", "v2.1.0-rc.4")) assertNull(check(old, true))
    }

    @Test
    fun channelChoiceIsIndependentOfInstalledVersion() = runTest {
        assertNull(check("v2.2.0-beta.1"))
        assertEquals("v2.2.0-beta.1", check("v2.2.0-beta.1", true)?.version)
        assertNull(check("v2.1.8", installed = "2.2.0-beta.1"))
        assertEquals("v2.2.0", check("v2.2.0", installed = "2.2.0-beta.1")?.version)
    }

    @Test
    fun previewsUseNumericPrecedence() {
        val versions = listOf("2.0.9", "2.1.0-beta.2", "2.1.0-beta.11", "2.1.0-rc.1", "2.1.0", "2.1.1-beta.1")
            .map { ReleaseVersion.parse(it)!! }
        assertTrue(versions.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun malformedVersionsNeverBecomeDownloads() = runTest {
        listOf("v3", "v3.0", "v03.0.0", "3.0.0", "r9999", "v3.1.2-rc.0", "v3.1.0+extra", "v999999999999.1.1")
            .forEach { assertNull(check(it, true)) }
    }
}
