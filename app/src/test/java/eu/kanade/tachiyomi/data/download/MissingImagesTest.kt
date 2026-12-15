package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.forPageLoad
import eu.kanade.tachiyomi.network.withPageRevalidation
import eu.kanade.tachiyomi.source.model.Page
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.io.File

class MissingImagesTest {
    @TempDir lateinit var root: File
    private val download = Download(
        mockk(),
        Manga.create().copy(id = 8, source = 12),
        Chapter.create().copy(id = 10, mangaId = 8, url = "/chapter/ten"),
    )
    private val request = Request.Builder().url("https://reader.invalid/path?q=hidden").build()
    private val calls = mutableListOf<Pair<Int, Int>>()
    private val checks = mutableListOf<Boolean>()
    private val progress = mutableListOf<Int>()
    private var pass = 0

    private fun write(number: Int): List<UniFile> = listOf(
        UniFile.fromFile(File(root, "$number.png").apply { writeText("synthetic image $number") })!!,
    )

    private fun transfer(
        count: Int,
        gaps: Set<Int>,
        existing: Boolean = false,
        cache: (Int) -> List<UniFile>? = { null },
        delay: () -> Unit = {},
        fetch: (Int, Int) -> Unit,
    ): List<UniFile> = runBlocking {
        val saved = if (existing) {
            download.knownPageCount = count
            (1..count).filterNot { it in gaps }.associateWith(::write).also { items ->
                download.savedNames = items.mapValues { listOf(it.value.single().name!!) }
            }
        } else emptyMap()
        ChapterTransfer(
            download = download,
            parallelism = 3,
            pageList = {
                pass++
                checks += request.forPageLoad().cacheControl.noCache
                List(count) { Page(it, "manifest-$pass-$it") }
            },
            fetch = { page, _ ->
                val number = page.number
                calls.add(pass to number)
                fetch(pass, number)
                write(number)
            },
            checkpoint = {},
            progress = { progress.add(download.downloadedImages) },
            cachedPage = { page, _ -> cache(page.number) },
            retryDelay = { delay() },
        ).run(saved)
    }

    private fun absent(): Nothing = throw PageRequestFailure(HttpException(404))

    @Test
    fun chapter12RecoversFourGapsWithoutReplaying146Pages() {
        val gaps = setOf(33, 66, 99, 132)
        val files = transfer(150, gaps) { attempt, page ->
            if (attempt == 1 && page in gaps) absent()
            if (attempt == 2) assertTrue(request.forPageLoad().cacheControl.noCache)
        }
        assertEquals(listOf(false, true), checks)
        assertEquals(154, calls.size)
        assertEquals(gaps.toList(), calls.filter { it.first == 2 }.map { it.second })
        assertEquals((1..150).map { "$it.png" }, files.map { it.name })
        assertEquals((0..150).toList(), progress)
    }

    @Test
    fun chapter10ReaderImageArrivesWhileTheDownloaderIsWaiting() {
        var available = false
        val files = transfer(
            67, setOf(64), existing = true,
            delay = { available = true },
            cache = { if (available && it == 64) write(it) else null },
        ) { _, page -> assertEquals(64, page); absent() }
        assertEquals(67, files.size)
        assertEquals(listOf(1 to 64), calls)
        assertEquals(1, pass)
        assertEquals(listOf(66, 67), progress)
    }

    @Test
    fun manualRepairUsesTheReaderBeforeAnyNetworkCall() {
        download.retryMissingImages = true
        val files = transfer(97, setOf(63), existing = true, cache = { write(it) }) { _, _ -> error("network") }
        assertEquals(97, files.size)
        assertTrue(calls.isEmpty() && checks.isEmpty())
    }

    @Test
    fun retryAfterRestartUsesOnlyUncachedGapsAndOneRevalidation() {
        download.retryMissingImages = true
        val files = transfer(
            150, setOf(33, 66, 99, 132), existing = true,
            cache = { if (it == 33) write(it) else null },
        ) { _, _ -> assertTrue(request.forPageLoad().cacheControl.noCache) }
        assertEquals(150, files.size)
        assertEquals(listOf(1 to 66, 1 to 99, 1 to 132), calls)
        assertEquals(listOf(true), checks)
        assertEquals(146, progress.first())
        assertEquals(150, progress.last())
    }

    @Test
    fun real404StaysIncompleteWithCorrectPositionsAndNoLoop() {
        val gaps = setOf(33, 62, 97, 111)
        val error = assertThrows(HttpException::class.java) {
            transfer(150, gaps) { _, page -> if (page in gaps) absent() }
        }
        assertEquals(404, error.code)
        assertEquals(2, pass)
        assertEquals(146, download.downloadedImages)
        assertEquals(33, download.failedPage)
        assertEquals(gaps.toList(), download.pendingNumbers())
        assertEquals(146, root.listFiles()!!.size)
        assertEquals(154, calls.size)
    }

