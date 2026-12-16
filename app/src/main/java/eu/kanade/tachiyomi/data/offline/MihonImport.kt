package eu.kanade.tachiyomi.data.offline

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.backup.BackupDecoder
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.restore.restorers.CategoriesRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.MangaRestorer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.model.Manga

internal data class ImportPlan(
    val entries: List<BackupManga>,
    val skipped: Int,
    val categories: List<BackupCategory>,
    val link: ExternalFolder? = null,
    val matched: Int = 0,
    val automaticBackup: String? = null,
    val folderError: Boolean = false,
)
internal data class ImportReport(val added: Int, val linked: Int, val failed: Int)
internal class InvalidMihonBackup : Exception()

/** Source plus canonical chapter URL is scoped to the manga, never to the entire library. */
internal fun prepareImport(backup: Backup, existing: List<Manga>): ImportPlan {
    val known = existing.mapTo(hashSetOf()) { it.source to it.url }
    val entries = backup.backupManga.sortedByDescending { it.lastModifiedAt }.mapNotNull { raw ->
        if (raw.title.isBlank() || raw.url.isBlank() || !known.add(raw.source to raw.url)) return@mapNotNull null
        val chapters = raw.chapters.filter { it.url.isNotBlank() }.groupBy { it.url }.values.map { versions ->
            versions.maxBy { it.lastModifiedAt }.copy(
                read = versions.any { it.read },
                bookmark = versions.any { it.bookmark },
                lastPageRead = versions.maxOf { it.lastPageRead }.coerceIn(0L, Int.MAX_VALUE.toLong()),
            )
        }
        val history = raw.history.filter { it.lastRead > 0 && it.url.isNotBlank() }
            .sortedByDescending { it.lastRead }.distinctBy { it.url }
        raw.copy(chapters = chapters, categories = raw.categories.distinct(), history = history, tracking = emptyList())
    }
    val categories = backup.backupCategories.filter { it.name.isNotBlank() }.distinctBy { it.name }
    return ImportPlan(entries, backup.backupManga.size - entries.size, categories)
}

internal class MihonImport(private val context: Context) {
    private val catalog = OfflineCatalog()
    private val links = OfflineLink(context)

    suspend fun preview(tree: Uri?, file: Uri?, discover: Boolean): ImportPlan = withContext(Dispatchers.IO) {
        require(file != null || tree != null)
        require(tree == null || tree.scheme == "content")
        require(file == null || file.scheme == "content")
        val auto = if (tree != null && file == null && discover) {
            val root = UniFile.fromUri(context, tree) ?: error("Folder unavailable")
            val contents = root.listFiles()?.toList() ?: error("Folder unavailable")
            val backups = contents.singleOrNull { it.name == "autobackup" && it.isDirectory }?.listFiles()?.toList().orEmpty()
            (contents + backups).filter { it.isFile && it.name?.endsWith(".tachibk", true) == true }
                .maxByOrNull { it.lastModified() }
        } else null
        val input = file ?: auto?.uri
        val backup = if (input != null) {
            try {
                BackupDecoder(context).decode(input, maxBytes = 64L * 1024 * 1024)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw InvalidMihonBackup()
            }
        } else Backup(emptyList())
        val existing = catalog.known()
        val plan = prepareImport(backup, existing)
        if (tree == null) return@withContext plan
        val prior = links.read()?.takeIf { it.uri == tree }?.sources.orEmpty()
        val link = ExternalFolder(tree, prior + backup.backupSources.associate { it.sourceId to it.name })
        val candidates = plan.entries.mapIndexed { i, entry -> entry.getMangaImpl().copy(id = -1L - i) }
        val previewRows = plan.entries.mapIndexed { i, entry ->
            val mangaId = candidates[i].id
            mangaId to entry.chapters.mapIndexed { j, row -> row.toChapterImpl().copy(id = -1L - j, mangaId = mangaId) }
        }.toMap()
        val inventory = catalog.scan(external = link, preview = existing + candidates,
            previewChapters = previewRows, linkedOnly = true)
        plan.copy(link = link.takeIf { inventory.count > 0 }, matched = inventory.count,
            automaticBackup = auto?.name, folderError = inventory.inaccessible)
    }

    suspend fun apply(plan: ImportPlan, progress: (Int) -> Unit): ImportReport = withContext(Dispatchers.IO) {
        var added = 0
        var failed = 0
        if (plan.entries.isNotEmpty()) {
            CategoriesRestorer().invoke(plan.categories, applyDisplaySettings = false)
            val restorer = MangaRestorer()
            plan.entries.forEachIndexed { index, entry ->
                currentCoroutineContext().ensureActive()
                progress(index + 1)
                try {
                    if (restorer.importMissing(entry, plan.categories)) added++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed++
                }
            }
        }
        currentCoroutineContext().ensureActive()
        val count = plan.link?.let { link ->
            val verified = catalog.scan(external = link, linkedOnly = true)
            if (verified.count == 0) error("The folder changed during import")
            links.attach(link)
            verified.count
        } ?: 0
        ImportReport(added, count, failed)
    }
}
