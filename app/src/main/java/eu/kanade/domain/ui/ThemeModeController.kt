package eu.kanade.domain.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.setAppCompatDelegateThemeMode
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Only one receiver per process. No alarms, background work or clock polling. */
internal class ThemeModeController(
    private val context: Context,
    private val prefs: UiPreferences,
) : DefaultLifecycleObserver {
    private var foreground = false
    private var listening = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    fun start(owner: LifecycleOwner) {
        refresh()
        owner.lifecycle.addObserver(this)
        combine(prefs.themeMode.changes(), prefs.themeSchedule.changes()) { mode, schedule -> mode to schedule }
            .distinctUntilChanged()
            .onEach { refresh() }
            .launchIn(owner.lifecycleScope)
    }

    override fun onStart(owner: LifecycleOwner) {
        foreground = true
        refresh()
    }

    override fun onStop(owner: LifecycleOwner) {
        foreground = false
        listen(false)
    }

    private fun refresh() {
        val mode = prefs.themeMode.get()
        setAppCompatDelegateThemeMode(prefs.themeSchedule.get().effectiveMode(mode))
        listen(foreground && mode == ThemeMode.SCHEDULED)
    }

    private fun listen(enabled: Boolean) {
        if (listening == enabled) return
        if (enabled) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            context.unregisterReceiver(receiver)
        }
        listening = enabled
    }
}
