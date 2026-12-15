package eu.kanade.tachiyomi.data.download

import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.Page
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipFile

class PageRecoveryTest {
    @TempDir lateinit var root: File
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )
    private lateinit var dir: UniFile
    private lateinit var writer: PageWriter
    private lateinit var item: Download
    private val requested = mutableListOf<Int>()
    private val counts = mutableListOf<Int>()
    private var lists = 0
    private val readerList = List(15) { Page(it, "", "reader-$it") }
    private val missing = 6

    @BeforeEach
    fun prepare() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        dir = UniFile.fromFile(root)!!
        writer = PageWriter(dir) { if (valid(it)) "png" else null }
        item = Download(mockk(), Manga.create(), Chapter.create().copy(id = 342))
        item.knownPageCount = 15
        item.savedNames = (1..15).filterNot { it == missing }.associateWith {
            val name = ChapterFiles.prefix(it, 15) + ".png"
            File(root, name).writeBytes(png)
            listOf(name)
        }
    }

    @AfterEach
    fun clear() = unmockkStatic(TextUtils::class)

    private fun valid(file: UniFile) = file.openInputStream().use { it.readBytes().contentEquals(png) }

    private fun response(
        input: InputStream = png.inputStream(),
        size: Long = png.size.toLong(),
        code: Int = 200,
    ): Response = Response.Builder()
        .request(Request.Builder().url("https://example.invalid/sensitive?token=private").build())
        .protocol(Protocol.HTTP_1_1).code(code).message("synthetic")
        .body(input.source().buffer().asResponseBody(contentLength = size))
        .build()

    private fun transfer(
        cache: ByteArray? = null,
        request: () -> Response,
    ): List<UniFile> = runBlocking {
        ChapterTransfer(
            download = item,
            parallelism = 5,
            pageList = {
                lists++
                List(15) { Page(it, "", "signed-$lists-$it") }
            },
            cachedPage = { page, count ->
                assertEquals(missing, page.number)
                assertEquals("reader-5", readerImageUrl(readerList, count, page.index))
                cache?.let {
                    writer.cached("006", it.inputStream(), it.size.toLong())?.let { file -> listOf(file) }
                }
            },
            fetch = { page, count ->
                requested.add(page.number)
                val stem = ChapterFiles.prefix(page.number, count)
                listOf(writer.response(stem, request()) {})
            },
            checkpoint = {},
            progress = { counts.add(item.downloadedImages) },
            retryDelay = {},
        ).run(ChapterFiles.recover(dir, item.savedNames, ::valid))
    }

    @Test
    fun fourteenOfFifteenReusesReaderCopyEvenWhenLinksChange() {
        val files = transfer(png) { error("Unexpected network call") }
        assertEquals(0, lists)
        assertTrue(requested.isEmpty())
        assertEquals(listOf(14, 15), counts)
        runBlocking { ChapterFiles.archive(dir, "342.cbz", 342, files) }
        ZipFile(File(root, "342.cbz")).use { archive ->
            assertEquals(15, archive.size())
            assertArrayEquals(png, archive.getInputStream(archive.getEntry("006.png")).use { it.readBytes() })
        }
    }

    @Test
    fun mismatchedCountOrIndexCannotSupplyReaderImage() {
        assertNull(readerImageUrl(readerList, 16, 5))
        assertNull(readerImageUrl(readerList.reversed(), 15, 5))
        assertNull(readerImageUrl(readerList, 15, 15))
    }

    @Test
    fun unusableReaderEntryFallsBackToOneImage() {
        transfer("bad copy".toByteArray()) { response() }
        assertEquals(listOf(missing), requested)
        assertEquals(15, item.downloadedImages)
    }

    @Test
    fun shortResponseRetriesOnlyTheMissingPage() {
        transfer {
            if (lists == 1) response(png.copyOf(34).inputStream()) else response()
        }
        assertEquals(listOf(missing, missing), requested)
        assertEquals(15, counts.last())
        assertTrue(counts.all { it >= 14 })
        assertFalse(File(root, "006.tmp").exists())
    }

    @Test
    fun resetWhileReadingBodyCanRecover() {
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("read interrupted")
        }
        transfer { if (lists == 1) response(broken) else response() }
        assertEquals(listOf(missing, missing), requested)
        assertEquals(15, item.downloadedImages)
    }

    @Test
    fun persistentTruncationRetainsFourteenAndIdentifiesRealPage() {
        val error = assertThrows(DownloadProblem::class.java) {
            transfer { response(png.copyOf(32).inputStream()) }
        }
        assertEquals(FailureCode.INCOMPLETE, FailureCode.classify(error))
        assertEquals(6, item.failedPage)
        assertNull(item.httpStatus)
        assertEquals(14, item.downloadedImages)
        assertEquals(14, root.listFiles()!!.size)
        assertEquals(listOf(6, 6), requested)
    }

    @Test
    fun nonImageResponseCannotBecomeACompleteChapter() {
        val html = "<html>Error</html>".toByteArray()
        val error = assertThrows(DownloadProblem::class.java) {
            transfer { response(html.inputStream(), html.size.toLong()) }
        }
        assertEquals(FailureCode.INVALID_IMAGE, FailureCode.classify(error))
        assertEquals(14, item.downloadedImages)
        assertEquals(14, root.listFiles()!!.size)
    }

    @Test
    fun storageErrorNeverTriggersNetworkRetry() {
        val storage = mockk<UniFile>()
        every { storage.findFile(any()) } returns null
        every { storage.createFile(any()) } throws IOException("ENOSPC")
        writer = PageWriter(storage)
        val error = assertThrows(DownloadProblem::class.java) { transfer { response() } }
        assertEquals(FailureCode.NO_SPACE, FailureCode.classify(error))
        assertEquals(listOf(6), requested)
        assertEquals(14, item.downloadedImages)
    }

    @Test
    fun httpRateLimitStopsAndReportOmitsUrl() {
        val error = assertThrows(HttpException::class.java) { transfer { response(code = 429) } }
        assertEquals(FailureCode.HTTP, FailureCode.classify(error))
        assertEquals(429, item.httpStatus)
        assertEquals(listOf(6), requested)
        val report = diagnosticText(listOf(Issue(1, FailureCode.HTTP, 14, 15, item.failedPage, item.httpStatus)))
        assertTrue("1,HTTP,14,15,6,429" in report)
        assertFalse("private" in report || "sensitive" in report)
    }
}
