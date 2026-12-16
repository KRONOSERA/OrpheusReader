package eu.kanade.tachiyomi.ui.home

import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.tachiyomi.data.download.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEmpty
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal data class ReadingShelf(
    val last: HistoryWithRelations? = null,
    val resumeId: Long? = null,
    val recent: List<LibraryManga> = emptyList(),
    val added: List<LibraryManga> = emptyList(),
    val updated: List<LibraryManga> = emptyList(),
    val suggestions: List<LibraryManga> = emptyList(),
    val failed: Boolean = false,
)

internal class ReadingShelfModel(
    private val library: GetLibraryManga = Injekt.get(),
    private val history: GetHistory = Injekt.get(),
    private val next: GetNextChapters = Injekt.get(),
    private val downloads: DownloadManager = Injekt.get(),
    private val preferences: BasePreferences = Injekt.get(),
    private val privacy: GetIncognitoState = Injekt.get(),
) {
    fun observe(offline: Boolean): Flow<ReadingShelf> {
        val recent = preferences.incognitoMode.changes().flatMapLatest { incognito ->
            if (incognito || offline) flowOf(emptyList()) else history.subscribe("").map { rows ->
                rows.asSequence().filterNot { privacy.await(it.coverData.sourceId) }.distinctBy { it.mangaId }.take(5).toList()
            }
        }
        return combine(
            library.subscribe().onEmpty { error("Library unavailable") },
            recent.distinctUntilChanged(),
            downloads.queueState.map { it.size }.distinctUntilChanged(),
        ) { entries, latest, _ ->
            val permitted = mutableMapOf<Long, Boolean>()
            val visible = entries.distinctBy { it.id }.filter {
                permitted.getOrPut(it.manga.source) { !privacy.await(it.manga.source) } &&
                    (!offline || it.manga.isLocal() || downloads.getDownloadCount(it.manga) > 0)
            }
            val last = latest.firstOrNull()
            val resumeId = last?.let { next.await(it.mangaId, it.chapterId, onlyUnread = false).firstOrNull()?.id }
            buildShelf(visible, last, resumeId, latest.map { it.mangaId })
        }.flowOn(Dispatchers.IO).catch { emit(ReadingShelf(failed = true)) }
    }
}

internal fun buildShelf(
    entries: List<LibraryManga>,
    last: HistoryWithRelations?,
    resumeId: Long?,
    recentlyRead: List<Long> = listOfNotNull(last?.mangaId),
): ReadingShelf {
    val byId = entries.associateBy { it.id }
    val recent = recentlyRead.distinct().take(5)
    val weights = mutableMapOf<String, Int>()
    recent.forEachIndexed { index, id ->
        byId[id]?.manga?.genre.orEmpty().map(::titleKey).filter(String::isNotBlank).distinct().forEach { tag ->
            weights[tag] = (weights[tag] ?: 0) + (5 - index)
        }
    }
    val suggestions = if (weights.isEmpty()) emptyList() else entries.asSequence()
        .filter { it.id !in recent && it.lastRead == 0L && it.readCount == 0L && it.unreadCount > 0 }
        .map { entry -> entry to entry.manga.genre.orEmpty().map(::titleKey).distinct().sumOf { weights[it] ?: 0 } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .distinctBy { titleKey(it.first.manga.title).ifEmpty { "#${it.first.id}" } }
        .take(10)
        .map { it.first }
        .toList()
    return ReadingShelf(
        last = last,
        resumeId = resumeId,
        recent = if (recent.isNotEmpty()) recent.mapNotNull { byId[it] }
            else entries.filter { it.lastRead > 0 }.sortedByDescending { it.lastRead }.take(10),
        added = entries.sortedByDescending { it.manga.dateAdded }.take(20),
        updated = entries.filter { it.unreadCount > 0 && it.chapterFetchedAt > it.manga.dateAdded }
            .sortedByDescending { it.chapterFetchedAt }.take(20),
        suggestions = suggestions,
    )
}
