package eu.kanade.tachiyomi.extension

import android.content.Context
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.requestMangaUpdate
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.CompressionInterceptor
import okhttp3.Gzip
import okhttp3.OkHttpClient
import okhttp3.brotli.Brotli
import okhttp3.zstd.Zstd
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Base64
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

class SourceNetworkTest {
    @TempDir
    lateinit var temp: File

    private fun usingClient(verbose: Boolean = false, block: (OkHttpClient) -> Unit) {
        val context = mockk<Context>()
        val cookies = mockk<CookieManager>()
        val prefs = mockk<NetworkPreferences>()
        every { context.cacheDir } returns temp
        every { cookies.getCookie(any()) } returns null
        every { prefs.verboseLogging.get() } returns verbose
        every { prefs.dohProvider.get() } returns -1
        every { prefs.defaultUserAgent.get() } returns "OrpheusTest"
        mockkStatic(CookieManager::class, ContextCompat::class)
        try {
            every { CookieManager.getInstance() } returns cookies
            every { ContextCompat.getMainExecutor(context) } returns Executor { it.run() }
            val client = NetworkHelper(context, prefs).client
            try {
                block(client)
            } finally {
                client.connectionPool.evictAll()
                client.cache?.close()
                client.dispatcher.executorService.shutdown()
            }
        } finally {
            unmockkStatic(CookieManager::class, ContextCompat::class)
        }
    }

    private fun clientForExtension(client: OkHttpClient): OkHttpClient {
        val required = setOf("UncaughtExceptionInterceptor", "UserAgentInterceptor", "CloudflareInterceptor")
        assertTrue(client.interceptors.map { it.javaClass.simpleName }.containsAll(required))
        val blocked = setOf("IgnoreGzipInterceptor", "BrotliInterceptor", "CompressionInterceptor")
        assertTrue(client.networkInterceptors.none { it.javaClass.simpleName in blocked })
        return client.newBuilder().addInterceptor(CompressionInterceptor(Gzip, Brotli, Zstd)).build()
    }

    @Test
    fun loggingDoesNotInstallCompressionHandlers() = usingClient(verbose = true) {
        clientForExtension(it)
    }

    // Real OkHttp exchange on loopback. Only Android services are mocked.
    private fun exchange(client: OkHttpClient, encoding: String, bytes: ByteArray): String {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val headers = FutureTask {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = socket.getInputStream().bufferedReader()
                    val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val head = "HTTP/1.1 200 OK\r\nContent-Encoding: $encoding\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(head.toByteArray())
                        write(bytes)
                        flush()
                    }
                    lines
                }
            }
            thread(isDaemon = true) { headers.run() }
            client.newCall(GET("http://127.0.0.1:${server.localPort}/popular")).execute().use {
                assertEquals(200, it.code)
                assertEquals("""{"titles":["Orpheus"]}""", it.body.string())
            }
            val lines = headers.get(5, TimeUnit.SECONDS)
            assertTrue(lines.contains("User-Agent: OrpheusTest"))
            return lines.single { it.startsWith("Accept-Encoding:", ignoreCase = true) }.substringAfter(':').trim()
        }
    }

    @Test
    fun defaultGzipAndExtensionBrotliDecodeOnce() = usingClient { client ->
        val gzip = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write("""{"titles":["Orpheus"]}""".toByteArray()) }
        }.toByteArray()
        assertEquals("gzip", exchange(client, "gzip", gzip))
        val ext = clientForExtension(client)
        val br = Base64.getDecoder().decode("iwqAeyJ0aXRsZXMiOlsiT3JwaGV1cyJdfQM=")
        val encodings = exchange(ext, "br", br).split(',').map { it.trim() }
        assertEquals(setOf("gzip", "br", "zstd"), encodings.toSet())
        assertTrue(exchange(ext, "gzip", gzip).contains("gzip"))
    }

    @Test
    fun sameTitleQueuesAcrossScreensWhileOtherTitlesProceed() = runBlocking {
        withTimeout(5000) {
            val release = CompletableDeferred<Unit>()
            val log = mutableListOf<String>()
            val api = object : Source {
                override val id = 12L
                override val name = "Test"
                override suspend fun getMangaUpdate(
                    manga: SManga,
                    chapters: List<SChapter>,
                    fetchDetails: Boolean,
                    fetchChapters: Boolean,
                ): SMangaUpdate {
                    log.add(manga.url)
                    if (manga.url == "/one") release.await()
                    return SMangaUpdate(manga, listOf(SChapter.create()))
                }
            }
            val first = SManga.create().apply { url = "/one" }
            val a = async(start = CoroutineStart.UNDISPATCHED) {
                api.requestMangaUpdate(first, emptyList(), true, true)
            }
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { api.getMangaDetails(first) }
            val b = async(start = CoroutineStart.UNDISPATCHED) { api.getChapterList(first) }
            waiting.cancelAndJoin()
            assertFalse(b.isCompleted)
            api.getMangaDetails(SManga.create().apply { url = "/two" })
            assertEquals(listOf("/one", "/two"), log)
            release.complete(Unit)
            assertEquals(1, a.await().chapters.size)
            assertEquals(1, b.await().size)
            assertEquals(listOf("/one", "/two", "/one"), log)
        }
    }
}
