package eu.kanade.tachiyomi.data.download

import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.zip.ZipFile

class ChapterTransferTest {
    @TempDir lateinit var root: File
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )
    private val requests = mutableListOf<Int>()
    private val counts = mutableListOf<Int>()
    private var listings = 0
    private var latest = ""

    @BeforeEach
    fun prepare() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
    }

    @AfterEach
    fun reset() = unmockkStatic(TextUtils::class)

    private fun item() = Download(mockk(), Manga.create(), Chapter.create().copy(id = 342))

    private fun restored(): Download {
        val obj = Json.decodeFromString<DownloadObject>(latest)
        return item().apply {
            knownPageCount = obj.pageCount
            savedNames = obj.savedNames
        }
    }

    private fun write(number: Int, suffix: String = ""): UniFile {
        val file = File(root, ChapterFiles.prefix(number, 15) + suffix + ".png")
        file.writeBytes(png)
        return UniFile.fromFile(file)!!
    }

    private fun transfer(
        item: Download,
        parallelism: Int = 5,
        action: suspend (Page) -> List<UniFile> = { listOf(write(it.number)) },
    ) = ChapterTransfer(
        download = item,
        parallelism = parallelism,
        pageList = {
            listings++
            List(15) { Page(it, "request-$listings-$it") }
        },
        fetch = { page, _ ->
            requests.add(page.number)
            action(page)
        },
        checkpoint = {
            latest = Json.encodeToString(DownloadObject(1, 342, 1, null, item.knownPageCount, item.savedNames))
        },
        progress = { counts.add(item.downloadedImages) },
        retryDelay = {},
    )

    private fun staleDirectory(): UniFile {
        val dir = mockk<UniFile>()
        every { dir.listFiles() } returns emptyArray()
        every { dir.findFile(any()) } answers {
            val file = File(root, firstArg<String>())
            if (file.exists()) UniFile.fromFile(file) else null
        }
        return dir
    }

    private fun recover(dir: UniFile, download: Download) =
        ChapterFiles.recover(dir, download.savedNames) { file ->
            file.openInputStream().use { it.readBytes().contentEquals(png) }
        }

    @Test
    fun staleDirectoryCannotRestartFifteenPageChapter() = runBlocking {
        val dir = staleDirectory()
        val download = item()
        val ordered = transfer(download) { page ->
            delay((16 - page.number).toLong())
            if (page.number == 7) listOf(write(7, "__001"), write(7, "__002"))
            else listOf(write(page.number))
        }.run(recover(dir, download))
        assertEquals(1, listings)
        assertEquals((1..15).toList(), requests.sorted())
        assertEquals((0..15).toList(), counts)
        assertEquals(16, ordered.size)
        verify(exactly = 1) { dir.listFiles() }
        val parent = UniFile.fromFile(root)!!
        ChapterFiles.archive(parent, "342.cbz", 342, ordered)
        ZipFile(File(root, "342.cbz")).use { zip ->
            assertEquals(ordered.map { it.name }, zip.entries().asSequence().map { it.name }.toList())
        }
        assertTrue(ChapterFiles.alreadyPublished(parent, "342", 15))
    }

    @Test
    fun staleListingAfterProcessDeathNeedsNoImageOrListRequests() = runBlocking {
        transfer(item()).run(emptyMap())
        val recovered = restored()
        requests.clear()
        listings = 0
        val images = transfer(recovered).run(recover(staleDirectory(), recovered))
        assertEquals(0, listings)
        assertTrue(requests.isEmpty())
        assertEquals(15, images.size)
        assertEquals(15, recovered.downloadedImages)
    }

    @Test
    fun missingRecordedFileStopsWithoutNetworkOrDeletion() {
        runBlocking { transfer(item()).run(emptyMap()) }
        val recovered = restored()
        File(root, "014.png").delete()
        requests.clear()
        listings = 0
        val error = assertThrows(SavedPagesUnavailable::class.java) {
            runBlocking { transfer(recovered).run(recover(staleDirectory(), recovered)) }
        }
        assertEquals(FailureCode.SAVED_PAGES, FailureCode.classify(error))
        assertTrue(requests.isEmpty())
        assertEquals(0, listings)
        assertEquals(14, root.listFiles()!!.size)
    }

    @Test
    fun interruptAtFiveThenResumeWithoutRequestingTheFirstFive() = runBlocking {
        val atSix = CompletableDeferred<Unit>()
        val worker = launch {
            transfer(item(), 1) { page ->
                if (page.number == 6) {
                    atSix.complete(Unit)
                    awaitCancellation()
                }
                listOf(write(page.number))
            }.run(emptyMap())
        }
        withTimeout(5000) { atSix.await() }
        worker.cancelAndJoin()
        val recovered = restored()
        assertEquals(5, recovered.savedNames.size)
        requests.clear()
        counts.clear()
        transfer(recovered).run(recover(staleDirectory(), recovered))
        assertEquals((6..15).toList(), requests.sorted())
        assertEquals(5, counts.first())
        assertEquals(15, counts.last())
        assertTrue(counts.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun lastPageRefreshKeepsEarlierPagesReady() = runBlocking {
        val download = item()
        transfer(download, 1) { page ->
            if (page.number == 15 && listings == 1) throw PageRequestFailure(SocketTimeoutException())
            if (listings == 2) assertEquals("request-2-14", page.url)
            listOf(write(page.number))
        }.run(emptyMap())
        assertEquals((1..15).toList() + 15, requests)
        assertEquals((0..15).toList(), counts)
        assertEquals(2, listings)
    }

    @Test
    fun persistentLastPageFailureIsBounded() {
        val download = item()
        assertThrows(SocketTimeoutException::class.java) {
            runBlocking {
                transfer(download, 1) { page ->
                    if (page.number == 15) throw PageRequestFailure(SocketTimeoutException())
                    listOf(write(page.number))
                }.run(emptyMap())
            }
        }
        assertEquals(2, listings)
        assertEquals((1..15).toList() + 15, requests)
        assertEquals(14, download.downloadedImages)
    }

    @Test
    fun failedWholeChapterHasNoSecondPass() {
        assertThrows(IOException::class.java) {
            runBlocking {
                transfer(item()) { throw PageRequestFailure(IOException("offline")) }.run(emptyMap())
            }
        }
        assertEquals(1, listings)
        assertEquals((1..15).toList(), requests.sorted())
    }

    @Test
    fun storageWriteFailureDoesNotTriggerImageRefresh() {
        val download = item()
        assertThrows(IOException::class.java) {
            runBlocking {
                transfer(download, 1) { page ->
                    if (page.number == 15) throw IOException("disk full")
                    listOf(write(page.number))
                }.run(emptyMap())
            }
        }
        assertEquals(1, listings)
        assertEquals((1..15).toList(), requests)
        assertEquals(14, download.downloadedImages)
    }

    @Test
    fun elevenOfFifteenRefusedPageAndArchiveRenamesFinishWithoutRefetch() = runBlocking {
        val download = item().apply { knownPageCount = 15 }
        val existing = (1..11).associateWith { listOf(write(it)) }
        download.savedNames = existing.mapValues { listOf(it.value.single().name!!) }
        val dir = UniFile.fromFile(root)!!
        val storage = VerifiedStorage { _, _ -> throw UnsupportedOperationException("rename") }
        val writer = PageWriter(dir, storage) { "png" }
        val saved = transfer(download) { page ->
            val stem = ChapterFiles.prefix(page.number, 15)
            listOf(writer.cached(stem, png.inputStream(), png.size.toLong())!!)
        }.run(recover(dir, download))
        assertEquals((12..15).toList(), requests.sorted())
        assertEquals(1, listings)
        assertEquals(15, download.downloadedImages)
        assertTrue(counts.all { it >= 11 })
        assertEquals(15, restored().savedNames.size)
        ChapterFiles.archive(dir, "342.cbz", 342, saved, storage)
        assertTrue(ChapterFiles.alreadyPublished(dir, "342", 15))
        ZipFile(File(root, "342.cbz")).use { archive ->
            assertEquals(15, archive.size())
            for (i in 1..15) {
                val name = ChapterFiles.prefix(i, 15) + ".png"
                assertTrue(archive.getInputStream(archive.getEntry(name)).use { it.readBytes().contentEquals(png) })
            }
        }
    }

    @Test
    fun lateLocalFailureAllowsInflightSiblingsToCheckpoint() {
        val download = item().apply { knownPageCount = 15 }
        val existing = (1..11).associateWith { listOf(write(it)) }
        val unblock = CompletableDeferred<Unit>()
        assertThrows(DownloadProblem::class.java) {
            runBlocking {
                withTimeout(5000) {
                    transfer(download) { page ->
                        if (page.number == 15) {
                            unblock.complete(Unit)
                            throw DownloadProblem(FailureCode.PAGE_WRITE)
                        }
                        unblock.await()
                        listOf(write(page.number))
                    }.run(existing)
                }
            }
        }
        assertEquals(15, download.failedPage)
        assertEquals(14, download.downloadedImages)
        assertEquals((1..14).toSet(), restored().savedNames.keys)
        assertEquals((12..15).toList(), requests.sorted())
        requests.clear()
        val retry = restored()
        runBlocking { transfer(retry).run(recover(UniFile.fromFile(root)!!, retry)) }
        assertEquals(listOf(15), requests)
        assertEquals(15, retry.downloadedImages)
    }

    @Test
    fun storageFailureStopsAssigningNewPages() {
        val download = item()
        assertThrows(IOException::class.java) {
            runBlocking {
                transfer(download, 1) { page ->
                    if (page.number == 3) throw IOException("storage failure")
                    listOf(write(page.number))
                }.run(emptyMap())
            }
        }
        assertEquals(listOf(1, 2, 3), requests)
        assertEquals(3, download.failedPage)
        assertEquals(2, download.downloadedImages)
    }
}
