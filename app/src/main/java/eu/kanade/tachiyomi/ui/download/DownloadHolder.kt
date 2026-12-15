package eu.kanade.tachiyomi.ui.download

import android.view.View
import androidx.recyclerview.widget.ItemTouchHelper
import eu.davidea.viewholders.FlexibleViewHolder
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.failureText
import eu.kanade.tachiyomi.data.download.imageNotFound
import eu.kanade.tachiyomi.data.download.pendingNumbers
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.databinding.DownloadItemBinding
import eu.kanade.tachiyomi.util.view.popupMenu
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

/**
 * Class used to hold the data of a download.
 * All the elements from the layout file "download_item" are available in this class.
 *
 * @param view the inflated view for this holder.
 * @constructor creates a new download holder.
 */
class DownloadHolder(private val view: View, val adapter: DownloadAdapter) :
    FlexibleViewHolder(view, adapter) {

    private val binding = DownloadItemBinding.bind(view)

    init {
        setDragHandleView(binding.reorder)
        binding.menu.setOnClickListener { it.post { showPopupMenu(it) } }
    }

    private lateinit var download: Download

    /**
     * Binds this holder with the given category.
     *
     * @param category The category to bind.
     */
    fun bind(download: Download) {
        this.download = download
        binding.mangaFullTitle.text = download.manga.title
        notifyProgress()
    }

    fun notifyProgress() {
        val snapshot = download.savedPages
        val ready = if (snapshot.total == 0) download.savedNames.size else snapshot.ready
        val total = download.knownPageCount ?: snapshot.total
        binding.downloadProgress.max = total.coerceAtLeast(1)
        binding.downloadProgress.setProgressCompat(ready, false)
        binding.downloadProgressText.text = if (total > 0) "$ready/$total" else ""
        val failed = download.status == Download.State.ERROR
        binding.chapterTitle.maxLines = if (failed) 5 else 1
        binding.chapterTitle.text = when {
            failed -> "${download.chapter.name}\n${download.failureText(view.context)}"
            total > 0 && ready == total && download.status == Download.State.DOWNLOADING ->
                "${view.context.stringResource(MR.strings.om_finishing)} · ${download.chapter.name}"
            else -> download.chapter.name
        }
    }

    override fun onItemReleased(position: Int) {
        super.onItemReleased(position)
        adapter.downloadItemListener.onItemReleased(position)
        binding.container.isDragged = false
    }

    override fun onActionStateChanged(position: Int, actionState: Int) {
        super.onActionStateChanged(position, actionState)
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
            binding.container.isDragged = true
        }
    }

    private fun showPopupMenu(view: View) {
        val item = download
        val gaps = if (item.status == Download.State.ERROR && item.imageNotFound) item.pendingNumbers(8) else emptyList()
        view.popupMenu(
            menuRes = R.menu.download_single,
            initMenu = {
                if (gaps.isNotEmpty()) {
                    if (item.savedNames.isNotEmpty() && item.stageBase != null) {
                        add(0, R.id.read_saved_pages, 0, view.context.stringResource(MR.strings.or8_read))
                    }
                    gaps.forEachIndexed { offset, number ->
                        add(0, R.id.check_page_online, offset + 1, view.context.stringResource(MR.strings.or8_check, number))
                    }
                }
                findItem(R.id.move_to_top).isVisible = bindingAdapterPosition > 1
                findItem(R.id.move_to_bottom).isVisible =
                    bindingAdapterPosition != adapter.itemCount - 1
            },
            onMenuItemClick = {
                when (itemId) {
                    R.id.read_saved_pages -> item.previewSaved(view.context)
                    R.id.check_page_online -> gaps.getOrNull(order - 1)?.let {
                        item.checkOnline(view.context, it)
                    }
                    else -> adapter.downloadItemListener.onMenuItemClick(bindingAdapterPosition, this)
                }
            },
        )
    }
}
