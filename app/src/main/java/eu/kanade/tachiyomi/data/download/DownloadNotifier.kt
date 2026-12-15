package eu.kanade.tachiyomi.data.download

import android.app.PendingIntent
import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.notification.NotificationHandler
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.lang.chop
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.regex.Pattern

/**
 * DownloadNotifier is used to show notifications when downloading one or multiple chapters.
 *
 * @param context context of application
 */
internal class DownloadNotifier(
    private val context: Context,
    private val preferences: SecurityPreferences = Injekt.get(),
) {

    private val progressNotificationBuilder by lazy {
        context.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_PROGRESS) {
            setLargeIcon(BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher))
            setAutoCancel(false)
            setOnlyAlertOnce(true)
        }
    }

    /**
     * Shows a notification from this builder.
     *
     * @param id the id of the notification.
     */
    private fun NotificationCompat.Builder.show(id: Int) {
        context.notify(id, build())
    }

    fun dismissError() {
        context.cancelNotification(Notifications.ID_DOWNLOAD_CHAPTER_ERROR)
    }

    fun dismissProgress() {
        context.cancelNotification(Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS)
    }

    /**
     * Called when download progress changes.
     *
     * @param download download object containing download information.
     */
    @Synchronized
    fun onProgressChange(download: Download, active: List<Download>) {
        val only = active.singleOrNull()
        val hide = preferences.hideNotificationContent.get()
        val count = active.sumOf { it.knownPageCount ?: 0 }
        val saved = active.sumOf { it.downloadedImages }
        val progress = context.stringResource(MR.strings.chapter_downloading_progress, saved, count)
        with(progressNotificationBuilder) {
            prepareProgress()
            if (only != null && only === download && !hide) {
                val title = download.manga.title.chop(24)
                val chapter = download.chapter.name.replaceFirst(
                    "${Pattern.quote(title)}[\\s]*[-]*[\\s]*".toRegex(RegexOption.IGNORE_CASE),
                    "",
                )
                setContentTitle("$title - $chapter".chop(46))
                addAction(
                    R.drawable.ic_book_24dp,
                    context.stringResource(MR.strings.action_show_manga),
                    NotificationReceiver.openEntryPendingActivity(context, download.manga.id),
                )
            } else {
                setContentTitle(context.stringResource(MR.strings.om_active) + " · " + active.size)
            }
            setContentText(if (count > 0 && saved == count) context.stringResource(MR.strings.om_finishing) else progress)
            setProgress(count, saved, count <= 0)
            show(Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS)
        }
    }

    private fun NotificationCompat.Builder.prepareProgress() {
        setOngoing(true)
        setSmallIcon(android.R.drawable.stat_sys_download)
        clearActions()
        setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
        addAction(
            R.drawable.ic_pause_24dp,
            context.stringResource(MR.strings.action_pause),
            NotificationReceiver.pauseDownloadsPendingBroadcast(context),
        )
    }

    @Synchronized
    fun onCooldown(delay: Long) {
        with(progressNotificationBuilder) {
            prepareProgress()
            setContentTitle(context.stringResource(MR.strings.om_waiting))
            val seconds = ((delay + 999L) / 1000L).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            setContentText(context.stringResource(MR.strings.or7_wait, seconds))
            setProgress(0, 0, true)
            show(Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS)
        }
    }

    /**
     * Show notification when download is paused.
     */
    @Synchronized
    fun onPaused() {
        with(progressNotificationBuilder) {
            setContentTitle(context.stringResource(MR.strings.chapter_paused))
            setContentText(context.stringResource(MR.strings.download_notifier_download_paused))
            setSmallIcon(R.drawable.ic_pause_24dp)
            setProgress(0, 0, false)
            setOngoing(false)
            clearActions()
            // Open download manager when clicked
            setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
            // Resume action
            addAction(
                R.drawable.ic_play_arrow_24dp,
                context.stringResource(MR.strings.action_resume),
                NotificationReceiver.resumeDownloadsPendingBroadcast(context),
            )
            // Clear action
            addAction(
                R.drawable.ic_close_24dp,
                context.stringResource(MR.strings.action_cancel_all),
                NotificationReceiver.clearDownloadsPendingBroadcast(context),
            )

            show(Notifications.ID_DOWNLOAD_CHAPTER_PROGRESS)
        }

        // Reset initial values
    }

    /**
     * Resets the state once downloads are completed.
     */
    @Synchronized
    fun onComplete() {
        dismissProgress()

        // Reset states to default
    }

    fun onWarning(reason: String, timeout: Long? = null, contentIntent: PendingIntent? = null) {
        val id = if (timeout == null) Notifications.ID_DOWNLOAD_CHAPTER_ERROR else Notifications.ID_DOWNLOAD_QUEUE_SIZE
        alert(reason, timeout = timeout, contentIntent = contentIntent).show(id)
    }

    fun onError(download: Download) {
        val hide = preferences.hideNotificationContent.get()
        val title = if (hide) null else "${download.manga.title}: ${download.chapter.name}"
        val builder = alert(download.failureText(context), title)
        if (!hide) {
            builder.addAction(
                R.drawable.ic_book_24dp,
                context.stringResource(MR.strings.action_show_manga),
                NotificationReceiver.openEntryPendingActivity(context, download.manga.id),
            )
        }
        builder.show(Notifications.ID_DOWNLOAD_CHAPTER_ERROR)
    }

    // NotificationCompat retains expanded text, actions and timeouts between builds.
    // Each event owns a new builder. Both notification layouts use the queue's message.
    private fun alert(
        message: String,
        title: String? = null,
        timeout: Long? = null,
        contentIntent: PendingIntent? = null,
    ) = context.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_ERROR) {
        setContentTitle(title ?: context.stringResource(MR.strings.download_notifier_downloader_title))
        setContentText(message)
        setStyle(NotificationCompat.BigTextStyle().bigText(message))
        setAutoCancel(true)
        setSmallIcon(R.drawable.ic_warning_white_24dp)
        setContentIntent(contentIntent ?: NotificationHandler.openDownloadManagerPendingActivity(context))
        timeout?.let { setTimeoutAfter(it) }
    }
}
