package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.content.SharedPreferences
import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.io.File
import java.io.IOException
import java.util.Base64

/** Regression coverage for the 2.0.6 downloader review. All responses and files are synthetic. */
class DownloaderRegressionTest {
    @TempDir lateinit var root: File

    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )

    private fun uni(file: File) = UniFile.fromFile(file)!!

    private fun image(folder: File, page: Int): UniFile {
        val f = File(folder, ChapterFiles.prefix(page, 15) + ".png")
        f.writeBytes(png)
        return uni(f)
    }

    @BeforeEach
    fun prepare() {
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
    }

    @AfterEach
    fun reset() = unmockkStatic(TextUtils::class)

    @Test
    fun scatteredGapsAreChosenByNumber() = runBlocking {
        val missing = setOf(2, 6, 9, 13)
        val existing = (1..15).filterNot { it in missing }.associateWith { listOf(image(root, it)) }
        val item = Download(mockk(), Manga.create(), Chapter.create()).apply {
            knownPageCount = 15
            savedNames = existing.mapValues { listOf(it.value.single().name!!) }
        }
        val calls = mutableListOf<Int>()
        val counts = mutableListOf<Int>()
        val files = ChapterTransfer(
            download = item,
            parallelism = 5,
            pageList = { List(15) { Page(it) } },
            fetch = { page, _ ->
                calls.add(page.number)
                listOf(image(root, page.number))
            },
            checkpoint = {},
            progress = { counts.add(item.downloadedImages) },
        ).run(existing)
        assertEquals(11, counts.first())
        assertEquals(15, counts.last())
        assertEquals(missing.sorted(), calls.sorted())
        assertEquals((1..15).toList(), files.map { it.name!!.substringBefore('.').toInt() })
    }

    @Test
    fun first429StopsWaitingPagesAndSavesInflightSiblings() {
        val item = Download(mockk(), Manga.create(), Chapter.create())
        val writer = PageWriter(uni(root)) { "png" }
        val firstFive = CompletableDeferred<Unit>()
        val started = mutableListOf<Int>()
        val afterError = mutableListOf<Int>()
        var listings = 0
        val error = assertThrows(HttpException::class.java) {
            // One event loop makes this ordering reproducible. The first request waits
            // until pages 2..5 have started, then returns an actual synthetic HTTP 429.
            runBlocking {
                withTimeout(10_000) {
                    ChapterTransfer(
                        download = item,
                        parallelism = 5,
                        pageList = {
                            listings++
                            List(15) { Page(it) }
                        },
                        fetch = { page, count ->
                            val n = page.number
                            val first = item.pages!!.first()
                            started.add(n)
                            if (first.status is Page.State.Error) afterError.add(n)
                            if (started.size == 5) firstFive.complete(Unit)
                            if (n == 1) {
                                firstFive.await()
                            } else {
                                while (first.status !is Page.State.Error) yield()
                            }
                            val reply = Response.Builder()
                                .request(Request.Builder().url("https://example.invalid/page").build())
                                .protocol(Protocol.HTTP_1_1)
                                .code(if (n == 1) 429 else 200)
                                .message(if (n == 1) "Too Many Requests" else "OK")
                                .body(png.toResponseBody())
                                .build()
                            listOf(writer.response(ChapterFiles.prefix(n, count), reply) {})
                        },
                        checkpoint = {},
                        progress = {},
                        retryDelay = { error("429 must never reach the delayed retry") },
                    ).run(emptyMap())
                }
            }
        }
        assertEquals(429, error.code)
        assertEquals(429, item.httpStatus)
        assertEquals(1, item.failedPage)
        assertEquals(1, listings)
        assertEquals((1..5).toList(), started.sorted())
        assertTrue(afterError.isEmpty())
        assertEquals((2..5).toSet(), item.savedNames.keys)
        assertEquals(4, item.downloadedImages)
    }

    @Test
    fun titleChangeKeepsTheCheckpointWithItsFiles() {
        checkRestoredName("342 revised", "Team A")
    }

    @Test
    fun scanlatorChangeKeepsTheCheckpointWithItsFiles() {
        checkRestoredName("342", "Team B")
    }

    private fun checkRestoredName(newTitle: String, newTeam: String) {
        val context = mockk<Context>()
        val preferences = mockk<SharedPreferences>()
        every { context.getSharedPreferences("active_downloads", 0) } returns preferences
        val manager = mockk<SourceManager>()
        val source = mockk<HttpSource>()
        every { manager.get(12L) } returns source
        val manga = mockk<GetManga>()
        val chapter = mockk<GetChapter>()
        coEvery { manga.await(1L) } returns Manga.create().copy(id = 1L, source = 12L)
        val original = Chapter.create().copy(
            id = 342L,
            mangaId = 1L,
            url = "/chapter/342",
            name = "342",
            scanlator = "Team A",
        )
        val renamed = original.copy(name = newTitle, scanlator = newTeam)
        coEvery { chapter.await(342L) } returns renamed
        val provider = DownloadProvider(context, mockk(), mockk())
        fun folder(ch: Chapter): File {
            val name = provider.getChapterDirName(ch.name, ch.scanlator, ch.url, false)
            return File(root, name + Downloader.TMP_DIR_SUFFIX)
        }
        val before = folder(original).apply { mkdir() }
        val names = (1..11).associateWith { listOf(image(before, it).name!!) }
        val start = Download(source, Manga.create().copy(id = 1L, source = 12L), original)
        val stage = before.name.removeSuffix(Downloader.TMP_DIR_SUFFIX)
        Staging.bind(start, stage)
        val row = Json.encodeToString(
            DownloadObject(1, 342, 0, pageCount = 15, savedNames = names,
                stageBase = stage, stageIdentity = start.stageIdentity, held = true),
        )
        every { preferences.all } returns mutableMapOf("342" to row)
        repeat(2) {
            val restored = runBlocking { DownloadStore(context, manager, Json, manga, chapter).restore().single() }
            assertEquals(renamed, restored.chapter)
            assertEquals(names, restored.savedNames)
            val now = folder(restored.chapter).apply { mkdirs() }
            assertNotEquals(before, now)
            assertThrows(SavedPagesUnavailable::class.java) {
                ChapterFiles.recover(uni(now), restored.savedNames)
            }
            // Use the exact PNG bytes instead of relying on Android's native decoder on the JVM.
            assertTrue(restored.held.value)
            val dir = runBlocking {
                Staging.open(uni(root), restored, now.name.removeSuffix(Downloader.TMP_DIR_SUFFIX)) { error("Already bound") }
            }
            assertEquals(before.name, dir.name)
            val recovered = ChapterFiles.recover(dir, restored.savedNames) { file ->
                file.openInputStream().use { stream -> stream.readBytes().contentEquals(png) }
            }
            assertEquals(names.keys, recovered.keys)
            for (entries in recovered.values) {
                assertArrayEquals(png, entries.single().openInputStream().use { stream -> stream.readBytes() })
            }
        }
    }

    @Test
    fun onlyOfferUniqueLegacyFolderAndWaitForConfirmation() = checkLegacyFolders(1)

    @Test
    fun neverChooseBetweenAmbiguousLegacyFolders() = checkLegacyFolders(2)

    private fun checkLegacyFolders(candidates: Int) {
        val provider = DownloadProvider(mockk(), mockk(), mockk())
        val chapter = Chapter.create().copy(id = 342L, mangaId = 1L, url = "/chapter/342", name = "Revised")
        fun name(title: String) = provider.getChapterDirName(title, "A", chapter.url, false)
        val folders = List(candidates) { n ->
            File(root, name("Original$n") + Downloader.TMP_DIR_SUFFIX).apply { mkdir() }
        }
        val files = folders.map { image(it, 1).name!! }
        // Reproduce the pre-2.0.7 JSON layout, with no stage, hold or retry fields.
        val json = """{"mangaId":1,"chapterId":342,"order":0,"savedNames":{"1":["${files.first()}"]}}"""
        val row = Json.decodeFromString<DownloadObject>(json)
        val item = Download(mockk(), Manga.create().copy(id = 1L, source = 12L), chapter).apply {
            savedNames = row.savedNames
            stageBase = row.stageBase
            stageIdentity = row.stageIdentity
        }
        assertFalse(row.held)
        assertEquals(0, row.throttleCount)
        fun open() = runBlocking {
            Staging.open(uni(root), item, name(chapter.name)) { error("Unexpected rebind") }
        }
        assertThrows(SavedPagesUnavailable::class.java) { open() }
        assertEquals(null, item.stageBase)
        assertEquals(if (candidates == 1) name("Original0") else null, item.legacyCandidate)
        assertEquals(candidates, root.listFiles()!!.size)
        folders.forEach { assertArrayEquals(png, File(it, files.first()).readBytes()) }
        if (candidates == 1) {
            Staging.bind(item, requireNotNull(item.legacyCandidate))
            assertEquals(folders.single().name, open().name)
        }
    }

    @Test
    fun refuseSavedFolderWhenChapterIdentityChanges() {
        val original = Chapter.create().copy(id = 342L, mangaId = 1L, url = "/chapter/342")
        val manga = Manga.create().copy(id = 1L, source = 12L)
        val before = Download(mockk(), manga, original)
        Staging.bind(before, "Original")
        val dir = File(root, "Original" + Downloader.TMP_DIR_SUFFIX).apply { mkdir() }
        val file = image(dir, 1)
        val other = Download(mockk(), manga, original.copy(url = "/chapter/other")).apply {
            stageBase = before.stageBase
            stageIdentity = before.stageIdentity
        }
        assertThrows(SavedPagesUnavailable::class.java) {
            runBlocking { Staging.open(uni(root), other, "Revised") { error("Unexpected bind") } }
        }
        assertArrayEquals(png, file.openInputStream().use { it.readBytes() })
        assertEquals(1, root.listFiles()!!.size)
    }

    @Test
    fun emptyFolderReceiptIsRebuilt() = folderReceipt(ByteArray(0))

    @Test
    fun shortFolderReceiptIsRebuilt() = folderReceipt(ByteArray(13) { 3 })

    @Test
    fun differentFullProofStaysAConflict() = folderReceipt(ByteArray(32) { 4 })

    private fun folderReceipt(proof: ByteArray) {
        val stage = File(root, "342_tmp").apply { mkdir() }
        val page = image(stage, 1)
        val marker = File(root, VerifiedStorage.chapterReceipt("342")).apply { writeBytes(proof) }
        var renameCalls = 0
        val storage = VerifiedStorage { _, _ ->
            renameCalls++
            throw IOException("rename refused")
        }
        if (proof.size < 32) {
            runBlocking { storage.publishFolder(uni(root), uni(stage), "342", listOf(page)) }
            assertArrayEquals(png, File(root, "342/001.png").readBytes())
            assertFalse(marker.exists())
            return
        }
        repeat(2) {
            val failure = assertThrows(DownloadProblem::class.java) {
                runBlocking { storage.publishFolder(uni(root), uni(stage), "342", listOf(page)) }
            }
            assertEquals(FailureCode.FILE_CONFLICT, failure.reason)
            assertArrayEquals(proof, marker.readBytes())
            assertArrayEquals(png, File(stage, "001.png").readBytes())
            assertFalse(File(root, "342").exists())
        }
        assertEquals(0, renameCalls)
    }

    @Test
    fun absentMarkerAllowsTheSameFolderToFinishByCopying() = runBlocking {
        val stage = File(root, "342_tmp").apply { mkdir() }
        val page = image(stage, 1)
        val storage = VerifiedStorage { _, _ -> throw IOException("rename refused") }
        storage.publishFolder(uni(root), uni(stage), "342", listOf(page))
        assertArrayEquals(png, File(root, "342/001.png").readBytes())
        assertFalse(File(root, VerifiedStorage.chapterReceipt("342")).exists())
    }

    @Test
    fun pageAndArchiveDropEmptyReceiptsWithNoDestination() = runBlocking {
        val pageMarker = File(root, VerifiedStorage.pageReceipt("001.png")).apply { writeBytes(byteArrayOf()) }
        val archiveMarker = File(root, VerifiedStorage.chapterReceipt("342.cbz")).apply { writeBytes(byteArrayOf()) }
        val storage = VerifiedStorage()
        storage.repairPages(uni(root)) {}
        assertFalse(storage.recoverArchive(uni(root), "orpheus-342.cbz_tmp", "342.cbz"))
        assertTrue(!pageMarker.exists() && !archiveMarker.exists())
    }

    @Test
    fun serialRefreshStopsAt429AndReportsItBefore503() {
        val item = Download(mockk(), Manga.create(), Chapter.create())
        val calls = mutableListOf<Pair<Int, Int>>()
        var pass = 0
        val error = assertThrows(HttpException::class.java) {
            runBlocking {
                ChapterTransfer(
                    download = item,
                    parallelism = 1,
                    pageList = {
                        pass++
                        List(4) { Page(it) }
                    },
                    fetch = { page, _ ->
                        calls.add(pass to page.number)
                        if (page.number == 1 || pass == 1 && page.number <= 3) {
                            throw PageRequestFailure(HttpException(503))
                        }
                        if (page.number == 2) throw PageRequestFailure(HttpException(429))
                        listOf(image(root, page.number))
                    },
                    checkpoint = {},
                    progress = {},
                    retryDelay = {},
                ).run(emptyMap())
            }
        }
        assertEquals(listOf(1, 2), calls.filter { it.first == 2 }.map { it.second })
        assertEquals(429, error.code)
        assertEquals(429, item.httpStatus)
        assertEquals(2, item.failedPage)
        assertEquals(setOf(4), item.savedNames.keys)
    }

    @Test
    fun interruptedReceiptWriteCanBeRecoveredWithoutDownloading() {
        val stage = File(root, "342_tmp").apply { mkdir() }
        val page = image(stage, 1)
        val markerName = VerifiedStorage.chapterReceipt("342")
        val marker = File(root, markerName)
        val storage = VerifiedStorage { _, _ -> throw IOException("rename refused") }
        val parent = mockk<UniFile>()
        every { parent.findFile(any()) } answers { uni(root).findFile(firstArg()) }
        every { parent.listFiles() } answers { uni(root).listFiles() }
        val receipt = mockk<UniFile>()
        every { parent.createFile(markerName) } returns receipt
        every { receipt.name } returns markerName
        every { receipt.openOutputStream() } answers {
            object : java.io.OutputStream() {
                override fun write(b: Int) = error("Expected a digest")
                override fun write(b: ByteArray, off: Int, len: Int) {
                    assertEquals(32, len)
                    marker.writeBytes(b.copyOfRange(off, off + 13))
                    throw IOException("simulated interrupted marker write")
                }
            }
        }
        val interrupted = assertThrows(IOException::class.java) {
            runBlocking { storage.publishFolder(parent, uni(stage), "342", listOf(page)) }
        }
        assertEquals("simulated interrupted marker write", interrupted.message)
        assertEquals(13L, marker.length())
        runBlocking { storage.publishFolder(uni(root), uni(stage), "342", listOf(page)) }
        assertArrayEquals(png, File(root, "342/001.png").readBytes())
        assertFalse(marker.exists())
    }

    @Test
    fun existingFolderBlocksRepairEvenIfMarkerIsShort() {
        val stage = File(root, "342_tmp").apply { mkdir() }
        val page = image(stage, 1)
        val marker = File(root, VerifiedStorage.chapterReceipt("342")).apply { writeBytes(ByteArray(13)) }
        val existing = File(root, "342").apply { mkdir() }
        File(existing, "001.png").writeText("other data")
        val problem = assertThrows(DownloadProblem::class.java) {
            runBlocking { VerifiedStorage().publishFolder(uni(root), uni(stage), "342", listOf(page)) }
        }
        assertEquals(FailureCode.FILE_CONFLICT, problem.reason)
        assertEquals("other data", File(existing, "001.png").readText())
        assertEquals(13L, marker.length())
        assertTrue(stage.isDirectory)
    }

    @Test
    fun providerReadErrorIsDistinctFromAMalformedProof() {
        val stage = File(root, "342_tmp").apply { mkdir() }
        val page = image(stage, 1)
        val markerName = VerifiedStorage.chapterReceipt("342")
        val unreadable = mockk<UniFile>()
        val parent = mockk<UniFile>()
        every { parent.findFile(markerName) } returns unreadable
        every { unreadable.openInputStream() } throws IOException("cannot read existing proof")
        val problem = assertThrows(IOException::class.java) {
            runBlocking { VerifiedStorage().publishFolder(parent, uni(stage), "342", listOf(page)) }
        }
        assertEquals("cannot read existing proof", problem.message)
        assertArrayEquals(png, File(stage, "001.png").readBytes())
    }
}
