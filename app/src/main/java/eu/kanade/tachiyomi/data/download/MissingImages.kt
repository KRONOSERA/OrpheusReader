package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.Page

internal fun Throwable.httpError(): HttpException? =
    generateSequence(this) { it.cause }.take(6).filterIsInstance<HttpException>().firstOrNull()

internal val Download.imageNotFound: Boolean
    get() = httpStatus == 404 && failedPage != null && failure == FailureCode.HTTP

internal fun Download.pendingNumbers(limit: Int = Int.MAX_VALUE): List<Int> {
    val count = knownPageCount ?: return emptyList()
    val committed = savedNames
    return (1..count).asSequence().filterNot { it in committed }.take(limit).toList()
}

internal fun Download.canRepairImages(): Boolean =
    status == Download.State.ERROR && imageNotFound && !held.value && pendingNumbers(1).isNotEmpty()

/** Leave other queued chapters untouched when the user runs a repair on an idle queue. */
internal fun repairCandidates(queue: List<Download>): List<Download> =
    queue.filter { it.canRepairImages() }

/** The number is one-based in the downloader and zero-based in the reader. */
internal fun Download.acceptReaderImage(
    sourceId: Long,
    mangaId: Long,
    chapterId: Long,
    chapterUrl: String,
    count: Int,
    index: Int,
    imageUrl: String,
): Boolean {
    if (sourceId != manga.source || mangaId != manga.id || chapterId != chapter.id ||
        chapterUrl != chapter.url || knownPageCount != count || index !in 0 until count ||
        imageUrl.isBlank() || index + 1 in savedNames
    ) return false
    return readerImages.put(index + 1, imageUrl) != imageUrl
}

/**
 * Avoid silently shifting a saved chapter if the refreshed list has moved known images.
 * Rotated signed links may all change. Shared/duplicate URLs cannot identify an index.
 */
internal fun checkRefreshedOrder(previous: List<Page>, refreshed: List<Page>) {
    if (previous.size != refreshed.size) throw SavedPagesUnavailable()
    fun positions(pages: List<Page>): Map<String, Int> {
        val indices = mutableMapOf<String, Int>()
        pages.forEachIndexed { index, page ->
            val key = page.imageUrl?.takeIf { it.isNotBlank() } ?: page.url.takeIf { it.isNotBlank() }
            if (key != null && indices.put(key, index) != null) indices[key] = -1
        }
        return indices
    }
    val old = positions(previous)
    positions(refreshed).forEach { (key, index) ->
        val original = old[key]
        if (index >= 0 && original != null && original >= 0 && original != index) {
            throw SavedPagesUnavailable()
        }
    }
}
