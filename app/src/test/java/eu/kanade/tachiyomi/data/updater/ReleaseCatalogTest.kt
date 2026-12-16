package eu.kanade.tachiyomi.data.updater

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tachiyomi.data.release.GitHubAsset
import tachiyomi.data.release.GithubRelease
import tachiyomi.data.release.ReleaseCatalog
import tachiyomi.data.release.UpdateHttp
import tachiyomi.domain.release.interactor.GetApplicationRelease.Arguments
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import java.util.concurrent.TimeUnit

class ReleaseCatalogTest {
    private val hash = "ecdd476f80340465c77cf5a9e50cc1c49c945579bf6d0de96c3153cfa1df3b04"
    private val stable = Arguments("2.0.7", false)
    private val beta = stable.copy(includeBeta = true)

    private fun entry(tag: String, preview: Boolean = false): GithubRelease {
        val name = Release.apkName(tag)
        return GithubRelease(
            tag, false, preview, "Notes $tag",
            listOf(GitHubAsset(name, "uploaded", 26673317, "sha256:$hash", Release.assetUrl(tag, name))),
        )
    }

    private fun choose(items: List<GithubRelease>, args: Arguments = stable, sums: String? = null) = runBlocking {
        ReleaseCatalog.select(items, args) { sums ?: error("Unexpected checksum request") }
    }

    @Test
    fun publishedApkIsNewerThan207AndOlderThan210() {
        val current = entry("v2.0.8")
        val found = choose(listOf(current))!!
        assertEquals("OrpheusManga-2.0.8-arm64-v8a.apk", found.fileName)
        assertEquals("https://github.com/KRONOSERA/OrpheusReader/releases/download/v2.0.8/${found.fileName}", found.downloadLink)
        assertEquals(hash, found.sha256)
        assertNull(choose(listOf(current), Arguments("2.1.0", false)))
        assertEquals(found, Json.decodeFromString<Release>(Json.encodeToString(found)))
    }

    @Test
    fun ignoresDraftsAndSortsTagsNumerically() {
        val entries = listOf(
            entry("v2.1.0-beta.10", true), entry("v3.1.0").copy(draft = true),
            entry("v2.0.8"), entry("v2.1.0-beta.2", true), entry("v2.0.19"),
            entry("v5.0.1-beta.2"), entry("v2.0.100", true), entry("v2.1"),
        )
        assertEquals("v2.0.19", choose(entries)?.version)
        assertEquals("v2.1.0-beta.10", choose(entries, beta)?.version)
        assertEquals("v2.1.0", choose(entries + entry("v2.1.0"), beta)?.version)
    }

    @Test
    fun failsClosedOnIncompatibleOrAmbiguousAssets() {
        val release = entry("v2.0.8")
        val apk = release.assets.single()
        val bad = listOf(
            listOf(apk.copy(name = "other-arm64-v8a.apk")), listOf(apk, apk), listOf(apk.copy(state = "open")),
            listOf(apk.copy(downloadLink = "https://github.com/other/repo/releases/download/v2.0.8/x.apk")),
            listOf(apk.copy(downloadLink = apk.downloadLink.replace("https:", "http:"))),
            listOf(apk.copy(digest = "sha1:$hash")), listOf(apk.copy(digest = null)),
            listOf(apk.copy(size = 0)), listOf(apk.copy(size = Release.MAX_BYTES + 1)), emptyList(),
        )
        for (assets in bad) {
            assertEquals(
                UpdateProblem.CATALOG,
                assertThrows<UpdateFailure> { choose(listOf(release.copy(assets = assets))) }.problem,
            )
        }
    }

    @Test
    fun checksumFileMustNameExactlyOneMatchingAsset() {
        val release = entry("v2.0.8")
        val apk = release.assets.single().copy(digest = null)
        val sums = GitHubAsset("SHA256SUMS.txt", "uploaded", 250, null, Release.assetUrl(release.version, "SHA256SUMS.txt"))
        val feed = listOf(release.copy(assets = listOf(sums, apk)))
        val valid = "$hash  ${apk.name}\r\n"
        assertEquals(hash, choose(feed, sums = "$hash  another.apk\n$valid")?.sha256)
        assertThrows<UpdateFailure> { choose(feed, sums = valid + valid) }
        assertThrows<UpdateFailure> { choose(feed, sums = "$hash  ${apk.name}.exe") }
        assertThrows<UpdateFailure> { choose(feed, sums = "$hash  ../${apk.name}") }
    }

    @Test
    fun automaticChecksAreOptionalAndRespectTheDailyInterval() {
        val now = TimeUnit.DAYS.toMillis(31)
        assertFalse(automaticCheckDue(false, 0, now))
        assertTrue(automaticCheckDue(true, 0, now))
        assertFalse(automaticCheckDue(true, now - 100, now))
        assertTrue(automaticCheckDue(true, now - TimeUnit.DAYS.toMillis(1), now))
        assertTrue(automaticCheckDue(true, now + 100, now))
    }

    private fun response(status: Int, location: String? = null): UpdateHttp = UpdateHttp(
        OkHttpClient.Builder().addInterceptor { chain ->
            val download = chain.request().url.host == "release-assets.githubusercontent.com"
            Response.Builder()
                .request(chain.request()).protocol(Protocol.HTTP_1_1)
                .message("test").body("ok".toResponseBody()).code(if (download) 200 else status)
                .apply { location?.let { header("Location", it) } }
                .build()
        }.build(),
    )

    @Test
    fun assetRedirectsAreLimitedToGithubHttps() {
        val url = entry("v2.0.8").assets.single().downloadLink
        val cdn = "https://release-assets.githubusercontent.com/123/file.apk?signature=abc"
        assertEquals("ok", runBlocking { response(302, cdn).text(url, 2) })
        for (unsafe in listOf(
            cdn.replace("https:", "http:"), cdn.replace(".com/", ".com.evil.example/"),
            cdn.replace(".com/", ".com:8080/"), cdn.replace("://", "://who@"), url,
        )) {
            assertThrows<UpdateFailure> { runBlocking { response(302, unsafe).text(url, 20) } }
        }
        assertThrows<UpdateFailure> { runBlocking { response(200).text("https://example.org", 20) } }
    }

    @Test
    fun rejectsRateLimitAndOversizedMetadata() {
        val url = "${Release.API}/latest"
        assertEquals(
            UpdateProblem.RATE_LIMIT,
            assertThrows<UpdateFailure> { runBlocking { response(429).text(url, 5) } }.problem,
        )
        assertThrows<UpdateFailure> { runBlocking { response(200).text(url, 1) } }
    }
}
