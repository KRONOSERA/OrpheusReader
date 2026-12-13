package eu.kanade.tachiyomi.data.sync

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.tachiyomi.ui.reader.ReadingJournal
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.io.IOException

class ReadingSyncServiceTest {
    private val context = mockk<Context>()
    private val folder = mockk<SyncFolder>()
    private val tree = mockk<Uri>()
    private val privacy = mockk<GetIncognitoState>()
    private val chapters = mockk<ChapterRepository>()
    private val favorites = mockk<GetFavorites>()
    private val manager = mockk<SourceManager>()
    private val service = ReadingSyncService(context, favorites, chapters, privacy, manager) { folder }
    private val password = "example test secret".toCharArray()
    private val key = ReadingJournal.chapterKey(1, "/series", "/chapter")
    private val local = Chapter.create().copy(id = 13, url = "/chapter", bookmark = true)
    private val remote = SyncEntry(key, page = 25, read = true)

    init {
        val identity = mockk<SharedPreferences>()
        val pages = mockk<SharedPreferences>()
        every { context.getSharedPreferences("orpheus_sync_identity", 0) } returns identity
        every { identity.getString("id", null) } returns "a".repeat(32)
        every { context.getSharedPreferences("orpheus_saved_pages", 0) } returns pages
        every { pages.all } returns emptyMap<String, Any>()
        every { privacy.await(null) } returns false
        every { privacy.await(1L) } returns false
        every { privacy.await(2L) } returns true
        every { manager.isInitialized } returns MutableStateFlow(true)
        every { manager.get(any()) } returns mockk()
        val manga = Manga.create().copy(id = 7, source = 1, url = "/series")
        coEvery { favorites.await() } returns listOf(manga, manga.copy(id = 8, source = 2))
        coEvery { chapters.getChapterByMangaId(7) } returns listOf(local)
    }

    private fun preparePeer() {
        val device = "b".repeat(32)
        val file = SyncFile("orpheus-" + device + "-1797200000000.bin", device, 1797200000000, mockk())
        val bytes = SyncCipher.seal(SyncPayload(entries = listOf(remote)), password, file.name)
        every { folder.latest() } returns listOf(file)
        every { folder.read(file.uri) } returns bytes
    }

    @Test
    fun syncPublishesMergedProgressAndSkipsPrivateSources() {
        preparePeer()
        var output: SyncPayload? = null
        every { folder.publish(any(), any()) } answers {
            output = SyncCipher.open(secondArg(), password, firstArg())
        }
        val updates = listOf(ChapterUpdate(id = 13, lastPageRead = 25, read = true))
        coEvery { chapters.updateAll(updates) } returns Unit
        val result = runBlocking { service.synchronize(tree, password) }
        assertEquals(SyncReport(1, 0, true), result)
        assertEquals(listOf(remote.copy(bookmarked = true)), output?.entries)
        coVerify(exactly = 1) { chapters.updateAll(updates) }
        coVerify(exactly = 0) { chapters.getChapterByMangaId(8) }
    }

    @Test
    fun failedWriteLeavesLocalProgressAlone() {
        preparePeer()
        every { folder.publish(any(), any()) } throws IOException()
        assertThrows(IOException::class.java) { runBlocking { service.synchronize(tree, password) } }
        coVerify(exactly = 0) { chapters.updateAll(any()) }
    }

    @Test
    fun privateModeBlocksAccessBeforeFolderListing() {
        every { privacy.await(null) } returns true
        assertThrows(PrivateSession::class.java) { runBlocking { service.synchronize(tree, password) } }
        verify(exactly = 0) { folder.latest() }
        coVerify(exactly = 0) { favorites.await() }
    }
}
