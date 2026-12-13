package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.data.download.model.Download
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Store bounded codes only. Remote errors can contain personal URLs or headers. */
internal enum class FailureCode {
    STORAGE,
    NO_SPACE,
    TIMEOUT,
    CONNECTION,
    EMPTY,
    INCOMPLETE,
    INPUT_OUTPUT,
    INTERRUPTED,
    OTHER,
    ;

    companion object {
        fun classify(error: Throwable): FailureCode = when (error) {
            is SocketTimeoutException -> TIMEOUT
            is UnknownHostException, is ConnectException -> CONNECTION
            is SecurityException -> STORAGE
            is IOException -> INPUT_OUTPUT
            else -> OTHER
        }

        fun restore(value: String?): FailureCode? =
            if (value == null) null else entries.find { it.name == value } ?: OTHER
    }
}

internal enum class QueueGroup {
    ALL,
    ACTIVE,
    WAITING,
    FAILED,
    ;

    fun includes(status: Download.State): Boolean = when (this) {
        ALL -> status == Download.State.QUEUE || status == Download.State.DOWNLOADING || status == Download.State.ERROR
        ACTIVE -> status == Download.State.DOWNLOADING
        WAITING -> status == Download.State.QUEUE
        FAILED -> status == Download.State.ERROR
    }
}

internal data class Issue(val position: Int, val reason: FailureCode, val pagesDone: Int, val pagesTotal: Int?)

internal fun diagnosticText(issues: List<Issue>): String = buildString {
    appendLine("Orpheus Manga " + eu.kanade.tachiyomi.BuildConfig.VERSION_NAME)
    appendLine("queue_position,reason,completed_pages,total_pages")
    for (issue in issues) {
        append(issue.position).append(',').append(issue.reason.name).append(',')
        append(issue.pagesDone).append(',').appendLine(issue.pagesTotal?.toString().orEmpty())
    }
}
