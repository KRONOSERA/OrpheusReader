package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.security.MessageDigest

/** Keep source reads separate from local writes so only source failures can trigger a retry. */
internal class PageWriter(
    private val directory: UniFile,
    private val storage: VerifiedStorage = VerifiedStorage(),
    private val detect: (UniFile) -> String? = ChapterFiles::extension,
) {
    // Network reads can overlap. Serialize the short, provider-sensitive commit section.
    private val commit = Mutex()

    suspend fun response(
        stem: String,
        response: Response,
        onBytes: (Int) -> Unit,
    ): UniFile = response.use {
        if (!it.isSuccessful) throw PageRequestFailure(HttpException(it.code, it.header("Retry-After")))
        if (it.code == 206) {
            // The downloader never issues a range request. Don't commit a partial object.
            val range = it.header("Content-Range").orEmpty()
            val match = Regex("bytes 0-([0-9]+)/([0-9]+)").matchEntire(range)
            val end = match?.groupValues?.get(1)?.toLongOrNull()
            val size = match?.groupValues?.get(2)?.toLongOrNull()
            if (end == null || size == null || end != size - 1L) {
                throw PageRequestFailure(DownloadProblem(FailureCode.INCOMPLETE))
            }
            return@use write(stem, it.body.byteStream(), size, onBytes)
        }
        write(stem, it.body.byteStream(), it.body.contentLength(), onBytes)
    }

    /** An unreadable cache entry is a miss. A failure to write the destination is never a miss. */
    suspend fun cached(stem: String, input: InputStream, expected: Long): UniFile? = try {
        write(stem, input, expected) {}
    } catch (_: PageRequestFailure) {
        null
    }

    private suspend fun write(stem: String, input: InputStream, expected: Long, onBytes: (Int) -> Unit): UniFile {
        val job = currentCoroutineContext()
        job.ensureActive()
        val tempName = "$stem.tmp"
        var pending: UniFile? = null
        var validated = false
        var step = FailureCode.PAGE_WRITE
        try {
            directory.findFile(tempName)?.let { if (!it.delete()) throw DownloadProblem(step) }
            val file = directory.createFile(tempName) ?: throw DownloadProblem(step)
            pending = file
            val buffer = ByteArray(64 * 1024)
            val hash = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            file.openOutputStream().use { output ->
                while (true) {
                    job.ensureActive()
                    val n = try {
                        input.read(buffer)
                    } catch (e: IOException) {
                        job.ensureActive()
                        if (e is SocketTimeoutException) throw PageRequestFailure(e)
                        throw PageRequestFailure(DownloadProblem(FailureCode.INCOMPLETE, e))
                    }
                    if (n < 0) break
                    if (n == 0) throw PageRequestFailure(DownloadProblem(FailureCode.INCOMPLETE))
                    output.write(buffer, 0, n)
                    hash.update(buffer, 0, n)
                    copied += n
                    onBytes(n)
                }
            }
            job.ensureActive()
            if (copied == 0L || (expected >= 0 && copied != expected)) {
                throw PageRequestFailure(DownloadProblem(FailureCode.INCOMPLETE))
            }
            val size = file.length()
            if (size > 0 && size != copied) throw DownloadProblem(step)
            val extension = detect(file) ?: throw PageRequestFailure(DownloadProblem(FailureCode.INVALID_IMAGE))
            validated = true
            step = FailureCode.COPY_FAILED
            return commit.withLock {
                storage.publishPage(directory, file, "$stem.$extension", hash.digest())
            }
        } catch (e: Exception) {
            if (e is CancellationException || e is PageRequestFailure || e is DownloadProblem || e is SecurityException) {
                throw e
            }
            job.ensureActive()
            throw DownloadProblem(if (FailureCode.noSpace(e)) FailureCode.NO_SPACE else step, e)
        } finally {
            if (!validated) runCatching { pending?.takeIf { it.name == tempName }?.delete() }
        }
    }
}
