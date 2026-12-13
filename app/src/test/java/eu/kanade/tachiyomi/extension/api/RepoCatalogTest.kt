@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package eu.kanade.tachiyomi.extension.api

import eu.kanade.tachiyomi.extension.util.CatalogAdapter
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.domain.extensionrepo.interactor.CreateExtensionRepo
import mihon.domain.extensionrepo.repository.ExtensionRepoRepository
import mihon.domain.extensionrepo.service.ExtensionRepoService
import mihon.domain.extensionrepo.service.RepoAddress
import mihon.domain.extensionrepo.service.RepoIndex
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class RepoCatalogTest {
    private val key = "https://repo.example.org/repo/index.pb"
    private val git = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
    private val sha = "1a".repeat(32)
    private val source = RepoIndex.Source(87342910234982132L, "أمثلة", "ar", "https://books.example.org")
    private val entry = RepoIndex.Entry(
        "Books", "org.example.books", RepoIndex.Resources("https://cdn.example.org/app.apk"),
        "1.6", 106011, "1.6.11", 1, listOf(source),
    )
    private val index = RepoIndex(
        "Examples", "EX", sha, RepoIndex.Contact("https://example.org"), RepoIndex.Catalog(listOf(entry)),
    )
    private val bytes = ProtoBuf.encodeToByteArray(RepoIndex.serializer(), index)
    private val gzip = ByteArrayOutputStream().apply { GZIPOutputStream(this).use { it.write(bytes) } }.toByteArray()

    @Test
    fun screenshotAndOldLinksIdentifyOneRepo() {
        for (url in listOf(
            RepoAddress.KEIYOUSHI, git, git.replace("index.pb", "index.min.json"),
            "  https://github.com/keiyoushi/extensions/blob/repo/index.pb?raw=true ",
            git.replace("/repo/", "/refs/heads/repo/"),
        )) assertEquals(git, RepoAddress.parse(url))
        assertEquals(git, RepoAddress.canonical(git.removeSuffix("/index.pb")))
        assertEquals(key, RepoAddress.indexUrl(RepoAddress.canonical(key)))
    }

    @Test
    fun legacyRowsRetainTheirDirectory() {
        val legacy = "https://example.org/repo/index.min.json"
        assertEquals("https://example.org/repo", RepoAddress.parse(legacy))
        assertEquals(legacy, RepoAddress.indexUrl(requireNotNull(RepoAddress.parse(legacy))))
    }

    @Test
    fun rejectsMalformedLinksAndCredentials() {
        listOf("http://a.org/index.pb", "https://user@a.org/index.pb", "https://a.org/file.pb",
            "https://a.org/index.pb?token=abc", "https://github.com/a/b/index.pb", "bad",
        ).forEach { assertNull(RepoAddress.parse(it)) }
    }

    @Test
    fun compressedAndDecodedBodiesProduceSameRows() {
        listOf(bytes, gzip).forEach {
            val decoded = RepoIndex.read(it.inputStream())
            val ext = decoded.catalog!!.toAvailable(decoded.metadata(key)).single()
            assertEquals("ar", ext.lang)
            assertEquals(source.id, ext.sources.single().id)
            assertEquals(entry.resources.apk, ext.downloadUrl)
            assertEquals(sha, ext.signingKey)
            assertEquals(entry.pkg, ext.copy(pkgName = "${ext.pkgName}-${source.id}").installPackage)
            assertFalse(ext.isNsfw)
        }
    }

    @Test
    fun entriesUseCompatibleVersionsSecureUrlsAndContentFilters() {
        val valid = entry.copy(warning = 2, sources = listOf(source, source.copy(lang = "en")))
        val catalog = RepoIndex.Catalog(listOf(
            entry.copy(api = "1.7"), entry.copy(pkg = "../unsafe"),
            entry.copy(resources = RepoIndex.Resources("http://example.org/not-secure.apk")), valid,
        ))
        val item = catalog.toAvailable(index.metadata(key)).single()
        assertTrue(item.isNsfw)
        assertEquals("all", item.lang)
    }

    @Test
    fun rejectsTruncatedBodiesAndChangedKeys() {
        assertThrows(Exception::class.java) { RepoIndex.read(gzip.take(10).toByteArray().inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { index.metadata(git) }
        assertThrows(IllegalArgumentException::class.java) { index.copy(fingerprint = "bad").metadata(key) }
    }

    private fun service(body: ByteArray, url: String): ExtensionRepoService {
        val network = mockk<NetworkHelper>()
        every { network.client } returns OkHttpClient.Builder().addInterceptor {
            assertEquals(url, it.request().url.toString())
            Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1)
                .message("OK").code(200).body(body.toResponseBody()).build()
        }.build()
        return ExtensionRepoService(network, Json { ignoreUnknownKeys = true })
    }

    @Test
    fun addSavesMetadataAndRechecksSignerOnRefresh() = runBlocking {
        val data = mockk<ExtensionRepoRepository>(relaxed = true)
        coEvery { data.getAll() } returns emptyList()
        val service = service(gzip, key)
        assertEquals(CreateExtensionRepo.Result.Success, CreateExtensionRepo(data, service).await(key))
        coVerify { data.insertRepo(key, "Examples", "EX", "https://example.org", sha) }
        assertEquals(entry, service.catalog(index.metadata(key)).entries.single())
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { service.catalog(index.metadata(key).copy(signingKeyFingerprint = "b".repeat(64))) }
        }
        Unit
    }

    @Test
    fun combinedSourceApiDrivesBothLegacyActions() = runBlocking {
        val source = CatalogAdapter(object : Source {
            override val name = "Test"
            override val id = 123L
            override val lang = "ar"
            override suspend fun getMangaUpdate(
                manga: SManga,
                chapters: List<SChapter>,
                fetchDetails: Boolean,
                fetchChapters: Boolean,
            ): SMangaUpdate {
                if (fetchDetails) manga.title = "Example"
                return SMangaUpdate(manga, if (fetchChapters) listOf(SChapter.create()) else chapters)
            }
        })
        assertEquals("Example", source.getMangaDetails(SManga.create().apply { url = "/example" }).title)
        assertEquals(1, source.getChapterList(SManga.create().apply { url = "/example" }).size)
    }

    @Test
    fun replayOperatorSuppliedCatalogIfPresent() = runBlocking {
        val path = System.getenv("ORPHEUS_REPO_FIXTURE") ?: return@runBlocking
        val service = service(File(path).readBytes(), git)
        val meta = requireNotNull(service.fetchRepoDetails(requireNotNull(RepoAddress.parse(RepoAddress.KEIYOUSHI))))
        assertEquals("Keiyoushi", meta.name)
        val catalog = service.catalog(meta)
        val extensions = catalog.toAvailable(meta)
        println("Decoded ${catalog.entries.size}, mapped ${extensions.size}, Arabic ${extensions.count { it.lang == "ar" }}")
        assertTrue(extensions.size > 100)
        assertTrue(extensions.any { it.lang == "ar" && it.pkgName.endsWith(".azora") })
        assertTrue(extensions.all { it.downloadUrl?.startsWith("https://") == true })
    }
}
