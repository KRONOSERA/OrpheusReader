package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.forPageLoad
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.loader.savedPreviewPages
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ReaderRepairTest {
    @TempDir lateinit var temp: File

    private fun file(name: String): UniFile = UniFile.fromFile(File(temp, name).apply { writeText(name) })!!

    @Test
    fun savedChapter10HasAVisibleGapAndAllLaterPages() {
        val files = (1..67).filterNot { it == 64 }.associateWith { listOf(file("$it.png")) }
        val pages = savedPreviewPages(67, files) { "missing $it" }
        assertEquals(67, pages.size)
        assertEquals(66, pages.count { it.status == Page.State.Ready })
        assertEquals("missing 64", (pages[63].status as Page.State.Error).error.message)
        assertNull(pages[63].stream)
        assertEquals("65.png", pages[64].stream!!().bufferedReader().use { it.readText() })
        assertEquals("67.png", pages.last().stream!!().bufferedReader().use { it.readText() })
        assertEquals(66, temp.listFiles()!!.size)
    }

    @Test
    fun savedPreviewRetainsSplitImagesAndLabelsOriginalPageNumber() {
        val files = mapOf(1 to listOf(file("001__001.png"), file("001__002.png")), 3 to listOf(file("003.png")))
        val pages = savedPreviewPages(3, files) { "missing $it" }
        assertEquals(listOf(0, 1, 2, 3), pages.map { it.index })
        assertEquals("missing 2", (pages[2].status as Page.State.Error).error.message)
        assertEquals("001__002.png", pages[1].stream!!().bufferedReader().use { it.readText() })
        assertEquals(Page.State.Ready, pages[3].status)
    }

    @Test
    fun cachedManifestRevalidatesOnceAndOnlyTheBrokenImageIsRequestedAgain() {
        // Real OkHttp cache and HTTP exchanges on loopback. No external server or credentials.
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 7000
            val transcript = FutureTask {
                List(5) { n ->
                    server.accept().use { socket ->
                        socket.soTimeout = 7000
                        val reader = socket.getInputStream().bufferedReader()
                        val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        val path = headers.first().split(' ')[1]
                        val code = if (path == "/expired") "404 Not Found" else "200 OK"
                        val body = when (path) {
                            "/list" -> if (n == 0) "/expired" else "/fresh"
                            else -> "test"
                        }
                        val cache = if (path == "/list") "public, max-age=3600" else "no-store"
                        val head = "HTTP/1.1 $code\r\nContent-Length: ${body.length}\r\nCache-Control: $cache\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().write((head + body).toByteArray())
                        path to headers.any { it.equals("Cache-Control: no-cache", ignoreCase = true) }
                    }
                }
            }
            thread(isDaemon = true) { transcript.run() }
            val client = OkHttpClient.Builder().cache(Cache(File(temp, "cache"), 1_000_000))
                .callTimeout(5, TimeUnit.SECONDS).build()
            try {
                fun get(path: String): String {
                    val request = Request.Builder().url("http://127.0.0.1:${server.localPort}$path").build()
                    return client.newCall(request.forPageLoad()).execute().use {
                        if (it.code == 404) throw PageRequestFailure(HttpException(404))
                        it.body.string()
                    }
                }
                val chapter = Download(mockk(), Manga.create(), Chapter.create())
                val transfer = ChapterTransfer(
                    download = chapter,
                    parallelism = 1,
                    pageList = { listOf(Page(0, "/first"), Page(1, get("/list"))) },
                    fetch = { page, _ ->
                        assertEquals("test", get(page.url))
                        listOf(file("${page.number}.png"))
                    },
                    checkpoint = {},
                    progress = {},
                    retryDelay = { assertEquals("/expired", get("/list")) },
                )
                val result = runBlocking { transfer.run(emptyMap()) }
                assertEquals(2, result.size)
                val log = transcript.get(8, TimeUnit.SECONDS)
                assertEquals(listOf("/list", "/first", "/expired", "/list", "/fresh"), log.map { it.first })
                assertFalse(log.first().second)
                assertTrue(log[3].second)
                assertTrue(log[4].second)
                assertTrue(client.cache!!.hitCount() >= 1)
            } finally {
                client.connectionPool.evictAll()
                client.cache?.close()
                client.dispatcher.executorService.shutdown()
            }
        }
    }
}
