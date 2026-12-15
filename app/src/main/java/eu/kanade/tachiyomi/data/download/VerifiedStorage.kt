package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * A DocumentsProvider may allow create, read and write but reject rename. Others move
 * the document and return the old handle. Only a readable, verified result is committed.
 * The slow path leaves a receipt until the destination has been read back successfully.
 */
internal class VerifiedStorage(
    private val rename: (UniFile, String) -> Unit = ChapterFiles::publish,
) {
    suspend fun publishPage(
        directory: UniFile,
        stage: UniFile,
        target: String,
        digest: ByteArray,
    ): UniFile {
        val pending = pageReceipt(target)
        return publish(directory, stage, target, digest, pending)
    }

    /** Replay only locally validated downloads. A leftover .tmp alone might be truncated. */
    suspend fun repairPages(directory: UniFile, onPage: (Int?) -> Unit) {
        val files = directory.listFiles() ?: throw SavedPagesUnavailable()
        for (receipt in files) {
            val match = receiptPattern.matchEntire(receipt.name.orEmpty()) ?: continue
            val target = match.groupValues[1]
            val stem = target.substringBefore('.')
            val number = stem.toIntOrNull()?.takeIf { it > 0 } ?: continue
            onPage(number)
            val stageName = "$stem.tmp"
            val stage = directory.document(stageName)
            val hash = receipt.readProof()
            if (hash == null) {
                // The marker was interrupted before the first destination write.
                if (directory.output(target) != null) throw DownloadProblem(FailureCode.FILE_CONFLICT)
                receipt.clearReceipt()
            } else {
                copyVerified(directory, stage, target, hash, receipt)
                stage?.let { runCatching { it.delete() } }
            }
            onPage(null)
        }
    }

    suspend fun publishArchive(parent: UniFile, stage: UniFile, target: String, digest: ByteArray) {
        publish(parent, stage, target, digest, chapterReceipt(target))
    }

    suspend fun recoverArchive(parent: UniFile, pending: String, target: String): Boolean {
        val receipt = parent.document(chapterReceipt(target)) ?: return false
        val stage = parent.document(pending)
        val hash = receipt.readProof()
        if (hash == null || (stage == null && parent.document(target) == null)) {
            if (parent.document(target) != null) throw DownloadProblem(FailureCode.FILE_CONFLICT)
            receipt.clearReceipt()
            return false
        }
        copyVerified(parent, stage, target, hash, receipt)
        stage?.let { runCatching { it.delete() } }
        return true
    }

    private suspend fun publish(
        parent: UniFile,
        stage: UniFile,
        target: String,
        digest: ByteArray,
        marker: String,
    ): UniFile {
        currentCoroutineContext().ensureActive()
        val stageName = stage.name ?: throw DownloadProblem(FailureCode.PAGE_WRITE)
        parent.document(target)?.let { existing ->
            if (!existing.matches(digest)) throw DownloadProblem(FailureCode.FILE_CONFLICT)
            runCatching { stage.delete() }
            return existing
        }
        val moved = move(parent, stage, target)
        if (moved != null) {
            if (!moved.matches(digest)) throw DownloadProblem(FailureCode.COPY_FAILED)
            return moved
        }

        // Reopen by name if rename invalidated the original handle. Never contact the
        // source again just because the provider does not implement rename.
        val original = parent.document(stageName) ?: stage
        val receipt = parent.createReceipt(marker, digest)
        val result = copyVerified(parent, original, target, digest, receipt)
        // A rare provider returns the same document through the old URI after a move.
        // Only discard a separately named, still present stage.
        runCatching { parent.findFile(stageName)?.takeIf { it.name == stageName }?.delete() }
        return result
    }

    /** A successful rename normally needs no second directory listing. */
    private suspend fun move(parent: UniFile, stage: UniFile, target: String): UniFile? {
        try {
            rename(stage, target)
            return stage
        } catch (e: Exception) {
            if (e is CancellationException || FailureCode.noSpace(e)) throw e
            if (e !is IOException && e !is UnsupportedOperationException && e !is SecurityException &&
                e !is IllegalArgumentException
            ) throw e
        }
        currentCoroutineContext().ensureActive()
        return parent.output(target)
    }

    /** For a pending copy, only a byte-for-byte prefix may be repaired in place. */
    private suspend fun copyVerified(
        parent: UniFile,
        source: UniFile?,
        target: String,
        hash: ByteArray,
        receipt: UniFile? = null,
    ): UniFile {
        val existing = parent.output(target)
        if (existing != null && existing.matches(hash)) {
            receipt?.clearReceipt()
            return existing
        }
        if (source == null || !source.matches(hash)) throw DownloadProblem(FailureCode.COPY_FAILED)
        if (existing != null && !source.startsWithFile(existing)) throw DownloadProblem(FailureCode.FILE_CONFLICT)
        currentCoroutineContext().ensureActive()
        val destination = existing ?: parent.createFile(target) ?: throw DownloadProblem(FailureCode.PAGE_WRITE)
        if (!sameName(destination.name, target)) {
            if (existing == null && destination.length() == 0L) runCatching { destination.delete() }
            throw DownloadProblem(FailureCode.FILE_CONFLICT)
        }
        var complete = false
        try {
            source.openInputStream().use { input ->
                destination.openOutputStream().use { output ->
                    input.consumeChunks { buffer, count -> output.write(buffer, 0, count) }
                }
            }
            currentCoroutineContext().ensureActive()
            if (!destination.matches(hash)) throw DownloadProblem(FailureCode.COPY_FAILED)
            complete = true
            receipt?.clearReceipt()
            return destination
        } finally {
            if (!complete && existing == null) runCatching { destination.delete() }
        }
    }

    /** Keep an incomplete fallback directory out of both chapter lookup and indexing. */
    suspend fun publishFolder(parent: UniFile, stage: UniFile, target: String, files: List<UniFile>) {
        require(files.isNotEmpty())
        val marker = chapterReceipt(target)
        val names = files.map { it.name ?: throw SavedPagesUnavailable() }
        val proof = sha256(names.filter { it != ".nomedia" && it != "ComicInfo.xml" }.joinToString("\n").encodeToByteArray())
        val pending = parent.document(marker)
        val receipt = if (pending != null) {
            when {
                pending.readProof()?.contentEquals(proof) == true -> pending
                else -> {
                    // A short marker can only precede the first folder write. A valid
                    // different digest, an unreadable provider or any destination is a conflict.
                    fun requireAbsent() {
                        val listing = parent.listFiles() ?: throw DownloadProblem(FailureCode.STORAGE)
                        if (listing.any { it.name == null || it.name.equals(target, ignoreCase = true) } ||
                            listing.none { it.name == marker } || parent.findFile(target) != null
                        ) throw DownloadProblem(FailureCode.FILE_CONFLICT)
                    }
                    val length = pending.openInputStream().use { it.readNBytesCompat(33) }
                    if (length >= 32 || pending.length() != length.toLong()) {
                        throw DownloadProblem(FailureCode.FILE_CONFLICT)
                    }
                    requireAbsent()
                    if (names.distinct().size != names.size || files.none { it.name != "ComicInfo.xml" && it.name != ".nomedia" }) {
                        throw DownloadProblem(FailureCode.FILE_CONFLICT)
                    }
                    files.forEachIndexed { index, file ->
                        val saved = stage.document(names[index]) ?: throw SavedPagesUnavailable()
                        if (!saved.isFile || (names[index] != ".nomedia" && saved.length() <= 0L) ||
                            !file.matches(saved.digest())
                        ) throw SavedPagesUnavailable()
                    }
                    currentCoroutineContext().ensureActive()
                    requireAbsent()
                    if (pending.openInputStream().use { it.readNBytesCompat(33) } != length) {
                        throw DownloadProblem(FailureCode.FILE_CONFLICT)
                    }
                    pending.clearReceipt()
                    parent.createReceipt(marker, proof)
                }
            }
        } else {
            if (parent.document(target) != null) throw DownloadProblem(FailureCode.FILE_CONFLICT)
            val moved = move(parent, stage, target)
            if (moved != null) {
                if (!moved.isDirectory || names.any { moved.document(it) == null }) {
                    throw DownloadProblem(FailureCode.COPY_FAILED)
                }
                return
            }
            parent.createReceipt(marker, proof)
        }
        val output = parent.document(target) ?: parent.createDirectory(target) ?: throw IOException("Cannot create folder")
        if (!output.isDirectory || output.name != target) throw DownloadProblem(FailureCode.FILE_CONFLICT)
        for ((index, file) in files.withIndex()) {
            val hash = file.digest()
            copyVerified(output, file, names[index], hash)
        }
        receipt.clearReceipt()
        runCatching { stage.delete() }
    }

    private fun UniFile.createReceipt(name: String, hash: ByteArray): UniFile {
        if (document(name) != null) throw DownloadProblem(FailureCode.FILE_CONFLICT)
        val receipt = createFile(name) ?: throw DownloadProblem(FailureCode.PAGE_WRITE)
        if (receipt.name != name) throw DownloadProblem(FailureCode.FILE_CONFLICT)
        receipt.openOutputStream().use { it.write(hash) }
        if (receipt.readProof()?.contentEquals(hash) != true) throw DownloadProblem(FailureCode.COPY_FAILED)
        return receipt
    }

    private fun InputStream.readNBytesCompat(limit: Int): Int {
        var size = 0
        while (size < limit && read() != -1) size++
        return size
    }

    private fun UniFile.readProof(): ByteArray? = openInputStream().use { input ->
        val hash = ByteArray(32)
        var offset = 0
        while (offset < hash.size) {
            val n = input.read(hash, offset, hash.size - offset)
            if (n <= 0) return null
            offset += n
        }
        hash.takeIf { input.read() < 0 }
    }

    private fun UniFile.clearReceipt() {
        if (!delete()) throw DownloadProblem(FailureCode.COPY_FAILED)
    }

    private fun UniFile.output(name: String): UniFile? {
        document(name)?.let { return it }
        val alias = jpegAlias(name) ?: return null
        return document(alias)
    }

    private fun jpegAlias(name: String) = when {
        name.endsWith(".jpg") -> name.removeSuffix(".jpg") + ".jpeg"
        name.endsWith(".jpeg") -> name.removeSuffix(".jpeg") + ".jpg"
        else -> null
    }

    private fun sameName(actual: String?, wanted: String) =
        actual != null && (actual == wanted || actual == jpegAlias(wanted))

    private suspend fun UniFile.matches(hash: ByteArray) = digest().contentEquals(hash)

    private suspend fun UniFile.digest(): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        openInputStream().use { input ->
            input.consumeChunks { buffer, count -> hash.update(buffer, 0, count) }
        }
        return hash.digest()
    }

    private suspend fun UniFile.startsWithFile(other: UniFile): Boolean {
        val context = currentCoroutineContext()
        val buffer = ByteArray(64 * 1024)
        val compare = ByteArray(buffer.size)
        openInputStream().use { full ->
            other.openInputStream().use { partial ->
                while (true) {
                    context.ensureActive()
                    val n = partial.read(buffer)
                    if (n < 0) return true
                    if (n == 0) return false
                    var at = 0
                    while (at < n) {
                        val part = full.read(compare, at, n - at)
                        if (part <= 0) return false
                        at += part
                    }
                    for (i in 0 until n) if (buffer[i] != compare[i]) return false
                }
            }
        }
    }

    private suspend inline fun InputStream.consumeChunks(block: (ByteArray, Int) -> Unit) {
        val context = currentCoroutineContext()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            context.ensureActive()
            val n = read(buffer)
            if (n < 0) break
            if (n == 0) throw IOException("Empty storage read")
            block(buffer, n)
        }
    }

    companion object {
        private val receiptPattern = Regex("""([0-9]{3,}\.(?:jpg|jpeg|png|gif|webp|avif|heif|heic|jxl))\.copy_tmp""")

        fun pageReceipt(name: String) = "$name.copy_tmp"

        fun chapterReceipt(name: String) = "orpheus-" + sha256(name.encodeToByteArray()).toByteString().hex() + "_tmp"

        private fun sha256(value: ByteArray) = MessageDigest.getInstance("SHA-256").digest(value)
    }
}

/** UniFile.findFile can miss SAF providers that use opaque document IDs. */
internal fun UniFile.document(name: String): UniFile? =
    findFile(name) ?: listFiles()?.firstOrNull { it.name == name }
