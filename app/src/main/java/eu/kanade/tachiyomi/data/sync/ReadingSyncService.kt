package eu.kanade.tachiyomi.data.sync

import android.content.Context
import android.net.Uri
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.tachiyomi.data.backup.models.SavedPages
import eu.kanade.tachiyomi.ui.reader.ReadingJournal
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.UUID

internal class PrivateSession : Exception()
internal class InvalidSnapshot : Exception()

internal class ReadingSyncService(
    private val context: Context,
    private val favorites: GetFavorites = Injekt.get(),
    private val chapters: ChapterRepository = Injekt.get(),
    private val privacy: GetIncognitoState = Injekt.get(),
    private val manager: SourceManager = Injekt.get(),
    private val openFolder: (Uri) -> SyncFolder = { SyncFolder(context.contentResolver, it) },
) {
    private fun deviceId(): String {
        val prefs = context.getSharedPreferences("orpheus_sync_identity", Context.MODE_PRIVATE)
        return prefs.getString("id", null) ?: UUID.randomUUID().toString().replace("-", "").also {
            check(prefs.edit().putString("id", it).commit())
        }
    }

    suspend fun synchronize(tree: Uri, password: CharArray): SyncReport = lock.withLock {
        if (privacy.await(null)) throw PrivateSession()
        manager.isInitialized.first { it }
        val folder = openFolder(tree)
        val device = deviceId()
        val snapshots = folder.latest()
        val mine = snapshots.find { it.device == device }
        check(mine != null || snapshots.size < 16)
        val saved = ReadingJournal.allMarks(context).associate { it.key to it.pages }
        val local = hashMapOf<String, SyncEntry>()
        val references = hashMapOf<String, Chapter>()
        val sources = mutableSetOf<Long>()
        for (manga in favorites.await()) {
            currentCoroutineContext().ensureActive()
            if (manager.get(manga.source) == null || privacy.await(manga.source)) continue
            sources.add(manga.source)
            for (chapter in chapters.getChapterByMangaId(manga.id)) {
                val key = ReadingJournal.chapterKey(manga.source, manga.url, chapter.url)
                references[key] = chapter
                local[key] = SyncEntry(
                    key, chapter.lastPageRead.coerceAtLeast(0), chapter.read, chapter.bookmark, saved[key].orEmpty(),
                )
            }
        }

        var own: SyncPayload? = null
        var bytesRead = 0L
        val coroutine = currentCoroutineContext()
        val peers = snapshots.asSequence().mapNotNull { file ->
            coroutine.ensureActive()
            val data = folder.read(file.uri)
            bytesRead += data.size
            require(bytesRead <= 48L * 1024 * 1024)
            val payload = try {
                SyncCipher.open(data, password, file.name)
            } catch (_: Exception) {
                throw InvalidSnapshot()
            }
            if (file.device == device) {
                own = payload
                null
            } else {
                payload
            }
        }

        val merged = mergeProgress(local, peers.asIterable())
        val updates = merged.entries.mapNotNull { it.updateFor(references.getValue(it.key)) }
        val marks = merged.entries.mapNotNull { item ->
            val newPages = item.saved - saved[item.key].orEmpty().toSet()
            if (newPages.isEmpty()) null else SavedPages(item.key, newPages)
        }
        currentCoroutineContext().ensureActive()
        if (privacy.await(null) || sources.any { privacy.await(it) }) throw PrivateSession()
        val publish = merged != own && merged.entries.isNotEmpty()
        if (publish) {
            val stamp = maxOf(System.currentTimeMillis(), (mine?.stamp ?: 0L) + 1)
            val name = "orpheus-$device-$stamp.bin"
            checkNotNull(SyncFiles.parse(name))
            val data = SyncCipher.seal(merged, password, name)
            currentCoroutineContext().ensureActive()
            folder.publish(name, data)
        }
        if (updates.isNotEmpty()) chapters.updateAll(updates)
        ReadingJournal.mergePages(context, marks)
        SyncReport(updates.size, marks.sumOf { it.pages.size }, publish)
    }

    companion object {
        private val lock = Mutex()
    }
}
