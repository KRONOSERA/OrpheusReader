package eu.kanade.tachiyomi.data.updater

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

class UpdatePackageTest {
    @TempDir lateinit var root: File
    private val files get() = UpdateFiles(root)
    private val original = ByteArray(141_137) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(original).toHexString()
    private val release = Release("v2.1.1", "", original.size.toLong(), hash)
    private val current = PackageIdentity("com.kronosera.orpheusmanga", "2.1.0", 20100, 26, UpdatePackage.CERTIFICATE)
    private val next = current.copy(version = "2.1.1", code = 20101)

    @Test
    fun originalSignerAndNewerBuildAreAccepted() {
        UpdatePackage.check(current, next, release, 26, true)
    }

    @Test
    fun rejectsWrongOrMissingSignerOnEitherPackage() {
        for (signer in listOf(null, "cd".repeat(32))) {
            assertEquals(UpdateProblem.SIGNER, assertThrows<UpdateFailure> {
                UpdatePackage.check(current, next.copy(signer = signer), release, 37, true)
            }.problem)
            assertThrows<UpdateFailure> {
                UpdatePackage.check(current.copy(signer = signer), next, release, 37, true)
            }
        }
    }

    @Test
    fun identityCodeVersionSdkAndAbiMustMatch() {
        listOf(
            next.copy(name = "com.other.reader"), next.copy(code = 20100), next.copy(code = 20009),
            next.copy(version = "2.1.2"), next.copy(version = null), next.copy(minSdk = 38),
        ).forEach { archive ->
            assertEquals(UpdateProblem.PACKAGE, assertThrows<UpdateFailure> {
                UpdatePackage.check(current, archive, release, 37, true)
            }.problem)
        }
        assertThrows<UpdateFailure> { UpdatePackage.check(current, next, release, 37, false) }
    }

    @Test
    fun progressCompletesAndSubsequentTamperingBlocksInstallation() {
        val values = mutableListOf<Int>()
        val target = runBlocking {
            files.save(release, original.inputStream(), { values += it }) {
                assertTrue(it.readBytes().contentEquals(original))
                assertFalse(files.file(release).exists())
            }
        }
        assertEquals(100, values.last())
        assertTrue(values.zipWithNext().all { (a, b) -> a < b })
        assertEquals(listOf(target), root.listFiles()!!.toList())
        target.setWritable(true)
        target.writeBytes(original.reversedArray())
        assertEquals(UpdateProblem.HASH, assertThrows<UpdateFailure> {
            runBlocking { files.verify(target, release) }
        }.problem)
    }

    @Test
    fun badDataNeverReachesPackageInspection() {
        for (bytes in listOf(original.copyOf(80), original + 0.toByte(), original.reversedArray())) {
            val error = assertThrows<UpdateFailure> {
                runBlocking { files.save(release, bytes.inputStream(), {}) { error("Inspected invalid input") } }
            }
            assertEquals(UpdateProblem.HASH, error.problem)
            assertTrue(root.listFiles()!!.isEmpty())
        }
    }

    @Test
    fun cancellationOrNetworkFailureLeavesNoPartialApk() {
        assertThrows<CancellationException> {
            runBlocking { files.save(release, original.inputStream(), { throw CancellationException() }) {} }
        }
        assertTrue(root.listFiles()!!.isEmpty())
        val interrupted = object : InputStream() {
            override fun read(): Int = throw IOException("reset")
        }
        assertEquals(UpdateProblem.NETWORK, assertThrows<UpdateFailure> {
            runBlocking { files.save(release, interrupted, {}) {} }
        }.problem)
        assertTrue(root.listFiles()!!.isEmpty())
    }

    @Test
    fun packageRejectionDoesNotReplaceAnExistingFile() {
        val old = files.file(release).apply { writeText("old") }
        assertThrows<UpdateFailure> {
            runBlocking {
                files.save(release, original.inputStream(), {}) { throw UpdateFailure(UpdateProblem.SIGNER) }
            }
        }
        assertEquals("old", old.readText())
        assertEquals(listOf(old), root.listFiles()!!.toList())
    }
}
