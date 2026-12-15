package eu.kanade.tachiyomi.data.download

import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.zip.ZipFile

class ChapterResumeTest {
    @TempDir lateinit var root: File
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )

    @BeforeEach
    fun androidFiles() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
    }

    @AfterEach
    fun reset() = unmockkStatic(TextUtils::class)

    private fun scan(dir: File) = ChapterFiles.scan(UniFile.fromFile(dir)!!) { file ->
        file.openInputStream().use { it.readBytes().contentEquals(png) }
    }

    @Test
    fun resumeOnlyTheMissingPageAfterRestart() {
        val record = DownloadObject(21, 17, 8, "CONNECTION", 25)
        val count = Json.decodeFromString<DownloadObject>(Json.encodeToString(record)).pageCount!!
        for (i in 1..25) {
            if (i == 19) continue
            File(root, "${ChapterFiles.prefix(i, count)}.png").writeBytes(png)
        }
        File(root, "019.tmp").writeBytes(png)
        File(root, "019.jpg").writeText("connection lost")
        File(root, "ComicInfo.xml").writeText("<ComicInfo/>")
        val files = scan(root)
        val item = Download(mockk(), Manga.create(), Chapter.create()).also { it.knownPageCount = count }
        assertFalse(ChapterFiles.restore(item, files.keys))
        assertEquals(96, item.progress)
        val pages = ChapterFiles.pages(count, files.keys, List(25) { Page(0, "page-$it") })
        assertEquals(24, files.size)
        assertEquals(listOf(19), pages.filter { it.status != Page.State.Ready }.map { it.number })
        assertEquals("page-18", pages[18].url)
        ChapterFiles.cleanDirectory(UniFile.fromFile(root)!!, files.values.flatten())
        assertEquals(24, scan(root).size)
        assertFalse(File(root, "019.tmp").exists())
        assertFalse(File(root, "019.jpg").exists())
    }

    @Test
    fun splitPagesAreCountedOnceAndStrayFilesAreExcluded() {
        for (name in listOf("001__002.jpg", "001__001.jpg", "002.png", "002__001.jpg", "003__002.jpg", "extra.jpg")) {
            File(root, name).writeBytes(png)
        }
        val files = scan(root)
        assertEquals(setOf(1, 2), files.keys)
        assertEquals(listOf("001__001.jpg", "001__002.jpg"), files.getValue(1).map { it.name })
        assertEquals("002.png", files.getValue(2).single().name)
        assertEquals("0001", ChapterFiles.prefix(1, 1000))
    }

    @Test
    fun liveProgressFollowsRetryAndIgnoresUncommittedBytes() = runBlocking {
        val item = Download(mockk(), Manga.create(), Chapter.create())
        item.pages = ChapterFiles.pages(25, emptySet()).onEach { it.progress = 100 }
        val events = Channel<Int>(Channel.UNLIMITED)
        val observer = launch { item.progressFlow.collect { events.send(it) } }
        withTimeout(5000) {
            assertEquals(0, events.receive())
            item.pages = ChapterFiles.pages(25, (1..24).toSet())
            assertEquals(96, events.receive())
            item.pages = ChapterFiles.pages(25, (1..24).toSet(), List(25) { Page(it) })
            item.pages!!.last().status = Page.State.Ready
            assertEquals(100, events.receive())
            assertEquals(25, item.downloadedImages)
        }
        observer.cancel()
    }

    @Test
    fun failedArchiveWritePreservesOriginalsForLocalRetry() {
        val dir = File(root, "chapter_tmp").apply { mkdir() }
        File(dir, "001.png").writeBytes(png)
        File(dir, "002.png").writeBytes(png)
        File(dir, "003.tmp").writeBytes(png)
        val files = scan(dir).toSortedMap().values.flatten()
        val parent = UniFile.fromFile(root)!!
        val bad = mockk<UniFile>()
        every { bad.name } returns "003.png"
        every { bad.openInputStream() } throws IOException("storage unavailable")
        assertThrows(IOException::class.java) {
            runBlocking { ChapterFiles.archive(parent, "chapter.cbz", 19, files + bad) }
        }
        assertFalse(File(root, "chapter.cbz").exists())
        assertFalse(File(root, "orpheus-19.cbz_tmp").exists())
        assertEquals(2, scan(dir).size)
        val item = Download(mockk(), Manga.create(), Chapter.create()).also { it.knownPageCount = 2 }
        assertTrue(ChapterFiles.restore(item, scan(dir).keys))
        runBlocking {
            ChapterFiles.archive(parent, "chapter.cbz", 19, files)
            assertTrue(ChapterFiles.alreadyPublished(parent, "chapter", 2))
            assertFalse(ChapterFiles.alreadyPublished(parent, "chapter", 3))
        }
        ZipFile(File(root, "chapter.cbz")).use { zip ->
            assertEquals(listOf("001.png", "002.png"), zip.entries().asSequence().map { it.name }.toList())
            zip.entries().asSequence().forEach { entry ->
                assertArrayEquals(png, zip.getInputStream(entry).use { it.readBytes() })
            }
        }
    }

    @Test
    fun pauseDuringPackingCanResumeFromDisk() = runBlocking {
        val dir = File(root, "chapter_tmp").apply { mkdir() }
        File(dir, "001.png").writeBytes(png)
        val parent = UniFile.fromFile(root)!!
        val attempt = launch {
            val page = mockk<UniFile>()
            every { page.name } returns "001.png"
            every { page.openInputStream() } answers {
                this@launch.cancel()
                png.inputStream()
            }
            ChapterFiles.archive(parent, "chapter.cbz", 13, listOf(page))
        }
        attempt.join()
        assertTrue(attempt.isCancelled)
        assertFalse(File(root, "chapter.cbz").exists())
        assertFalse(File(root, "orpheus-13.cbz_tmp").exists())
        val retained = scan(dir).getValue(1)
        ChapterFiles.archive(parent, "chapter.cbz", 13, retained)
        assertTrue(ChapterFiles.alreadyPublished(parent, "chapter", 1))
    }

    @Test
    fun failedRenameIsNotSuccess() {
        val file = mockk<UniFile>()
        every { file.renameTo("chapter.cbz") } returns false
        assertThrows(IOException::class.java) { ChapterFiles.publish(file, "chapter.cbz") }
    }

    @Test
    fun existingArchiveIsNeverOverwritten() {
        val prior = File(root, "chapter.cbz").apply { writeText("previous") }
        val dir = UniFile.fromFile(root)!!
        assertThrows(IOException::class.java) {
            runBlocking { ChapterFiles.archive(dir, "chapter.cbz", 1, listOf(dir)) }
        }
        assertTrue(prior.exists())
        assertEquals("previous", prior.readText())
    }
}
