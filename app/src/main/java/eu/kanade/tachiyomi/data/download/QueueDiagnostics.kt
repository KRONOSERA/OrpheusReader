package eu.kanade.tachiyomi.data.download

import android.content.Context
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.network.HttpException
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Store bounded codes only. Remote errors can contain personal URLs or headers. */
internal enum class FailureCode {
    STORAGE,
    SAVED_PAGES,
    NO_SPACE,
    TIMEOUT,
    CONNECTION,
    EMPTY,
    INCOMPLETE,
    INPUT_OUTPUT,
    SOURCE,
    HTTP,
    INVALID_IMAGE,
    PAGE_WRITE,
    PAGE_RENAME,
    COPY_FAILED,
    FILE_CONFLICT,
    ARCHIVE,
    PAGE_LIST,
    INTERRUPTED,
    OTHER,
    ;

    companion object {
        fun classify(error: Throwable): FailureCode = when (error) {
            is PageRequestFailure -> error.cause?.let(::classify) ?: SOURCE
            is DownloadProblem -> error.reason
            is HttpException -> HTTP
            is SavedPagesUnavailable -> SAVED_PAGES
            is NoChapterPages -> EMPTY
            is SocketTimeoutException -> TIMEOUT
            is UnknownHostException, is ConnectException -> CONNECTION
            is SecurityException -> STORAGE
            is IOException -> if (noSpace(error)) NO_SPACE else INPUT_OUTPUT
            else -> OTHER
        }

        fun noSpace(error: Throwable): Boolean = generateSequence(error) { it.cause }
            .take(6).any { it.message?.contains("ENOSPC") == true || it.message?.contains("No space left") == true }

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

internal class DownloadProblem(val reason: FailureCode, cause: Throwable? = null) : IOException(reason.name, cause)

internal fun Download.failureText(context: Context): String {
    if (imageNotFound) {
        val gaps = pendingNumbers()
        val first = gaps.take(6).joinToString(", ").ifEmpty { failedPage.toString() }
        val label = if (gaps.size <= 6) first else context.stringResource(MR.strings.or8_more, first, gaps.size - 6)
        return context.stringResource(MR.strings.or8_missing, "\u2066$label\u2069")
    }
    val text = when (failure) {
        FailureCode.STORAGE -> MR.strings.om_storage
        FailureCode.SAVED_PAGES -> MR.strings.om_saved_pages_unavailable
        FailureCode.NO_SPACE -> MR.strings.download_insufficient_space
        FailureCode.TIMEOUT -> MR.strings.om_timeout
        FailureCode.CONNECTION -> MR.strings.om_connection
        FailureCode.EMPTY -> MR.strings.page_list_empty_error
        FailureCode.INCOMPLETE -> MR.strings.om_incomplete
        FailureCode.INPUT_OUTPUT -> MR.strings.om_io
        FailureCode.INTERRUPTED -> MR.strings.om_interrupted
        FailureCode.SOURCE -> MR.strings.om_source_image
        FailureCode.HTTP -> MR.strings.om_http
        FailureCode.INVALID_IMAGE -> MR.strings.om_invalid_image
        FailureCode.PAGE_WRITE -> MR.strings.om_page_write
        FailureCode.PAGE_RENAME -> MR.strings.om_page_rename
        FailureCode.COPY_FAILED -> MR.strings.om_copy_failed
        FailureCode.FILE_CONFLICT -> MR.strings.om_download_conflict
        FailureCode.ARCHIVE -> MR.strings.om_archive_failed
        FailureCode.PAGE_LIST -> MR.strings.om_page_list_failed
        FailureCode.OTHER, null -> MR.strings.download_notifier_unknown_error
    }
    val message = context.stringResource(if (httpStatus == 429) MR.strings.or7_exhausted else text) + (httpStatus?.let { " (HTTP $it)" } ?: "")
    return failedPage?.let { context.stringResource(MR.strings.om_page_failure, it, message) } ?: message
}

internal data class Issue(
    val position: Int,
    val reason: FailureCode,
    val pagesDone: Int,
    val pagesTotal: Int?,
    val failedPage: Int? = null,
    val httpStatus: Int? = null,
)

internal fun diagnosticText(issues: List<Issue>): String = buildString {
    appendLine("Orpheus Manga " + eu.kanade.tachiyomi.BuildConfig.VERSION_NAME)
    appendLine("queue_position,reason,completed_pages,total_pages,failed_page,http_status")
    for (issue in issues) {
        append(issue.position).append(',').append(issue.reason.name).append(',')
        append(issue.pagesDone).append(',').append(issue.pagesTotal?.toString().orEmpty()).append(',')
        append(issue.failedPage?.toString().orEmpty()).append(',')
        appendLine(issue.httpStatus?.toString().orEmpty())
    }
}
