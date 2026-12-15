package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.util.lang.Hash
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The stage stays attached to a chapter while its publication name can change. */
internal object Staging {
    fun key(item: Download): String = with(item) {
        Hash.sha256("${manga.source}/${manga.id}/${chapter.id}/${chapter.url}")
    }

    private fun valid(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it.isISOControl() }

    fun bind(item: Download, name: String) {
        if (!valid(name)) throw SavedPagesUnavailable()
        item.stageBase = name
        item.stageIdentity = key(item)
        item.legacyCandidate = null
    }

    /** Read only committed files owned by this checkpoint. Never create or publish a folder here. */
    fun preview(parent: UniFile, item: Download): Map<Int, List<UniFile>> {
        val base = item.stageBase ?: throw SavedPagesUnavailable()
        val count = item.knownPageCount ?: throw SavedPagesUnavailable()
        val saved = item.savedNames
        if (!valid(base) || item.stageIdentity != key(item) || saved.isEmpty() ||
            saved.keys.any { it !in 1..count }
        ) throw SavedPagesUnavailable()
        val dir = parent.document(base + Downloader.TMP_DIR_SUFFIX) ?: throw SavedPagesUnavailable()
        val found = ChapterFiles.recover(dir, saved)
        return found.filterKeys { it in saved }
    }

    suspend fun open(
        parent: UniFile,
        item: Download,
        current: String,
        checkpoint: () -> Unit,
    ): UniFile {
        val old = item.stageBase
        if (old != null && (!valid(old) || item.stageIdentity != key(item))) throw SavedPagesUnavailable()
        val name = (old ?: current) + Downloader.TMP_DIR_SUFFIX
        if (!valid(name)) throw SavedPagesUnavailable()
        val existing = parent.document(name)
        if (old == null && item.savedNames.isNotEmpty() &&
            (existing == null || existing.listFiles()?.isEmpty() == true)
        ) {
            // Old versions stored filenames only. Offer a unique candidate for explicit
            // confirmation. A short URL hash is not sufficient evidence to adopt a folder.
            item.legacyCandidate = null
            val suffix = "_" + Hash.md5(item.chapter.url).take(6) + Downloader.TMP_DIR_SUFFIX
            val candidates = parent.listFiles()?.filter { dir ->
                val base = dir.name ?: return@filter false
                base != name && valid(base) && base.endsWith(suffix) && dir.isDirectory &&
                    item.savedNames.values.flatten().all { file ->
                        valid(file) && dir.document(file)?.isFile == true
                    }
            }
            item.legacyCandidate = candidates?.singleOrNull()?.name?.removeSuffix(Downloader.TMP_DIR_SUFFIX)
            throw SavedPagesUnavailable()
        }
        currentCoroutineContext().ensureActive()
        if (existing == null && item.savedNames.isNotEmpty()) throw SavedPagesUnavailable()
        val dir = existing ?: parent.createDirectory(name) ?: throw SavedPagesUnavailable()
        if (!dir.isDirectory || dir.name != name) throw SavedPagesUnavailable()
        if (old == null) {
            bind(item, current)
            checkpoint()
        }
        return dir
    }
}
