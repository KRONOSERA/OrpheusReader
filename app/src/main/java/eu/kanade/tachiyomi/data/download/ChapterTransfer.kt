package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.withPageRevalidation
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** The caller loads the reader list by this manga and chapter, never by title alone. */
internal fun readerImageUrl(pages: List<Page>, count: Int, index: Int): String? {
    if (pages.size != count) return null
    val page = pages.getOrNull(index)?.takeIf { it.index == index } ?: return null
    return page.imageUrl?.takeIf { it.isNotBlank() }
}

internal class SavedPagesUnavailable : IOException("Unable to reopen saved pages")
internal class PageRequestFailure(cause: Exception) : IOException(cause)
internal class NoChapterPages : IOException("Empty page list")

/**
 * One transfer owns the files returned by its writers. A provider's directory listing
 * can lag behind a successful rename, so never use a second listing to schedule work.
 */
internal class ChapterTransfer(
    private val download: Download,
    private val parallelism: Int,
    private val pageList: suspend () -> List<Page>,
    private val fetch: suspend (Page, Int) -> List<UniFile>,
    private val checkpoint: () -> Unit,
    private val progress: () -> Unit,
    private val cachedPage: suspend (Page, Int) -> List<UniFile>? = { _, _ -> null },
    private val retryDelay: suspend () -> Unit = { delay(2_000) },
) {
    private val saved = mutableMapOf<Int, List<UniFile>>()
    private val lock = Mutex()

    suspend fun run(existing: Map<Int, List<UniFile>>): List<UniFile> {
        val manualRepair = download.retryMissingImages
        download.retryMissingImages = false
        saved.putAll(existing)
        download.expectedBytes.clear()
        download.savedBytes = existing.entries.sumOf { (number, files) ->
            files.sumOf { it.length().coerceAtLeast(0L) }.also { if (it > 0L) download.expectedBytes[number] = it }
        }
        if (!saved.keys.containsAll(download.savedNames.keys)) throw SavedPagesUnavailable()
        val expected = download.knownPageCount
        if (expected != null && saved.keys.any { it !in 1..expected }) throw SavedPagesUnavailable()
        if (expected != null && saved.size > download.savedNames.size) {
            download.savedNames = saved.mapValues { names(it.value) }
            checkpoint()
        }
        if (expected != null && ChapterFiles.restore(download, saved.keys)) {
            progress()
            return ordered(expected)
        }
        if (expected != null) {
            progress()
            // The reader may already hold the missing image under an earlier signed URL.
            // Check the same chapter and page count before requesting a fresh page list.
            recoverCached(download.pages.orEmpty(), expected)
            if (saved.size == expected) return ordered(expected)
        }
        val remote = if (manualRepair) withPageRevalidation { pageList() } else pageList()
        currentCoroutineContext().ensureActive()
        if (remote.isEmpty()) throw NoChapterPages()
        val count = remote.size
        if (saved.isNotEmpty() && (expected != null && expected != count || saved.keys.any { it !in 1..count })) {
            throw SavedPagesUnavailable()
        }
        download.pages = ChapterFiles.pages(count, saved.keys, remote)
        download.savedNames = saved.mapValues { names(it.value) }
        checkpoint()
        if (expected != count) progress()

        val pending = download.pages.orEmpty().filter { it.number !in saved }
        if (manualRepair) {
            // A user retry already fetched a revalidated list. Probe each missing image once.
            withPageRevalidation { request(pending, count, 1) }
        } else {
            request(pending, count, parallelism)
        }
        var missing = pending.filterNot { it.number in saved }
        if (missing.isEmpty()) return ordered(count)

        // A live reader may have delivered an image while another page was downloading.
        // Probe only failed slots. Never turn a storage error or 429 into another request.
        missing.firstOrNull { failure(it) !is PageRequestFailure || failure(it).rateLimit() != null }?.let { fail(it) }
        val notFound = missing.filter { failure(it).httpError()?.code == 404 }
        recoverCached(notFound, count)
        missing = missing.filterNot { it.number in saved }
        if (missing.isEmpty()) return ordered(count)
        val limit = if (missing.all { it in notFound }) MAX_IMAGE_REPAIR else MAX_REFRESH
        if (manualRepair || missing.size > limit || missing.size == count) fail(missing.first())

        retryDelay()
        val retry = withPageRevalidation {
            recoverCached(missing.filter { it in notFound }, count)
            val remaining = missing.filterNot { it.number in saved }
            if (remaining.isEmpty()) return@withPageRevalidation emptyList<Page>()
            val fresh = pageList()
            checkRefreshedOrder(remote, fresh)
            val updated = download.pages.orEmpty().toMutableList()
            val retryPages = remaining.map { page ->
                val source = fresh[page.index]
                Page(page.index, source.url, source.imageUrl, source.uri).also { updated[it.index] = it }
            }
            download.pages = updated
            request(retryPages, count, 1)
            retryPages
        }
        recoverCached(retry.filter { it.number !in saved && failure(it).httpError()?.code == 404 }, count)
        retry.firstOrNull { it.number !in saved }?.let { fail(it) }
        return ordered(count)
    }

    private suspend fun recoverCached(pages: List<Page>, count: Int) {
        for (page in pages) {
            if (page.number in saved) continue
            currentCoroutineContext().ensureActive()
            val files = try {
                cachedPage(page, count)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                download.failedPage = page.number
                throw e
            } ?: continue
            record(page, files)
        }
    }

    private suspend fun request(pages: List<Page>, count: Int, limit: Int) = coroutineScope {
        val cursor = AtomicInteger()
        // Stop both passes on storage failures or throttling. Sibling transfers already
        // writing a page must finish their checkpoints before we report the failure.
        val stopped = AtomicReference<Page?>(null)
        List(minOf(limit.coerceAtLeast(1), pages.size)) {
            launch {
                while (stopped.get() == null) {
                    currentCoroutineContext().ensureActive()
                    val page = pages.getOrNull(cursor.getAndIncrement()) ?: break
                    val files = try {
                        fetch(page, count)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        currentCoroutineContext().ensureActive()
                        page.status = Page.State.Error(e)
                        if (e !is PageRequestFailure || e.rateLimit() != null) {
                            stopped.compareAndSet(null, page)
                        }
                        continue
                    }
                    record(page, files)
                }
            }
        }.forEach { it.join() }
        stopped.get()?.let { fail(it) }
        Unit
    }

    private suspend fun record(page: Page, files: List<UniFile>) {
        val committed = names(files)
        val size = files.sumOf { it.length().coerceAtLeast(0L) }
        lock.withLock {
            saved[page.number] = files
            download.readerImages.remove(page.number)
            download.savedBytes += size
            if (size > 0) download.expectedBytes[page.number] = size
            download.savedNames = download.savedNames + (page.number to committed)
            checkpoint()
            page.progress = 100
            page.status = Page.State.Ready
            progress()
        }
    }

    private fun fail(page: Page): Nothing {
        download.failedPage = page.number
        val error = failure(page)
        val cause = if (error is PageRequestFailure) error.cause ?: error else error
        download.httpStatus = cause.httpError()?.code
        throw cause.httpError() ?: cause
    }

    private fun names(files: List<UniFile>): List<String> {
        if (files.isEmpty()) throw SavedPagesUnavailable()
        return files.map { it.name ?: throw SavedPagesUnavailable() }
    }

    private fun ordered(count: Int) = (1..count).flatMap { saved[it] ?: throw SavedPagesUnavailable() }

    private fun failure(page: Page) = (page.status as? Page.State.Error)?.error ?: IOException("Page unavailable")

    private companion object {
        const val MAX_REFRESH = 3
        const val MAX_IMAGE_REPAIR = 8
    }
}
