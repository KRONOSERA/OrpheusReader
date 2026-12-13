package eu.kanade.tachiyomi.ui.browse

import android.content.ContentResolver
import android.net.Uri
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import java.io.IOException

internal data class SiteReview(
    val request: SiteRequest,
    val matches: List<SiteMatch>,
    val selected: Set<Long> = matches.mapNotNull { it.candidates.singleOrNull()?.id }.toSet(),
) {
    val missing get() = matches.count { it.candidates.isEmpty() }

    fun toggled(id: Long) = copy(selected = if (id in selected) selected - id else selected + id)
}

internal data class SiteExport(val bytes: ByteArray, val included: Int, val skipped: Int)

internal data class TransferState(
    val busy: Boolean = false,
    val review: SiteReview? = null,
    val export: SiteExport? = null,
    val error: StringResource? = null,
    val message: StringResource? = null,
)

internal class SiteTransferModel(
    private val resolver: ContentResolver,
    private val directory: SiteDirectory = SiteDirectory(),
) : StateScreenModel<TransferState>(TransferState()) {
    fun reset() {
        if (!state.value.busy) mutableState.value = TransferState()
    }

    fun pickerError() {
        mutableState.value = TransferState(error = MR.strings.file_picker_error)
    }

    private fun submit(failure: StringResource, action: suspend () -> TransferState) {
        if (state.value.busy) return
        val previous = state.value
        mutableState.value = TransferState(busy = true)
        screenModelScope.launch {
            mutableState.value = try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: SiteLimitExceeded) {
                TransferState(error = MR.strings.oms_limit)
            } catch (_: StaleDirectory) {
                TransferState(error = MR.strings.oms_changed)
            } catch (_: Exception) {
                TransferState(error = failure, review = previous.review)
            }
        }
    }

    fun read(uri: Uri) = submit(MR.strings.oms_read_error) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val request = resolver.openInputStream(uri)?.use { SiteTransfer.read(it) } ?: throw IOException()
        val list = directory.observe().first()
        if (list.failed) return@submit TransferState(error = MR.strings.om_site_error)
        TransferState(review = SiteReview(request, SiteTransfer.match(request, list.rows)))
    }

    fun toggle(id: Long) {
        val current = state.value
        val review = current.review ?: return
        mutableState.value = TransferState(review = review.toggled(id))
    }

    fun applySelection() {
        val review = state.value.review ?: return
        if (review.selected.isEmpty()) return
        submit(MR.strings.oms_apply_error) {
            directory.applyReviewed(review.request, review.matches, review.selected)
            TransferState(message = MR.strings.oms_applied)
        }
    }

    fun prepareExport() = submit(MR.strings.oms_write_error) {
        val list = directory.observe().first()
        if (list.failed) return@submit TransferState(error = MR.strings.om_site_error)
        val included = list.rows.count { it.host != null }
        if (included == 0) return@submit TransferState(error = MR.strings.oms_nothing)
        val export = SiteExport(SiteTransfer.export(list.rows), included, list.rows.size - included)
        TransferState(export = export)
    }

    fun write(uri: Uri) {
        val export = state.value.export ?: return pickerError()
        submit(MR.strings.oms_write_error) {
            require(uri.scheme == ContentResolver.SCHEME_CONTENT)
            resolver.openOutputStream(uri, "wt")?.use { it.write(export.bytes) } ?: throw IOException()
            TransferState(message = MR.strings.oms_saved)
        }
    }
}
