package eu.kanade.tachiyomi.data.download

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.notification.NotificationHandler
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.preference.Preference

class DownloadNotifierTest {
    @Test
    fun expandedChapterFailureReplacesPreviousWifiWarning() {
        val context = mockk<Context>()
        val preferences = mockk<SecurityPreferences>()
        val hidden = mockk<Preference<Boolean>>()
        every { preferences.hideNotificationContent } returns hidden
        every { hidden.get() } returns true
        val download = mockk<Download>()
        val warning = "Only on Wi-Fi"
        val failure = "Page 15 · Could not verify the saved copy"
        val builders = mutableListOf<NotificationCompat.Builder>()
        val hooks = arrayOf(
            "eu.kanade.tachiyomi.util.system.NotificationExtensionsKt",
            "eu.kanade.tachiyomi.data.download.QueueDiagnosticsKt",
            "tachiyomi.core.common.i18n.LocalizeKt",
        )
        mockkStatic(*hooks)
        mockkObject(NotificationHandler)
        try {
            every { context.stringResource(any()) } returns "Downloads"
            every { download.failureText(context) } returns failure
            every { NotificationHandler.openDownloadManagerPendingActivity(context) } returns mockk<PendingIntent>()
            every { context.notify(any<Int>(), any<Notification>()) } returns Unit
            every { context.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_ERROR, any()) } answers {
                val builder = mockk<NotificationCompat.Builder>(relaxed = true)
                builders += builder
                lastArg<NotificationCompat.Builder.() -> Unit>().invoke(builder)
                builder
            }
            val notifier = DownloadNotifier(context, preferences)
            notifier.onWarning(warning)
            notifier.onError(download)
            assertEquals(2, builders.size)
            val style = NotificationCompat.BigTextStyle::class.java.getDeclaredField("mBigText")
            style.isAccessible = true
            for ((index, message) in listOf(warning, failure).withIndex()) {
                val builder = builders[index]
                verify(exactly = 1) { builder.setContentText(message) }
                verify(exactly = 1) {
                    builder.setStyle(match { it is NotificationCompat.BigTextStyle && style.get(it) == message })
                }
            }
            verify(exactly = 2) { context.notify(Notifications.ID_DOWNLOAD_CHAPTER_ERROR, any<Notification>()) }
        } finally {
            unmockkObject(NotificationHandler)
            unmockkStatic(*hooks)
        }
    }
}
