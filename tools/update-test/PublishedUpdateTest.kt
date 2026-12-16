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
            else -> error("Expected v2.0.8 or v2.1.0 fixture")
        }
        val current = PackageIdentity(
            "com.kronosera.orpheusmanga", previous, if (previous == "2.0.8") 20008 else 20007,
            26, UpdatePackage.CERTIFICATE,
        )
        runBlocking {
            val feed = listOf(release)
            assertNull(ReleaseCatalog.select(feed, Arguments("2.1.0", false)) { error("Unexpected request") })
            val candidate = requireNotNull(ReleaseCatalog.select(feed, Arguments(previous, false)) { error("Missing digest") })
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
                    UpdatePackage.check(current, actual, candidate, 37, info.contains("native-code: 'arm64-v8a'"))
                }
            }
            store.verify(result, candidate)
            assertEquals(100, percentages.last())
            assertTrue(result.exists())
        }
    }
}
