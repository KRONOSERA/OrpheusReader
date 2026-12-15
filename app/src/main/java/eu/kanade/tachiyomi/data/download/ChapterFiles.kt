package eu.kanade.tachiyomi.data.download

import android.graphics.BitmapFactory
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import tachiyomi.core.common.util.system.ImageUtil
import java.io.IOException
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The numbered image files are the checkpoint. Never infer completion from a byte counter. */
internal object ChapterFiles {
    private val image = Regex("""([0-9]{3,})(?:__([0-9]{3,}))?\.(jpg|jpeg|png|gif|webp|avif|heif|heic|jxl)""", RegexOption.IGNORE_CASE)

    fun prefix(number: Int, count: Int) = number.toString().padStart(count.toString().length.coerceAtLeast(3), '0')

    fun scan(
        dir: UniFile,
        valid: (UniFile) -> Boolean = { file -> extension(file) != null },
    ): Map<Int, List<UniFile>> {
        val files = dir.listFiles() ?: throw IOException("Cannot list saved pages")
        val byNumber = files.mapNotNull { file ->
            val match = image.matchEntire(file.name.orEmpty()) ?: return@mapNotNull null
            val number = match.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val part = match.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return@mapNotNull null
            Triple(number, part, file)
        }.groupBy { it.first }
        return buildMap {
            for ((number, entries) in byNumber) {
                // The splitter removes the original only after writing all slices.
                val original = entries.firstOrNull { it.second == 0 && valid(it.third) }
                if (original != null) {
                    put(number, listOf(original.third))
                    continue
                }
                val parts = entries.filter { it.second > 0 }.sortedBy { it.second }
                if (parts.isNotEmpty() && parts.indices.all { parts[it].second == it + 1 && valid(parts[it].third) }) {
                    put(number, parts.map { it.third })
                }
            }
        }
    }

    /** Fall back to exact lookups when a document provider returns a stale listing.
     * A missing checkpoint is a storage problem. Never spend mobile data to replace it silently.
     */
    fun recover(
        dir: UniFile,
        recorded: Map<Int, List<String>>,
        valid: (UniFile) -> Boolean = { file -> extension(file) != null },
    ): Map<Int, List<UniFile>> {
        val found = scan(dir, valid).toMutableMap()
        for ((number, names) in recorded) {
            if (names.isEmpty()) throw SavedPagesUnavailable()
            if (found[number]?.map { it.name } == names) continue
            found[number] = names.map { name ->
                val match = image.matchEntire(name) ?: throw SavedPagesUnavailable()
                if (match.groupValues[1].toIntOrNull() != number) throw SavedPagesUnavailable()
                val file = dir.findFile(name) ?: throw SavedPagesUnavailable()
                if (file.name != name || !valid(file)) throw SavedPagesUnavailable()
                file
            }
        }
        return found
    }

    fun pages(count: Int, saved: Set<Int>, fresh: List<Page>? = null): List<Page> = List(count) { index ->
        val remote = fresh?.get(index)
        Page(index, remote?.url.orEmpty(), remote?.imageUrl, remote?.uri).apply {
            if (number in saved) {
                progress = 100
                status = Page.State.Ready
            }
        }
    }

    /** Returns true if this chapter can go straight to the final save without a source request. */
    fun restore(download: Download, saved: Set<Int>): Boolean {
        val count = download.knownPageCount ?: return false
        download.pages = pages(count, saved)
        return download.downloadedImages == count
    }

