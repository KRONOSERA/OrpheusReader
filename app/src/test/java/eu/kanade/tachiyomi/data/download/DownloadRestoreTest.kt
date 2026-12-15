package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.content.SharedPreferences
import eu.kanade.tachiyomi.source.online.HttpSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

class DownloadRestoreTest {
    @Test
    fun missingSourceDoesNotEraseQueueAndCanReturn() = runBlocking {
        val context = mockk<Context>()
        val storage = mockk<SharedPreferences>()
        every { context.getSharedPreferences("active_downloads", 0) } returns storage
        every { storage.all } returns mutableMapOf(
            "11" to """{"mangaId":1,"chapterId":11,"order":4}""",
            "22" to """{"mangaId":2,"chapterId":22,"order":1,"failure":"HTTP","failedPage":6,"httpStatus":503,"pageCount":15,"savedNames":{"1":["001.jpg"]}}""",
            "33" to "malformed",
        )
        val manga = mockk<GetManga>()
        val chapter = mockk<GetChapter>()
        coEvery { manga.await(any()) } answers {
            val id = firstArg<Long>()
            Manga.create().copy(id = id, source = id)
        }
        coEvery { chapter.await(any()) } answers { Chapter.create().copy(id = firstArg()) }
        val source = mockk<HttpSource>()
        val manager = mockk<SourceManager>()
        every { manager.get(1) } returns source
        every { manager.get(2) } returns null
        val store = DownloadStore(context, manager, Json, manga, chapter)
        assertEquals(listOf(11L), store.restore().map { it.chapter.id })
        every { manager.get(2) } returns source
        val recovered = store.restore()
        assertEquals(listOf(22L, 11L), recovered.map { it.chapter.id })
        assertEquals(FailureCode.HTTP, recovered.first().failure)
        assertEquals(6, recovered.first().failedPage)
        assertEquals(503, recovered.first().httpStatus)
        assertEquals(null, recovered.last().failedPage)
        assertEquals(null, recovered.last().httpStatus)
        assertEquals(15, recovered.first().knownPageCount)
        assertEquals(mapOf(1 to listOf("001.jpg")), recovered.first().savedNames)
        assertEquals(emptyMap<Int, List<String>>(), recovered.last().savedNames)
        verify(exactly = 0) { storage.edit() }
    }
}
