package eu.kanade.tachiyomi.data.download

import android.content.Context
import androidx.core.content.edit
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * This class is used to persist active downloads across application restarts.
 */
class DownloadStore(
    context: Context,
    private val sourceManager: SourceManager = Injekt.get(),
    private val json: Json = Injekt.get(),
    private val getManga: GetManga = Injekt.get(),
    private val getChapter: GetChapter = Injekt.get(),
) {

    /**
     * Preference file where active downloads are stored.
     */
    private val preferences = context.getSharedPreferences("active_downloads", Context.MODE_PRIVATE)

    /**
     * Counter used to keep the queue order.
     */
    private var counter: Int? = null

    /**
     * Adds a list of downloads to the store.
     *
     * @param downloads the list of downloads to add.
     */
    @Synchronized
    fun addAll(downloads: List<Download>) {
        preferences.edit {
            downloads.forEach { putString(getKey(it), serialize(it)) }
        }
    }

    /**
     * Removes a download from the store.
     *
     * @param download the download to remove.
     */
    @Synchronized
    fun remove(download: Download) {
        preferences.edit {
            remove(getKey(download))
        }
    }

    /**
     * Removes a list of downloads from the store.
     *
     * @param downloads the download to remove.
     */
    @Synchronized
    fun removeAll(downloads: List<Download>) {
        preferences.edit {
            downloads.forEach { remove(getKey(it)) }
        }
    }

    /**
     * Removes all the downloads from the store.
     */
    @Synchronized
    fun clear() {
        preferences.edit {
            clear()
        }
    }

    /** Save the reason, expected count and committed filenames. Do not resurrect a cancelled chapter or move it in the queue. */
    @Synchronized
    internal fun updateCheckpoint(downloads: List<Download>) {
        preferences.edit {
            for (download in downloads) {
                val key = getKey(download)
                val old = preferences.getString(key, null)?.let(::deserialize) ?: continue
                val updated = old.copy(
                    failure = download.failure?.name,
                    pageCount = download.knownPageCount,
                    savedNames = download.savedNames,
                    failedPage = download.failedPage,
                    httpStatus = download.httpStatus,
                    stageBase = download.stageBase,
                    stageIdentity = download.stageIdentity,
                    held = download.held.value,
                    throttleCount = download.throttleCount,
                )
                putString(key, json.encodeToString(updated))
            }
        }
    }

    private fun getKey(download: Download): String {
        return download.chapter.id.toString()
    }

    /**
     * Returns the list of downloads to restore. It should be called in a background thread.
     */
    private fun savedRows() = preferences.all.values.mapNotNull { value ->
        (value as? String)?.let(::deserialize)
    }

    suspend fun restore(): List<Download> {
        val objs = savedRows().sortedBy { it.order }

        val downloads = mutableListOf<Download>()
        if (objs.isNotEmpty()) {
            val cachedManga = mutableMapOf<Long, Manga?>()
            for ((mangaId, chapterId, _, reason, count, saved, pageNumber, http, stage, identity, held, strikes) in objs) {
                val manga = cachedManga.getOrPut(mangaId) {
                    getManga.await(mangaId)
                } ?: continue
                val source = sourceManager.get(manga.source) as? HttpSource ?: continue
                val chapter = getChapter.await(chapterId) ?: continue
                downloads.add(Download(source, manga, chapter).apply {
                    failure = FailureCode.restore(reason)
                    knownPageCount = count?.takeIf { it > 0 }
                    savedNames = saved
                    stageBase = stage
                    stageIdentity = identity
                    this.held.value = held
                    throttleCount = strikes.coerceIn(0, 3)
                    failedPage = pageNumber?.takeIf { it in 1..(knownPageCount ?: 0) }
                    httpStatus = http?.takeIf { it in 100..599 }
                })
            }
        }

        // A temporarily unavailable extension must not erase its saved queue entries.
        return downloads
    }

    /**
     * Converts a download to a string.
     *
     * @param download the download to serialize.
     */
    private fun serialize(download: Download): String {
        val next = counter ?: ((savedRows().maxOfOrNull { it.order } ?: -1) + 1)
        counter = next + 1
        val obj = DownloadObject(
            download.manga.id,
            download.chapter.id,
            next,
            download.failure?.name,
            download.knownPageCount,
            download.savedNames,
            download.failedPage,
            download.httpStatus,
            download.stageBase,
            download.stageIdentity,
            download.held.value,
            download.throttleCount,
        )
        return json.encodeToString(obj)
    }

    /**
     * Restore a download from a string.
     *
     * @param string the download as string.
     */
    private fun deserialize(string: String): DownloadObject? {
        return try {
            json.decodeFromString<DownloadObject>(string)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Class used for download serialization
 *
 * @param mangaId the id of the manga.
 * @param chapterId the id of the chapter.
 * @param order the order of the download in the queue.
 */
@Serializable
internal data class DownloadObject(
    val mangaId: Long,
    val chapterId: Long,
    val order: Int,
    val failure: String? = null,
    val pageCount: Int? = null,
    val savedNames: Map<Int, List<String>> = emptyMap(),
    val failedPage: Int? = null,
    val httpStatus: Int? = null,
    val stageBase: String? = null,
    val stageIdentity: String? = null,
    val held: Boolean = false,
    val throttleCount: Int = 0,
)
