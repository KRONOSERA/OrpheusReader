package eu.kanade.tachiyomi.data.offline

import android.app.Application
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.Downloader
import eu.kanade.tachiyomi.data.download.VerifiedStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.data.DatabaseHandler
import tachiyomi.data.manga.MangaMapper
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.IOException

internal data class StoredChapter(val chapter: Chapter, val file: UniFile, val size: Long)
internal data class StoredTitle(
    val manga: Manga,
    val chapters: List<StoredChapter>,
    val cover: File?,
    val lastUnfinished: Long? = null,
) {
    val size = chapters.sumOf { it.size }
    val resume = chapters.firstOrNull { it.chapter.id == lastUnfinished && !it.chapter.read }
        ?: chapters.firstOrNull { !it.chapter.read && it.chapter.lastPageRead > 0 }
        ?: chapters.firstOrNull { !it.chapter.read } ?: chapters.first()
}
internal data class OfflineResult(val titles: List<StoredTitle>, val inaccessible: Boolean = false) {
    val count = titles.sumOf { it.chapters.size }
    val size = titles.sumOf { it.size }
}

/** Do not bind a legacy filename to multiple different chapter URLs. */
internal object FileMatches {
    fun match(candidates: Map<Long, List<String>>, files: Set<String>): Map<Long, String> {
        val owner = mutableMapOf<String, Long?>()
        for ((id, names) in candidates) for (name in names.distinct()) {
            if (name !in files || name.endsWith(Downloader.TMP_DIR_SUFFIX)) continue
            if (VerifiedStorage.chapterReceipt(name) in files) continue
            owner[name] = if (name in owner) null else id
        }
        return candidates.mapNotNull { (id, names) ->
            names.firstOrNull { owner[it] == id }?.let { id to it }
        }.toMap()
    }

    fun source(exact: String, backup: String?, names: Set<String>): String? {
        if (exact in names) return exact
        if (backup.isNullOrBlank() || backup.length > 240) return null
        return names.singleOrNull { it == backup || (it.startsWith("$backup (") && it.endsWith(")")) }
    }
}

