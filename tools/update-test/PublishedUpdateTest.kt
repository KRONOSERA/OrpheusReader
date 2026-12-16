package eu.kanade.tachiyomi.data.updater

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.data.release.GithubRelease
import tachiyomi.data.release.ReleaseCatalog
import tachiyomi.domain.release.interactor.GetApplicationRelease.Arguments
import java.io.File

/** Optional integration check. Reads a downloaded GitHub API response and APK, without publishing a release. */
class PublishedUpdateTest {
    @TempDir lateinit var folder: File

    private val parser = Json { ignoreUnknownKeys = true }

    private fun runTool(tool: String, vararg args: String): String {
        val executable = File(System.getenv("ANDROID_HOME"), "build-tools/36.0.0/$tool")
        val process = ProcessBuilder(executable.path, *args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { output }
        return output
    }

    @Test
    fun transferInspectAndRecheckPublishedPackage() {
        val response = File(requireNotNull(System.getProperty("orpheus.metadata"))).readText()
        val apk = File(requireNotNull(System.getProperty("orpheus.apk")))
        val release = parser.decodeFromString<GithubRelease>(response)
        val currentVersion = release.version.removePrefix("v")
        val previous = when (currentVersion) {
            "2.0.8" -> "2.0.7"
            "2.1.0" -> "2.0.8"
            "2.2.0-beta.1", "2.2.0" -> "2.1.0"
            else -> error("Unsupported update fixture")
        }
        val current = PackageIdentity(
            "com.kronosera.orpheusmanga", previous, when (previous) { "2.1.0" -> 20100; "2.0.8" -> 20008; else -> 20007 },
            26, UpdatePackage.CERTIFICATE,
        )
        runBlocking {
            val feed = if (release.prerelease) {
                listOf(release, release.copy(version = "v2.1.0", prerelease = false, assets = emptyList()))
            } else listOf(release)
            val stableVersion = if (release.prerelease) previous else currentVersion
            assertNull(ReleaseCatalog.select(feed, Arguments(stableVersion, false)) { error("Unexpected request") })
            if (currentVersion == "2.2.0") {
                val catalog = System.getProperty("orpheus.catalog")?.takeIf { it.isNotBlank() }?.let {
                    parser.decodeFromString<List<GithubRelease>>(File(it).readText())
                } ?: feed
                for (includeBeta in listOf(false, true)) {
                    val channelFeed = if (includeBeta) feed + catalog else feed
                    for (installed in listOf("2.1.0", "2.2.0-beta.1")) {
                        val next = ReleaseCatalog.select(channelFeed, Arguments(installed, includeBeta)) {
                            error("Missing SHA-256 in metadata")
                        }
                        assertEquals("v2.2.0", next?.version)
                        assertEquals(release.assets.single { it.name.endsWith(".apk") }.size, next?.size)
                    }
                    assertNull(ReleaseCatalog.select(channelFeed, Arguments(currentVersion, includeBeta)) {
                        error("Unexpected request for current version")
                    })
                }
            }
            val candidate = requireNotNull(ReleaseCatalog.select(feed, Arguments(previous, release.prerelease)) { error("Missing digest") })
            val store = UpdateFiles(folder)
            val percentages = mutableListOf<Int>()
            val result = apk.inputStream().use { stream ->
                store.save(candidate, stream, { percentages += it }) { temp ->
                    val cert = runTool("apksigner", "verify", "--verbose", "--print-certs", temp.path)
                    check(cert.contains("Number of signers: 1"))
                    val signer = Regex("Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})")
                        .find(cert)!!.groupValues[1]
                    val info = runTool("aapt2", "dump", "badging", temp.path)
                    val (name, code, version) = Regex("""package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'""")
                        .find(info)!!.destructured
                    val minSdk = Regex("minSdkVersion:'([0-9]+)'").find(info)!!.groupValues[1].toInt()
                    val actual = PackageIdentity(name, version, code.toLong(), minSdk, signer)
                    val arm64 = info.contains("native-code: 'arm64-v8a'")
                    UpdatePackage.check(current, actual, candidate, 37, arm64)
                    if (currentVersion == "2.2.0") {
                        assertEquals(20200L, actual.code)
                        val beta = current.copy(version = "2.2.0-beta.1", code = 20151L)
                        UpdatePackage.check(beta, actual, candidate, 37, arm64)
                    }
                }
            }
            store.verify(result, candidate)
            assertEquals(100, percentages.last())
            assertTrue(result.exists())
        }
    }
}
