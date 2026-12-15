package eu.kanade.tachiyomi.data.download

import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.NetworkState
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipFile

class VerifiedStorageTest {
    @TempDir lateinit var root: File
    private lateinit var dir: UniFile
    private val bytes = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )
    private val refused = VerifiedStorage { _, _ -> throw IOException("Provider refused rename") }

    private fun hash(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)
    private fun file(name: String) = File(root, name)
    private fun uni(path: File) = UniFile.fromFile(path)!!
    private fun page(backend: VerifiedStorage, parent: UniFile = dir) = runBlocking {
        PageWriter(parent, backend) { "png" }.cached("015", bytes.inputStream(), bytes.size.toLong())!!
    }

    @BeforeEach
    fun setup() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        dir = uni(root)
    }

    @AfterEach
    fun reset() = unmockkStatic(TextUtils::class)

    @Test
    fun pageFifteenSurvivesProviderWithoutRename() {
        val saved = page(refused)
        assertEquals("015.png", saved.name)
        assertEquals(listOf("015.png"), root.list()!!.toList())
        assertArrayEquals(bytes, saved.openInputStream().use { it.readBytes() })
    }

    @Test
    fun providerThatMovedButReportedFailureDoesNotCreateDuplicate() {
        val stored = page(VerifiedStorage { stage, name ->
            assertTrue(stage.renameTo(name))
            throw IOException("stale provider status")
        })
        assertEquals(listOf("015.png"), root.list()!!.toList())
        assertArrayEquals(bytes, stored.openInputStream().use { it.readBytes() })
    }

    @Test
    fun existingIdenticalPageIsIdempotent() {
        file("015.png").writeBytes(bytes)
        page(VerifiedStorage { _, _ -> error("Never overwrite an existing document") })
        assertEquals(1, root.list()!!.size)
        assertArrayEquals(bytes, file("015.png").readBytes())
    }

    @Test
    fun distinctPageWithSameSizeIsNeverOverwritten() {
        val other = bytes.reversedArray()
        file("015.png").writeBytes(other)
        val problem = assertThrows(DownloadProblem::class.java) { page(refused) }
        assertEquals(FailureCode.FILE_CONFLICT, problem.reason)
        assertArrayEquals(other, file("015.png").readBytes())
        assertArrayEquals(bytes, file("015.tmp").readBytes())
    }

    private fun brokenOutput(failure: () -> Unit): UniFile {
        val parent = mockk<UniFile>()
        every { parent.listFiles() } answers { dir.listFiles() }
        every { parent.findFile(any()) } answers { dir.findFile(firstArg()) }
        every { parent.createFile(any()) } answers { dir.createFile(firstArg()) }
        every { parent.createFile("015.png") } answers {
            val destination = file("015.png")
            val entry = mockk<UniFile>()
            every { entry.name } returns "015.png"
            every { entry.openOutputStream() } answers {
                object : OutputStream() {
                    override fun write(value: Int) = error("Unexpected single byte")
                    override fun write(data: ByteArray, off: Int, len: Int) {
                        destination.writeBytes(data.copyOfRange(off, off + len / 2))
                        failure()
                    }
                }
            }
            every { entry.openInputStream() } answers { destination.inputStream() }
            every { entry.delete() } returns false
            entry
        }
        return parent
    }

    @Test
    fun truncatedDestinationAndRestartRepairLocally() {
        val problem = assertThrows(DownloadProblem::class.java) { page(refused, brokenOutput {}) }
        assertEquals(FailureCode.COPY_FAILED, problem.reason)
        assertArrayEquals(bytes, file("015.tmp").readBytes())
        assertEquals(bytes.size / 2, file("015.png").length().toInt())
        val events = mutableListOf<Int?>()
        runBlocking { VerifiedStorage().repairPages(dir) { events.add(it) } }
        assertEquals(listOf(15, null), events)
        assertEquals(listOf("015.png"), root.list()!!.toList())
        assertArrayEquals(bytes, file("015.png").readBytes())
    }

    @Test
    fun pauseDuringFallbackRemainsResumable() {
        assertThrows(CancellationException::class.java) {
            page(refused, brokenOutput { throw CancellationException("pause") })
        }
        runBlocking { VerifiedStorage().repairPages(dir) {} }
        assertEquals(listOf("015.png"), root.list()!!.toList())
        assertArrayEquals(bytes, file("015.png").readBytes())
    }

    @Test
    fun unverifiedTempIsNeverPromoted() {
        file("015.tmp").writeBytes(bytes.copyOf(32))
        runBlocking { refused.repairPages(dir) { error("No receipt") } }
        assertFalse(file("015.png").exists())
    }

    @Test
    fun mismatchedProofDoesNotPublishOrOverwriteAnything() {
        file("015.tmp").writeBytes(bytes)
        file(VerifiedStorage.pageReceipt("015.png")).writeBytes(hash(bytes.reversedArray()))
        val error = assertThrows(DownloadProblem::class.java) { runBlocking { refused.repairPages(dir) {} } }
        assertEquals(FailureCode.COPY_FAILED, error.reason)
        assertFalse(file("015.png").exists())
        assertArrayEquals(bytes, file("015.tmp").readBytes())
    }

    @Test
    fun providerWithoutRenameCanSaveAndReopenArchive() = runBlocking {
        val image = page(refused)
        ChapterFiles.archive(dir, "342.cbz", 342, listOf(image), refused)
        ZipFile(file("342.cbz")).use {
            assertArrayEquals(bytes, it.getInputStream(it.getEntry("015.png")).use { data -> data.readBytes() })
        }
        assertNotNull(dir.publishedChapter("342.cbz"))
        assertEquals(setOf("342.cbz", "015.png"), root.list()!!.toSet())
    }

    @Test
    fun interruptedArchiveCopyHiddenUntilLocallyRecovered() = runBlocking {
        file("001.png").writeBytes(bytes)
        val image = uni(file("001.png"))
        ChapterFiles.archive(dir, "342.cbz", 342, listOf(image))
        val original = file("342.cbz").readBytes()
        file("orpheus-342.cbz_tmp").writeBytes(original)
        // An incomplete ZIP can still contain all local entries and lack its index.
        file("342.cbz").writeBytes(original.copyOf(original.size - 22))
        file(VerifiedStorage.chapterReceipt("342.cbz")).writeBytes(hash(original))
        assertFalse(ChapterFiles.alreadyPublished(dir, "342", 1))
        assertNull(dir.publishedChapter("342.cbz"))
        ChapterFiles.archive(dir, "342.cbz", 342, listOf(image), refused)
        assertArrayEquals(original, file("342.cbz").readBytes())
        assertTrue(ChapterFiles.alreadyPublished(dir, "342", 1))
        assertNotNull(dir.publishedChapter("342.cbz"))
        assertFalse(file("orpheus-342.cbz_tmp").exists())
    }

    @Test
    fun providerWithoutFolderRenamePreservesPagesAndMetadata() = runBlocking {
        val stage = file("342_tmp").apply { mkdir() }
        val items = listOf(".nomedia", "ComicInfo.xml", "001.png", "002__001.jpg", "002__002.jpg")
        val files = items.map { name ->
            uni(File(stage, name).apply { writeBytes(if (name == ".nomedia") byteArrayOf() else bytes) })
        }
        refused.publishFolder(dir, uni(stage), "342", files)
        assertFalse(stage.exists())
        assertEquals(items.toSet(), file("342").list()!!.toSet())
        assertArrayEquals(bytes, file("342/002__002.jpg").readBytes())
        assertNotNull(dir.publishedChapter("342"))
    }

    @Test
    fun networkPolicyAllowsMobileOnlyWhenSelected() {
        val mobile = NetworkState(true, true, false)
        assertNull(mobile.downloadBlock(false))
        assertEquals(R.string.download_notifier_text_only_wifi, mobile.downloadBlock(true))
        assertNull(NetworkState(true, true, true).downloadBlock(true))
        assertEquals(R.string.download_notifier_no_network, NetworkState(false, false, false).downloadBlock(false))
    }

    @Test
    fun interruptedFolderCopyRepairsOnlyThePartialPage() = runBlocking {
        val source = file("342_tmp").apply { mkdir() }
        val output = file("342").apply { mkdir() }
        val names = listOf("001.png", "002.png")
        val pages = names.map { uni(File(source, it).apply { writeBytes(bytes) }) }
        File(output, names[0]).writeBytes(bytes)
        File(output, names[1]).writeBytes(bytes.copyOf(21))
        val receipt = file(VerifiedStorage.chapterReceipt("342"))
        receipt.writeBytes(hash(names.joinToString("\n").encodeToByteArray()))
        assertNull(dir.publishedChapter("342"))
        assertFalse(ChapterFiles.alreadyPublished(dir, "342", 2))
        refused.publishFolder(dir, uni(source), "342", pages)
        assertNotNull(dir.publishedChapter("342"))
        assertFalse(receipt.exists())
        assertFalse(source.exists())
        for (name in names) assertArrayEquals(bytes, File(output, name).readBytes())
    }

    @Test
    fun filenameAliasFromProviderIsKeptInCheckpoint() = runBlocking {
        val parent = mockk<UniFile>()
        every { parent.listFiles() } answers { dir.listFiles() }
        every { parent.findFile(any()) } answers { dir.findFile(firstArg()) }
        every { parent.createFile(any()) } answers { dir.createFile(firstArg()) }
        every { parent.createFile("015.jpg") } answers { dir.createFile("015.jpeg") }
        val result = PageWriter(parent, refused) { "jpg" }.cached("015", bytes.inputStream(), bytes.size.toLong())
        assertEquals("015.jpeg", result?.name)
        val saved = ChapterFiles.recover(dir, mapOf(15 to listOf("015.jpeg"))) { true }
        assertEquals("015.jpeg", saved[15]?.single()?.name)
        assertArrayEquals(bytes, file("015.jpeg").readBytes())
    }

    @Test
    fun cancellingRenameNeverStartsFallback() {
        assertThrows(CancellationException::class.java) {
            page(VerifiedStorage { _, _ -> throw CancellationException("pause") })
        }
        assertFalse(file("015.png").exists())
        assertFalse(file(VerifiedStorage.pageReceipt("015.png")).exists())
    }
}
