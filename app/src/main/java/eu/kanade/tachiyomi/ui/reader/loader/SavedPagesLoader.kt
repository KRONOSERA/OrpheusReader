package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.Downloader
import eu.kanade.tachiyomi.data.download.Staging
import eu.kanade.tachiyomi.data.download.imageNotFound
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import java.io.IOException

/** A read-only view. An absent page is a reader error, never a generated image in a CBZ. */
internal fun savedPreviewPages(
    count: Int,
    committed: Map<Int, List<UniFile>>,
    missing: (Int) -> String,
): List<ReaderPage> = buildList {
    for (number in 1..count) {
        val parts = committed[number].orEmpty()
        if (parts.isEmpty()) {
            add(ReaderPage(size).apply { status = Page.State.Error(IOException(missing(number))) })
        } else {
            for (part in parts) {
                add(ReaderPage(size, stream = { part.openInputStream() }).apply { status = Page.State.Ready })
            }
        }
    }
}

internal class SavedPagesLoader(
    private val context: Context,
    private val manager: DownloadManager,
    private val provider: DownloadProvider,
    private val manga: Manga,
    private val source: Source,
    private val chapter: ReaderChapter,
) : PageLoader() {
    override var isLocal = true

    override suspend fun getPages(): List<ReaderPage> {
        try {
            manager.restoreState.first { it != Downloader.RestoreState.LOADING }
            val item = requireNotNull(manager.getQueuedDownloadOrNull(requireNotNull(chapter.chapter.id)))
            require(item.status == Download.State.ERROR && item.imageNotFound)
            require(item.manga.id == manga.id && item.manga.source == manga.source && item.chapter.url == chapter.chapter.url)
            val count = requireNotNull(item.knownPageCount)
            val parent = requireNotNull(provider.findMangaDir(manga.title, source))
            val found = Staging.preview(parent, item)
            return savedPreviewPages(count, found) { context.stringResource(MR.strings.or8_gap, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IOException(context.stringResource(MR.strings.or8_gone), e)
        }
    }
}
