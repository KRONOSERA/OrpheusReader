package eu.kanade.tachiyomi.ui.download

import android.app.TimePickerDialog
import android.os.SystemClock
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.tachiyomi.data.download.*
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.time.ZonedDateTime
import java.util.Date

@Composable
internal fun QueuePlanner(manager: DownloadManager, hasItems: Boolean) {
    val context = LocalContext.current
    val nav = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val preference = remember { Injekt.get<DownloadPreferences>().downloadOnlyOverWifi }
    val wifi by preference.collectAsState()
    val time by remember(context) { DownloadJob.scheduledAt(context) }.collectAsState(initial = null)
    var plan by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(wifi, { preference.set(!wifi) }, { Text(stringResource(MR.strings.o2_wifi)) })
        if (hasItems) AssistChip({ plan = true }, { Text(stringResource(MR.strings.o2_later)) })
        AssistChip({ nav.push(SettingsScreen(SettingsScreen.Destination.DataAndStorage)) },
            { Text(stringResource(MR.strings.o2_disk)) })
    }
    time?.let { at ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
            Text(stringResource(MR.strings.o2_planned, date.format(Date(at))), Modifier.weight(1f))
            TextButton(onClick = { DownloadJob.stop(context) }) { Text(stringResource(MR.strings.o2_cancelplan)) }
        }
    }
    if (failed) Text(stringResource(MR.strings.o2_schedule_error), color = MaterialTheme.colorScheme.error)
    if (plan) AlertDialog(
        onDismissRequest = { plan = false },
        title = { Text(stringResource(MR.strings.o2_later)) },
        text = { Text(stringResource(MR.strings.o2_laterhint)) },
        confirmButton = { TextButton(onClick = { plan = false; choosing = true }) { Text(stringResource(MR.strings.o2_later)) } },
        dismissButton = { TextButton(onClick = { plan = false }) { Text(stringResource(MR.strings.action_cancel)) } },
    )
    if (choosing) DisposableEffect(context) {
        val initial = ZonedDateTime.now().plusHours(1)
        val dialog = TimePickerDialog(context, { _, hour, minute ->
            val at = nextDownload(ZonedDateTime.now(), hour, minute)
            failed = false
            if (manager.queueState.value.isNotEmpty()) scope.launch {
                try {
                    if (manager.isRunning) manager.pauseDownloads()
                    DownloadJob.schedule(context.applicationContext, at.toInstant().toEpochMilli())
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    failed = true
                }
            }
        }, initial.hour, initial.minute, DateFormat.is24HourFormat(context))
        dialog.setOnDismissListener { choosing = false }
        dialog.show()
        onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
    }
}

@Composable
internal fun RateLabel(item: Download) {
    val context = LocalContext.current
    var remaining by remember(item) { mutableStateOf<Long?>(null) }
    val stats by produceState(TransferStats(0, null), item) {
        val started = SystemClock.elapsedRealtime()
        val baseline = item.progress
        var mark = started
        var bytes = item.receivedBytes.get()
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val current = item.receivedBytes.get()
            val total = item.knownPageCount
            remaining = if (total != null && item.expectedBytes.size == total) {
                (item.expectedBytes.values.sum() - item.savedBytes - item.bytesInFlight.get()).coerceAtLeast(0)
            } else null
            val speed = transferStats(current - bytes, now - mark, 0, 0)
            val eta = transferStats(current, now - started, baseline, item.progress)
            value = speed.copy(secondsLeft = eta.secondsLeft)
            mark = now
            bytes = current
        }
    }
    if (stats.bytesPerSecond > 0) {
        val rate = stringResource(MR.strings.o2_rate, Formatter.formatShortFileSize(context, stats.bytesPerSecond))
        val suffix = stats.secondsLeft?.let { " · " + stringResource(MR.strings.o2_eta, it) }.orEmpty()
        Text(rate + suffix, style = MaterialTheme.typography.bodySmall)
    }
    remaining?.takeIf { it > 0L }?.let {
        Text(
            stringResource(MR.strings.or7_left, Formatter.formatShortFileSize(context, it)),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
