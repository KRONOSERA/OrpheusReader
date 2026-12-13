package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private class PendingUpdate {
    val mutex = Mutex()
    var users = 0
}

private val pendingUpdates = mutableMapOf<Pair<Long, String>, PendingUpdate>()

/**
 * API 1.6 permits one active update per title. A screen refresh and a background
 * scan can overlap. Count waiters too so cancellation never releases a live lock.
 */
suspend fun Source.requestMangaUpdate(
    manga: SManga,
    chapters: List<SChapter>,
    fetchDetails: Boolean,
    fetchChapters: Boolean,
): SMangaUpdate {
    require(fetchDetails || fetchChapters)
    val key = id to manga.url
    val slot = synchronized(pendingUpdates) {
        pendingUpdates.getOrPut(key) { PendingUpdate() }.also { it.users++ }
    }
    try {
        return slot.mutex.withLock {
            getMangaUpdate(manga, chapters, fetchDetails, fetchChapters)
        }
    } finally {
        synchronized(pendingUpdates) {
            if (--slot.users == 0) pendingUpdates.remove(key)
        }
    }
}