/** Durable inventory from the DB and actual published documents, independent of the recent queue. */
internal class OfflineCatalog(
    private val app: Application = Injekt.get(),
    private val db: DatabaseHandler = Injekt.get(),
    private val provider: DownloadProvider = Injekt.get(),
    private val chapters: ChapterRepository = Injekt.get(),
    private val storage: StorageManager = Injekt.get(),
    private val sources: SourceManager = Injekt.get(),
    private val covers: CoverCache = Injekt.get(),
    private val history: GetHistory = Injekt.get(),
) {
    suspend fun known() = db.awaitList { mangasQueries.getAllManga(MangaMapper::mapManga) }

    suspend fun scan(
        only: Long? = null,
        external: ExternalFolder? = null,
        preview: List<Manga>? = null,
        previewChapters: Map<Long, List<Chapter>> = emptyMap(),
        linkedOnly: Boolean = false,
    ): OfflineResult = withContext(Dispatchers.IO) {
        sources.isInitialized.first { it }
        val titles = preview ?: known()
        val matches = mutableMapOf<Long, MutableMap<Long, StoredChapter>>()
        val rows = mutableMapOf<Long, List<Chapter>>()
        var inaccessible = false

        suspend fun collect(root: UniFile, link: ExternalFolder?) {
            val dirs = root.children()
            val children = if (link != null) dirs["downloads"]?.takeIf { it.isDirectory }?.children() ?: dirs else dirs
            // Resolve collisions for the selected title without enumerating unrelated source trees.
            val wanted = only?.let { id -> titles.firstOrNull { it.id == id } }
            val wantedName = wanted?.let { provider.getMangaDirName(it.title) }
            val subset = if (wantedName == null) titles else titles.filter { provider.getMangaDirName(it.title) == wantedName }
            val sourceNames = subset.map { it.source }.distinct().associateWith { id ->
                val exact = provider.getSourceDirName(sources.getOrStub(id))
                FileMatches.source(exact, link?.sources?.get(id), children.keys)
            }
            val folders = subset.groupBy { sourceNames[it.source] to provider.getMangaDirName(it.title) }
            val indexes = mutableMapOf<String, Map<String, UniFile>>()
            for ((key, candidates) in folders) {
                currentCoroutineContext().ensureActive()
                val source = key.first ?: continue
                val manga = candidates.singleOrNull() ?: continue
                if (only != null && manga.id != only) continue
                try {
                    val sourceDir = children[source]?.takeIf { it.isDirectory } ?: continue
                    val index = indexes.getOrPut(source) { sourceDir.children() }
                    val directory = index[key.second]?.takeIf { it.isDirectory } ?: continue
                    val files = directory.children()
                    val records = rows.getOrPut(manga.id) {
                        previewChapters[manga.id] ?: chapters.getChapterByMangaId(manga.id, false)
                    }
                    val names = records.associate { row ->
                        row.id to provider.getValidChapterDirNames(row.name, row.scanlator, row.url)
                    }
                    val chosen = FileMatches.match(names, files.keys)
                    val found = matches.getOrPut(manga.id) { mutableMapOf() }
                    for (row in records) {
                        currentCoroutineContext().ensureActive()
                        if (row.id in found) continue
                        val name = chosen[row.id] ?: continue
                        val file = files.getValue(name)
                        try {
                            val bytes = when {
                                name.endsWith(".cbz") && file.isFile -> file.length()
                                // When opening a book, its reader validates pages on demand.
                                // Skip a second full size scan of every sibling image folder.
                                only != null && file.isDirectory -> null
                                file.isDirectory -> file.children().values.filter {
                                    it.isFile && ImageUtil.isImage(it.name) { it.openInputStream() }
                                }.sumOf { it.length() }
                                else -> 0L
                            }
                            if (bytes == null || bytes > 0) found[row.id] = StoredChapter(row, file, bytes ?: 0L)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // A single unreadable document must not hide its accessible siblings.
                            inaccessible = true
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    inaccessible = true
                }
            }
        }

        suspend fun readRoot(link: ExternalFolder?) {
            try {
                val root = if (link == null) storage.getDownloadsDirectory() else UniFile.fromUri(app, link.uri)
                collect(root ?: throw IOException("Unavailable folder"), link)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                inaccessible = true
            }
        }
        if (!linkedOnly) readRoot(null)
        val linked = if (linkedOnly) external else OfflineLink(app).read()
        if (linked != null) readRoot(linked)
        val results = titles.mapNotNull { manga ->
            val found = matches[manga.id]?.values?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val sort = getChapterSort(manga, sortDescending = false)
            val cover = if (linkedOnly || only != null) null else {
                covers.getCustomCoverFile(manga.id).takeIf { it.isFile }
                    ?: covers.getCoverFile(manga.thumbnailUrl)?.takeIf { it.isFile }
            }
            val candidates = found.mapNotNull { if (it.chapter.read) null else it.chapter.id }.toSet()
            val last = if (only == null && !linkedOnly && candidates.size > 1) {
                history.await(manga.id)
                    .filter { it.chapterId in candidates && (it.readAt?.time ?: 0L) > 0L }
                    .maxByOrNull { it.readAt?.time ?: 0L }?.chapterId
            } else null
            StoredTitle(manga, found.sortedWith { a, b -> sort(a.chapter, b.chapter) }, cover, last)
        }
        OfflineResult(results, inaccessible)
    }

    private fun UniFile.children(): Map<String, UniFile> {
        val files = listFiles() ?: throw IOException("Cannot list folder")
        return files.groupBy { it.name }.mapNotNull { (name, group) ->
            if (name == null || group.size != 1) null else name to group.first()
        }.toMap()
    }
}
