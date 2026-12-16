package eu.kanade.tachiyomi.data.offline

import android.app.Application
import android.content.res.Resources
import android.util.DisplayMetrics
import io.mockk.coEvery
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.model.History
import java.util.Date
import android.content.SharedPreferences
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.VerifiedStorage
import eu.kanade.tachiyomi.source.Source
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import java.io.File

/** No device, HTTP client or writable storage. A strict mock fails on unexpected writes. */
class OfflineStorageTest {
    private val title = Manga.create().copy(id = 7L, source = 88L, title = "Story")
    private val records = (1..4).map { index ->
        Chapter.create().copy(id = index.toLong(), mangaId = title.id, url = "/$index", name = "part$index",
            lastPageRead = if (index == 2) 4L else 0L, sourceOrder = (5 - index).toLong())
    }

    private fun file(label: String, bytes: Long) = mockk<UniFile> {
        every { name } returns label
        every { isDirectory } returns false
        every { isFile } returns true
        every { length() } returns bytes
    }

    private fun dir(label: String, vararg files: UniFile) = mockk<UniFile> {
        every { name } returns label
        every { isDirectory } returns true
        every { isFile } returns false
        every { listFiles() } returns arrayOf(*files)
    }

    private fun catalog(root: UniFile, events: List<History> = emptyList()): OfflineCatalog {
        val settings = mockk<SharedPreferences> { every { getString("tree", null) } returns null }
        val app = mockk<Application> {
            every { getSharedPreferences(any(), any()) } returns settings
            every { contentResolver } returns mockk()
        }
        val source = mockk<Source>()
        val sources = mockk<SourceManager> {
            every { isInitialized } returns MutableStateFlow(true)
            every { getOrStub(88) } returns source
        }
        val storage = mockk<StorageManager> { every { getDownloadsDirectory() } returns root }
        val provider = mockk<DownloadProvider> {
            every { getSourceDirName(source) } returns "Books (AR)"
            every { getMangaDirName("Story") } returns "Story"
            every { getValidChapterDirNames(any(), any(), any()) } answers {
                val name = firstArg<String>()
                listOf(name, "$name.cbz")
            }
        }
        val covers = mockk<CoverCache> {
            every { getCustomCoverFile(7L) } returns File("no-custom-cover.jpg")
            every { getCoverFile(any()) } returns null
        }
        val history = mockk<GetHistory> { coEvery { await(7L) } returns events }
        return OfflineCatalog(app, mockk(), provider, mockk(), storage, sources, covers, history)
    }

    @Test
    fun rescanCountsBothFormatsIgnoresPartialFilesAndResumes() = runBlocking {
        val book = dir("Story", file("part1.cbz", 45), dir("part2", file("1.jpg", 22), file("2.jpg", 33)),
            file("part3.cbz", 700), file(VerifiedStorage.chapterReceipt("part3.cbz"), 32), file("part4_tmp", 56))
        val root = dir("downloads", dir("Books (AR)", book))
        val service = catalog(root)
        val metrics = mockk<DisplayMetrics>(relaxed = true)
        val resources = mockk<Resources> { every { displayMetrics } returns metrics }
        mockkStatic(Resources::class)
        val inventory = try {
            every { Resources.getSystem() } returns resources
            service.scan(preview = listOf(title), previewChapters = mapOf(title.id to records))
        } finally {
            unmockkStatic(Resources::class)
        }
        assertFalse(inventory.inaccessible)
        assertEquals(2, inventory.count)
        assertEquals(100L, inventory.size)
        assertEquals(2L, inventory.titles.single().resume.chapter.id)
        val refreshed = service.scan(preview = listOf(title), previewChapters = mapOf(title.id to records))
        assertEquals(2, refreshed.count)
        verify(exactly = 2) { book.listFiles() }
    }

    @Test
    fun providerAccessDeniedIsDifferentFromAnEmptyShelf() = runBlocking {
        val unavailable = mockk<UniFile> { every { listFiles() } throws SecurityException("lost grant") }
        assertTrue(catalog(unavailable).scan(preview = listOf(title)).inaccessible)
        val empty = catalog(dir("downloads")).scan(preview = listOf(title))
        assertFalse(empty.inaccessible)
        assertTrue(empty.titles.isEmpty())
    }

    @Test
    fun aBrokenArchiveDoesNotHideOtherChaptersAndHistoryWins() = runBlocking {
        val broken = file("part1.cbz", 999)
        every { broken.length() } throws SecurityException("lost access to this document")
        val root = dir("downloads", dir("Books (AR)", dir("Story", broken, file("part2.cbz", 22), file("part3.cbz", 30))))
        val service = catalog(root, listOf(History.create().copy(chapterId = 3, readAt = Date(400))))
        val inventory = service.scan(preview = listOf(title), previewChapters = mapOf(title.id to records))
        assertTrue(inventory.inaccessible)
        assertEquals(52L, inventory.size)
        assertEquals(3L, inventory.titles.single().resume.chapter.id)
    }

    @Test
    fun ambiguousTitleFolderDoesNotBindToEitherEdition() = runBlocking {
        val book = dir("Story", file("part1.cbz", 45))
        val root = dir("downloads", dir("Books (AR)", book))
        val service = catalog(root)
        val inventory = service.scan(preview = listOf(title, title.copy(id = 8, url = "/other")),
            previewChapters = mapOf(title.id to records))
        assertTrue(inventory.titles.isEmpty())
        verify(exactly = 0) { book.listFiles() }
    }
}
