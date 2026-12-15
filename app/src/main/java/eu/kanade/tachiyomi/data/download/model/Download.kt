package eu.kanade.tachiyomi.data.download.model

import eu.kanade.tachiyomi.data.download.FailureCode
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

data class Download(
    val source: HttpSource,
    val manga: Manga,
    val chapter: Chapter,
) {
    @Volatile
    internal var failure: FailureCode? = null

    @Volatile
    internal var failedPage: Int? = null

    @Volatile
    internal var httpStatus: Int? = null

    @Volatile internal var stageBase: String? = null
    @Volatile internal var stageIdentity: String? = null
    @Volatile internal var legacyCandidate: String? = null
    internal val held = MutableStateFlow(false)
    internal val deferredUntil = MutableStateFlow(0L)
    @Volatile internal var throttleCount = 0
    @Volatile internal var retryMissingImages = false
    // Cache hints belong to this exact queue entry and never enter the persisted checkpoint.
    internal val readerImages = java.util.concurrent.ConcurrentHashMap<Int, String>()
    @Volatile internal var savedBytes = 0L
    internal val bytesInFlight = java.util.concurrent.atomic.AtomicLong()
    internal val expectedBytes = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    internal val receivedBytes = java.util.concurrent.atomic.AtomicLong()
    @Volatile
    internal var knownPageCount: Int? = null

    // Relative generated filenames only. No expiring URLs, cookies or absolute paths.
    @Volatile
    internal var savedNames: Map<Int, List<String>> = emptyMap()

    private val pageLists = MutableStateFlow<List<Page>?>(null)
    var pages: List<Page>?
        get() = pageLists.value
        set(value) {
            knownPageCount = value?.size ?: knownPageCount
            pageLists.value = value
        }

    data class SavedPages(val ready: Int, val total: Int) {
        val percent: Int get() = if (total == 0) 0 else ready * 100 / total
    }

    val savedPages: SavedPages
        get() = pages.orEmpty().let { list -> SavedPages(list.count { it.status == Page.State.Ready }, list.size) }

    val downloadedImages: Int get() = savedPages.ready

    @Transient
    private val _statusFlow = MutableStateFlow(State.NOT_DOWNLOADED)

    @Transient
    val statusFlow = _statusFlow.asStateFlow()
    var status: State
        get() = _statusFlow.value
        set(status) {
            _statusFlow.value = status
        }

    // A completed network response may still fail to save. Observe only committed pages,
    // including replacement page lists loaded after a retry.
    internal val savedProgress = pageLists.flatMapLatest { list ->
        if (list.isNullOrEmpty()) {
            flowOf(SavedPages(0, 0))
        } else {
            combine(list.map(Page::statusFlow)) { states ->
                SavedPages(states.count { it == Page.State.Ready }, states.size)
            }
        }
    }.distinctUntilChanged()

    val progressFlow = savedProgress.map { it.percent }.distinctUntilChanged()
    val progress: Int get() = savedPages.percent

    enum class State(val value: Int) {
        NOT_DOWNLOADED(0),
        QUEUE(1),
        DOWNLOADING(2),
        DOWNLOADED(3),
        ERROR(4),
    }

    companion object {
        suspend fun fromChapterId(
            chapterId: Long,
            getChapter: GetChapter = Injekt.get(),
            getManga: GetManga = Injekt.get(),
            sourceManager: SourceManager = Injekt.get(),
        ): Download? {
            val chapter = getChapter.await(chapterId) ?: return null
            val manga = getManga.await(chapter.mangaId) ?: return null
            val source = sourceManager.get(manga.source) as? HttpSource ?: return null

            return Download(source, manga, chapter)
        }
    }
}