    /** A process can die between the final rename and removal of the queue record. */
    suspend fun alreadyPublished(parent: UniFile, name: String, count: Int): Boolean {
        if (parent.document(VerifiedStorage.chapterReceipt(name)) != null ||
            parent.document(VerifiedStorage.chapterReceipt("$name.cbz")) != null
        ) return false
        val dir = parent.document(name)
        if (dir != null && dir.isDirectory) {
            val found = scan(dir)
            if ((1..count).all { it in found }) return true
        }
        val cbz = parent.document("$name.cbz") ?: return false
        val job = currentCoroutineContext()
        val numbers = mutableSetOf<Int>()
        val buffer = ByteArray(64 * 1024)
        ZipInputStream(cbz.openInputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                var size = 0L
                while (true) {
                    job.ensureActive()
                    val n = zip.read(buffer)
                    if (n < 0) break
                    size += n
                }
                val match = image.matchEntire(entry.name) ?: continue
                if (size == 0L) return false
                val part = match.groupValues[2]
                if (part.isEmpty() || part.toIntOrNull() == 1) {
                    numbers += match.groupValues[1].toIntOrNull() ?: return false
                }
            }
        }
        return numbers.size == count && (1..count).all { it in numbers }
    }

    fun cleanDirectory(dir: UniFile, keep: List<UniFile>) {
        val retained = keep.mapTo(hashSetOf()) { it.name }
        val files = dir.listFiles() ?: throw IOException("Cannot inspect unfinished page")
        for (file in files) {
            val name = file.name.orEmpty()
            if (name.endsWith(".tmp") || (image.matches(name) && name !in retained)) {
                if (!file.delete()) throw IOException("Cannot clear incomplete page")
            }
        }
    }

    /** A document stream can return fewer than 32 bytes on its first read.
     * Use the reader decoder first, then ask Android for bounds without allocating a bitmap.
     */
    fun extension(file: UniFile): String? {
        val type = ImageUtil.findImageType { file.openInputStream().buffered() }
        if (type != null) return type.extension
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file.openInputStream().use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return ImageUtil.ImageType.entries.firstOrNull { it.mime == options.outMimeType }?.extension
    }

    fun publish(file: UniFile, target: String) {
        if (!file.renameTo(target) || file.name != target) {
            throw IOException("Storage could not publish download")
        }
    }

    /** Write through streams so document providers need no seekable native file descriptor. */
    suspend fun archive(
        parent: UniFile,
        target: String,
        id: Long,
        files: List<UniFile>,
        storage: VerifiedStorage = VerifiedStorage(),
    ) {
        require(files.isNotEmpty())
        val job = currentCoroutineContext()
        val pending = "orpheus-$id.cbz_tmp"
        if (storage.recoverArchive(parent, pending, target)) return
        parent.document(pending)?.let {
            if (!it.delete()) throw IOException("Cannot clear unfinished archive")
        }
        if (parent.document(target) != null) throw DownloadProblem(FailureCode.FILE_CONFLICT)
        val stage = parent.createFile(pending) ?: throw IOException("Cannot stage archive")
        var verified = false
        try {
            val buffer = ByteArray(64 * 1024)
            val lengths = linkedMapOf<String, Long>()
            val hash = MessageDigest.getInstance("SHA-256")
            ZipOutputStream(DigestOutputStream(stage.openOutputStream().buffered(), hash)).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION)
                for (file in files) {
                    job.ensureActive()
                    val name = file.name ?: throw IOException("Missing filename")
                    zip.putNextEntry(ZipEntry(name))
                    var size = 0L
                    file.openInputStream().use { input ->
                        while (true) {
                            job.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            zip.write(buffer, 0, read)
                            size += read
                        }
                    }
                    if (size == 0L || file.length().let { it > 0 && it != size }) throw IOException("Incomplete entry")
                    lengths[name] = size
                    zip.closeEntry()
                }
            }
            // Reading to the end of each entry verifies the CRC before discarding any originals.
            ZipInputStream(stage.openInputStream().buffered()).use { zip ->
                for ((name, size) in lengths) {
                    if (zip.nextEntry?.name != name) throw IOException("Missing archive entry")
                    var read = 0L
                    while (true) {
                        job.ensureActive()
                        val n = zip.read(buffer)
                        if (n < 0) break
                        read += n
                    }
                    if (read != size) throw IOException("Incomplete archive")
                }
            }
            job.ensureActive()
            verified = true
            storage.publishArchive(parent, stage, target, hash.digest())
        } finally {
            if (!verified && stage.name == pending) runCatching { stage.delete() }
        }
    }
}