    @Test
    fun persistentMissingPageIsContactedOnlyOnceOnExplicitRetry() {
        download.retryMissingImages = true
        assertThrows(HttpException::class.java) { transfer(96, setOf(62), existing = true) { _, _ -> absent() } }
        assertEquals(listOf(1 to 62), calls)
        assertEquals(listOf(true), checks)
        assertEquals(95, download.savedNames.size)
    }

    @Test
    fun entire404ChapterDoesNotRetry() {
        assertThrows(HttpException::class.java) { transfer(5, emptySet()) { _, _ -> absent() } }
        assertEquals(1, pass)
        assertEquals(5, calls.size)
    }

    @Test
    fun revalidationCannotBleedIntoAnotherChapter() = runBlocking {
        val inRepair = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        val job = launch {
            withPageRevalidation {
                inRepair.complete(Unit)
                done.await()
                withContext(Dispatchers.Default) {
                    val fresh = request.forPageLoad()
                    assertTrue(fresh.cacheControl.noCache)
                    assertEquals(request.url, fresh.url)
                    val offline = request.newBuilder().header("Cache-Control", "only-if-cached").build()
                    assertSame(offline, offline.forPageLoad())
                }
            }
        }
        inRepair.await()
        assertSame(request, request.forPageLoad())
        done.complete(Unit)
        job.join()
        assertSame(request, request.forPageLoad())
    }

    @Test
    fun changedManifestCannotShiftSavedPositions() {
        val original = List(3) { Page(it, "", "slot-$it") }
        assertThrows(SavedPagesUnavailable::class.java) { checkRefreshedOrder(original, original.reversed()) }
        assertThrows(SavedPagesUnavailable::class.java) { checkRefreshedOrder(original, original.drop(1)) }
        checkRefreshedOrder(original, List(3) { Page(it, "", "new-$it") })
    }

    @Test
    fun readerHintsRequireTheSameEditionAndUncommittedPage() {
        download.knownPageCount = 67
        download.savedNames = mapOf(2 to listOf("002.png"))
        fun offer(source: Long = 12, manga: Long = 8, chapter: Long = 10, url: String = "/chapter/ten", count: Int = 67, index: Int = 63) =
            download.acceptReaderImage(source, manga, chapter, url, count, index, "image")
        assertFalse(offer(source = 9))
        assertFalse(offer(manga = 9))
        assertFalse(offer(chapter = 9))
        assertFalse(offer(url = "other"))
        assertFalse(offer(count = 68))
        assertFalse(offer(index = -1))
        assertFalse(offer(index = 67))
        assertFalse(offer(index = 1))
        assertTrue(offer())
        assertFalse(offer())
        assertEquals(mapOf(64 to "image"), download.readerImages)
    }

    @Test
    fun anIdleQueueOf321ChaptersOnlySelectsTheEligible404s() {
        val queue = List(321) { i ->
            Download(download.source, download.manga, download.chapter.copy(id = i.toLong())).apply {
                status = Download.State.QUEUE
                if (i in 10..16 && i != 11) {
                    status = Download.State.ERROR
                    knownPageCount = 96
                    failedPage = 63
                    httpStatus = if (i == 16) 429 else 404
                    failure = FailureCode.HTTP
                    held.value = i == 13
                }
            }
        }
        assertEquals(listOf(10L, 12L, 14L, 15L), repairCandidates(queue).map { it.chapter.id })
        assertEquals(315, queue.count { it.status == Download.State.QUEUE })
        assertTrue(queue[13].held.value)
        assertEquals(429, queue[16].httpStatus)
    }

    @Test
    fun throttlingDuringFourGapRefreshStopsAllRemainingRetries() {
        val missing = setOf(33, 66, 99, 132)
        val error = assertThrows(HttpException::class.java) {
            transfer(150, missing) { attempt, page ->
                if (attempt == 1 && page in missing) absent()
                if (attempt == 2) throw PageRequestFailure(HttpException(429, "120"))
            }
        }
        assertEquals(429, error.code)
        assertEquals("120", error.retryAfter)
        assertEquals(listOf(2 to 33), calls.filter { it.first == 2 })
        assertEquals(146, download.savedNames.size)
    }

    @Test
    fun mass404DoesNotTriggerASecondPassOverTheChapter() {
        val missing = (1..40).toSet()
        assertThrows(HttpException::class.java) {
            transfer(67, missing) { _, number -> if (number in missing) absent() }
        }
        assertEquals(1, pass)
        assertEquals(67, calls.size)
        assertEquals(27, download.savedNames.size)
    }

    @Test
    fun bulkRetryOnlyTargetsImage404sAndRespectsHolds() {
        download.knownPageCount = 96
        download.failedPage = 63
        download.httpStatus = 404
        download.failure = FailureCode.HTTP
        download.status = Download.State.ERROR
        assertTrue(download.canRepairImages())
        download.held.value = true
        assertFalse(download.canRepairImages())
        download.held.value = false
        download.httpStatus = 429
        assertFalse(download.canRepairImages())
        download.httpStatus = 404
        download.failedPage = null
        assertFalse(download.canRepairImages())
    }
}
