package eu.kanade.tachiyomi.data.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.release.model.Release
import tachiyomi.i18n.MR

internal class AppUpdateNotifier(private val context: Context) {
    private fun builder() = context.notificationBuilder(Notifications.CHANNEL_APP_UPDATE).apply {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN_UPDATES
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        setContentIntent(PendingIntent.getActivity(context, 210, intent, PendingIntent.FLAG_IMMUTABLE))
        setSmallIcon(android.R.drawable.stat_sys_download_done)
        setAutoCancel(true)
    }

    fun available(release: Release): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        context.notify(
            Notifications.ID_APP_UPDATE_PROMPT,
            builder().setContentTitle(context.stringResource(MR.strings.update_check_notification_update_available))
                .setContentText("Orpheus Manga ${release.version}").build(),
        )
        return true
    }

    fun downloading(percent: Int) = builder().apply {
        setContentTitle(context.stringResource(MR.strings.app_name))
        setContentText(
            context.stringResource(
                if (percent == 100) MR.strings.up_verifying else MR.strings.update_check_notification_download_in_progress,
            ),
        )
        setOngoing(true)
        setAutoCancel(false)
        setOnlyAlertOnce(true)
        setSmallIcon(android.R.drawable.stat_sys_download)
        setProgress(100, percent.coerceIn(0, 100), percent < 0 || percent == 100)
        addAction(
            R.drawable.ic_close_24dp,
            context.stringResource(MR.strings.action_cancel),
            NotificationReceiver.cancelDownloadAppUpdatePendingBroadcast(context),
        )
    }.build()

    fun ready(release: Release) {
        context.notify(
            Notifications.ID_APP_UPDATE_PROMPT,
            builder().setContentTitle("Orpheus Manga ${release.version}")
                .setContentText(context.stringResource(MR.strings.up_ready)).build(),
        )
    }

    fun failed() {
        context.notify(
            Notifications.ID_APP_UPDATE_ERROR,
            builder().setContentTitle(context.stringResource(MR.strings.app_name))
                .setContentText(context.stringResource(MR.strings.up_download_error)).build(),
        )
    }

    fun clearResults() {
        context.cancelNotification(Notifications.ID_APP_UPDATE_PROMPT)
        context.cancelNotification(Notifications.ID_APP_UPDATE_ERROR)
    }

    companion object {
        const val OPEN_UPDATES = "com.kronosera.orpheusmanga.SHOW_APP_UPDATES"
    }
}
