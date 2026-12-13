package eu.kanade.presentation.theme

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Choreographer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import eu.kanade.domain.ui.UiPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.roundToInt

internal data class MotionPolicy(
    val foreground: Boolean = false,
    val interactive: Boolean = true,
    val saving: Boolean = false,
    val lowRam: Boolean = false,
    val scale: Float = 1f,
) {
    val allowed get() = foreground && interactive && !saving && !lowRam && scale.isFinite() && scale > 0f
}

internal enum class Strength(val particles: Float, val speed: Float, val alpha: Float) {
    Off(0f, 0f, 0f), Low(.4f, .6f, .6f), Medium(1f, 1f, 1f), High(1.5f, 1.2f, 1f);

    fun count(base: Int) = (particles * base).roundToInt().coerceIn(0, MotionConfig.CAP)
}

internal val LocalStrength = staticCompositionLocalOf { Strength.Off }

internal object MotionConfig {
    const val CAP = 60
    const val DRIFT = 40f
    const val NEON_ALPHA = .18f
    const val PULSE = 3f
    const val PULSE_MIN = .6f
    const val PETALS = 18
    val petalSize = 6f..14f
    val petalAlpha = .5f.. .8f
    val petalFall = 20f..45f
    val swaySize = 12f..30f
    val swayPeriod = 4f..7f
    val rotation = 20f..60f
    const val GOLD_ALPHA = .25f
    const val BAND = .30f
    const val SWEEP = 6f
    const val REST = 4f
    const val DUST = 12
    val dustSize = 1f..2f
    val dustAlpha = .2f.. .7f
    val dustPeriod = 2f..4f
    data class Wave(val amplitude: Float, val length: Float, val speed: Float, val alpha: Float)
    val waves = arrayOf(Wave(8f, 160f, 24f, .2f), Wave(5f, 220f, -16f, .12f))
    const val STARS = 40
    val starSize = 1f..2.5f
    val starPeriod = 1.5f..4f
    val starAlpha = .15f.. .9f
    val shootingPeriod = 25f..40f
    const val SHOOT = .8f
    const val BLOOM = 30f
    const val BLOOM_ALPHA = .25f
    const val FALLBACK = .13f
}

internal fun particleShares(requests: List<Int>): IntArray {
    val result = IntArray(requests.size)
    var remaining = MotionConfig.CAP
    while (remaining > 0) {
        val before = remaining
        for (index in requests.indices) {
            if (remaining > 0 && result[index] < requests[index]) {
                result[index]++
                remaining--
            }
        }
        if (before == remaining) break
    }
    return result
}

/** One UI-thread frame callback. Only draw scopes observe the time value. */
internal object MotionClock : Choreographer.FrameCallback {
    class Ticket(val request: Int) {
        var count by mutableIntStateOf(0)
    }
    private val tickets = linkedSetOf<Ticket>()
    private var last = 0L
    private var posted = false
    var nanos by mutableLongStateOf(0L)
        private set
    var policy by mutableStateOf(MotionPolicy())
        private set

    fun attach(ticket: Ticket, add: Boolean) {
        if (add) tickets.add(ticket) else tickets.remove(ticket)
        val shares = particleShares(tickets.map { it.request })
        tickets.forEachIndexed { i, slot -> slot.count = shares[i] }
        schedule()
    }

    fun update(value: MotionPolicy) {
        policy = value
        schedule()
    }

    private fun schedule() {
        val run = policy.allowed && tickets.isNotEmpty()
        if (run == posted) return
        posted = run
        if (run) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            Choreographer.getInstance().removeFrameCallback(this)
            last = 0L
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!posted) return
        if (last != 0L) nanos += ((frameTimeNanos - last).coerceIn(0, 100_000_000) / policy.scale).toLong()
        last = frameTimeNanos
        Choreographer.getInstance().postFrameCallback(this)
    }
}

internal class MotionMonitor(private val context: Context) : DefaultLifecycleObserver {
    private val power = context.getSystemService(PowerManager::class.java)
    private val low = context.getSystemService(ActivityManager::class.java).isLowRamDevice
    private val resolver = context.contentResolver
    private var foreground = false

    private fun refresh() {
        MotionClock.update(MotionPolicy(
            foreground, power.isInteractive, power.isPowerSaveMode, low,
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
        ))
    }

    private val events = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    fun install() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) {
        foreground = true
        ContextCompat.registerReceiver(context, events, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        refresh()
    }

    override fun onPause(owner: LifecycleOwner) {
        foreground = false
        refresh()
        context.unregisterReceiver(events)
        resolver.unregisterContentObserver(observer)
    }
}

@Composable
internal fun MotionControls(prefs: UiPreferences) {
    val enabled by prefs.animatedThemes.collectAsState()
    val level by prefs.effectLevel.collectAsState()
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(enabled, role = Role.Switch, onValueChange = prefs.animatedThemes::set),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(MR.strings.omf_effects), Modifier.weight(1f))
            Switch(enabled, onCheckedChange = null)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(MR.strings.omf_off, MR.strings.omf_low, MR.strings.omf_medium, MR.strings.omf_high)
                .forEachIndexed { i, title ->
                    FilterChip(level == i, { prefs.effectLevel.set(i) }, { Text(stringResource(title)) }, enabled = enabled)
                }
        }
        if (enabled && level > 0 && !MotionClock.policy.allowed) Text(stringResource(MR.strings.omf_blocked))
    }
}
