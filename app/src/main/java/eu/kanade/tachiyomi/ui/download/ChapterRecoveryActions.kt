package eu.kanade.tachiyomi.ui.download

import android.content.Context
import eu.kanade.tachiyomi.data.download.imageNotFound
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import tachiyomi.i18n.MR

internal fun Download.previewSaved(context: Context) {
    if (!imageNotFound || status != Download.State.ERROR || savedNames.isEmpty()) return
    context.toast(MR.strings.or8_preview)
    context.startActivity(
        ReaderActivity.newIntent(context, manga.id, chapter.id)
            .putExtra(ReaderActivity.SAVED_PREVIEW, true),
    )
}

internal fun Download.checkOnline(context: Context, number: Int) {
    val count = knownPageCount ?: return
    if (!imageNotFound || number !in 1..count || number in savedNames) return
    context.startActivity(
        ReaderActivity.newIntent(context, manga.id, chapter.id)
            .putExtra(ReaderActivity.CHECK_PAGE, number)
            .putExtra(ReaderActivity.EXPECTED_PAGES, count),
    )
}
