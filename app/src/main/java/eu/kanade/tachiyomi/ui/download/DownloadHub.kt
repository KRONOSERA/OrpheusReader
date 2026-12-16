package eu.kanade.tachiyomi.ui.download

import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import eu.kanade.tachiyomi.data.download.transferStats
import eu.kanade.tachiyomi.util.system.activeNetworkState
import kotlinx.coroutines.delay
import tachiyomi.domain.download.service.DownloadPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.foundation.layout.navigationBarsPadding
import eu.kanade.presentation.util.Screen
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.Downloader
import eu.kanade.tachiyomi.data.download.FailureCode
import eu.kanade.tachiyomi.data.download.Issue
import eu.kanade.tachiyomi.data.download.QueueGroup
import eu.kanade.tachiyomi.data.download.canRepairImages
import eu.kanade.tachiyomi.data.download.diagnosticText
import eu.kanade.tachiyomi.data.download.imageNotFound
import eu.kanade.tachiyomi.data.download.pendingNumbers
import eu.kanade.tachiyomi.data.download.failureText
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private data class QueueRow(val item: Download, val state: Download.State, val position: Int, val reason: FailureCode?)

private fun DownloadManager.observeRows() = queueState.flatMapLatest { queue ->
    if (queue.isEmpty()) {
        flowOf(emptyList<QueueRow>())
    } else {
        combine(queue.map { it.statusFlow }) { statuses ->
            queue.mapIndexed { index, download -> QueueRow(download, statuses[index], index + 1, download.failure) }
                .filter { QueueGroup.ALL.includes(it.state) }
        }
    }
}.flowOn(Dispatchers.Default)

private val QueueGroup.title
    get() = when (this) {
        QueueGroup.ALL -> MR.strings.om_all
        QueueGroup.ACTIVE -> MR.strings.om_active
        QueueGroup.WAITING -> MR.strings.om_waiting
        QueueGroup.FAILED -> MR.strings.om_failed
    }

internal object QueueToolsScreen : Screen() {
    @Composable
    override fun Content() = DownloadHub()
}

@Composable
private fun DownloadHub() {
    val manager = remember { Injekt.get<DownloadManager>() }
    val nav = LocalNavigator.currentOrThrow
    val context = LocalContext.current
    val prefs = remember { Injekt.get<DownloadPreferences>() }
    val restore by manager.restoreState.collectAsState()
    val rows by remember { manager.observeRows() }.collectAsState(initial = null)
    val running by remember { manager.isDownloaderRunning }.collectAsState(initial = manager.isRunning)
    val finished by manager.completed.collectAsState()
    var group by rememberSaveable { mutableStateOf(QueueGroup.ALL) }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun resume(action: () -> Unit) {
        val state = context.activeNetworkState()
        if (prefs.downloadOnlyOverWifi.get() && state.isOnline && !state.isWifi) confirm = action else action()
    }
    if (confirm != null) {
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(stringResource(MR.strings.or7_wifi)) },
            confirmButton = {
                TextButton(onClick = {
                    prefs.downloadOnlyOverWifi.set(false)
                    confirm?.invoke()
                    confirm = null
                }) { Text(stringResource(MR.strings.or7_allow)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(MR.strings.action_cancel)) } },
        )
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(MR.strings.om22_tools),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            IconButton(onClick = { nav.pop() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(MR.strings.action_webview_back))
            }
        }
        val snapshot = rows
        if (restore == Downloader.RestoreState.FAILED) {
            Text(stringResource(MR.strings.om_restore_error))
            Button(onClick = manager::retryRestore) { Text(stringResource(MR.strings.action_retry)) }
            return@Column
        }
        if (snapshot == null || restore == Downloader.RestoreState.LOADING) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        val groups = remember(snapshot) {
            QueueGroup.entries.associateWith { filter -> snapshot.filter { filter.includes(it.state) } }
        }
        val active = groups.getValue(QueueGroup.ACTIVE)
        val failed = groups.getValue(QueueGroup.FAILED)
        val visible = groups.getValue(group)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(QueueGroup.entries.toList()) { filter ->
                FilterChip(
                    selected = !showCompleted && group == filter,
                    onClick = { group = filter; showCompleted = false },
                    label = { Text(stringResource(filter.title) + "  " + groups.getValue(filter).size) },
                )
            }
            item {
                FilterChip(
                    selected = showCompleted, onClick = { showCompleted = true },
                    label = { Text(stringResource(MR.strings.or7_done) + "  " + finished.size) },
                )
            }
        }
        androidx.compose.runtime.key(group, showCompleted) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                if (showCompleted) {
                    if (finished.isEmpty()) {
                        item { EmptyDownloads(stringResource(MR.strings.or7_empty)) }
                    } else {
                        item {
                            Text(stringResource(MR.strings.or7_recent), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = manager::clearCompleted) { Text(stringResource(MR.strings.or7_clear)) }
                        }
                        items(finished, key = { it.chapter.id }) { record ->
                            Surface(
                                onClick = { nav.push(MangaScreen(record.manga.id)) },
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.large,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MangaCover.Book(data = record.manga.asMangaCover(), modifier = Modifier.width(56.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(record.manga.title, style = MaterialTheme.typography.titleMedium)
                                        Text(record.chapter.name + " · " + record.source, style = MaterialTheme.typography.bodySmall)
                                        if (record.bytes > 0) Text(
                                            stringResource(MR.strings.or7_saved, Formatter.formatShortFileSize(context, record.bytes)),
                                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item("planner") { QueuePlanner(manager, snapshot.isNotEmpty()) }
                    if (snapshot.isNotEmpty()) {
                        item("controls") {
                            if (active.isNotEmpty()) TotalRate(active)
                            val action = when {
                                running -> MR.strings.action_pause
                                failed.isNotEmpty() -> MR.strings.om_retry
                                else -> MR.strings.action_resume
                            }
                            Button(
                                onClick = {
                                    if (running) manager.pauseDownloads()
                                    else resume { manager.startDownloads() }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(action)) }
                        }
                    }
                    if (visible.isEmpty()) {
                        item {
                            EmptyDownloads(stringResource(when (group) {
                                QueueGroup.ALL -> MR.strings.om_empty_queue
                                QueueGroup.ACTIVE -> MR.strings.om_empty_active
                                QueueGroup.WAITING -> MR.strings.om_empty_waiting
                                QueueGroup.FAILED -> MR.strings.om_empty_failed
                            }))
                        }
                    } else {
                        if (group == QueueGroup.FAILED) {
                            val repairCount = failed.count { it.item.canRepairImages() }
                            if (repairCount > 0) item("repair") {
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { resume { manager.retryMissingImages() } },
                                ) { Text(stringResource(MR.strings.or8_bulk, repairCount)) }
                                Text(stringResource(MR.strings.or8_help), style = MaterialTheme.typography.bodySmall)
                            }
                            item("export") { ExportIssues(failed) }
                        }
                        items(visible, key = { it.item.chapter.id }) { row ->
                            QueueCard(row, manager, { action -> resume(action) }) {
                                nav.push(MangaScreen(row.item.manga.id))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDownloads(message: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 48.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TotalRate(rows: List<QueueRow>) {
    val context = LocalContext.current
    val speed by produceState(0L, rows) {
        var before = rows.sumOf { it.item.receivedBytes.get() }
        var start = SystemClock.elapsedRealtime()
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val bytes = rows.sumOf { it.item.receivedBytes.get() }
            value = transferStats(bytes - before, now - start, 0, 0).bytesPerSecond
            before = bytes
            start = now
        }
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
        Text(
            stringResource(MR.strings.or7_total, rows.size, stringResource(MR.strings.o2_rate, Formatter.formatShortFileSize(context, speed))),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun QueueCard(row: QueueRow, manager: DownloadManager, resume: (() -> Unit) -> Unit, open: () -> Unit) {
    val item = row.item
    val held by item.held.collectAsState()
    val until by item.deferredUntil.collectAsState()
    val context = LocalContext.current
    var confirm by remember(item) { mutableStateOf<String?>(null) }
    confirm?.let { directory ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(MR.strings.or7_legacy)) },
            text = { Text(stringResource(MR.strings.or7_check) + "\n\n" + item.chapter.name + "\n" + directory) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    resume { manager.confirmFolder(item, directory) }
                }) { Text(stringResource(MR.strings.or7_adopt)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(MR.strings.action_cancel)) } },
        )
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = open).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MangaCover.Book(data = item.manga.asMangaCover(), modifier = Modifier.width(60.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(item.manga.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        item.chapter.name + " · " + item.source.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    val saved by remember(item) { item.savedProgress }.collectAsState(item.savedPages)
                    val ready = if (saved.total == 0) item.savedNames.size else saved.ready
                    val total = if (saved.total == 0) item.knownPageCount ?: 0 else saved.total
                    if (total > 0) {
                        val progress = (ready.toFloat() / total).coerceIn(0f, 1f)
                        Text("$ready/$total", style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                    when {
                        held -> Text(stringResource(MR.strings.or7_pause), color = MaterialTheme.colorScheme.primary)
                        row.state == Download.State.ERROR -> Text(
                            if (item.httpStatus == 429) stringResource(MR.strings.or7_exhausted) else item.failureText(context),
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                        )
                        row.state == Download.State.DOWNLOADING -> {
                            Text(
                                if (saved.percent == 100) stringResource(MR.strings.om_finishing)
                                else stringResource(MR.strings.om_active) + " · ${saved.percent}%",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            RateLabel(item)
                        }
                        until > 0L -> {
                            val seconds by produceState(0, until) {
                                do {
                                    value = ((until - System.currentTimeMillis() + 999L) / 1000L)
                                        .coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
                                    if (value > 0) delay(1000)
                                } while (value > 0)
                            }
                            Text(stringResource(MR.strings.or7_wait, seconds), style = MaterialTheme.typography.bodySmall)
                        }
                        else -> Text(stringResource(MR.strings.om_waiting), color = MaterialTheme.colorScheme.primary)
                    }
                    if (item.savedBytes > 0) Text(
                        stringResource(MR.strings.or7_saved, Formatter.formatShortFileSize(context, item.savedBytes)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (held || row.state == Download.State.ERROR) {
                    TextButton(onClick = { resume { manager.resumeOne(item) } }) {
                        Text(stringResource(if (held) MR.strings.action_resume else MR.strings.action_retry))
                    }
                } else {
                    TextButton(onClick = { manager.pauseOne(item) }) { Text(stringResource(MR.strings.action_pause)) }
                }
                if (row.state == Download.State.ERROR && item.imageNotFound) {
                    if (item.savedNames.isNotEmpty() && item.stageBase != null) {
                        TextButton(onClick = { item.previewSaved(context) }) {
                            Text(stringResource(MR.strings.or8_read))
                        }
                    }
                    for (number in item.pendingNumbers(8)) {
                        TextButton(onClick = { item.checkOnline(context, number) }) {
                            Text(stringResource(MR.strings.or8_check, number))
                        }
                    }
                }
                if (row.position > 1 && row.state != Download.State.DOWNLOADING) {
                    TextButton(onClick = { manager.prioritize(item) }) { Text(stringResource(MR.strings.or7_next)) }
                }
                item.legacyCandidate?.takeIf { row.state == Download.State.ERROR }?.let { candidate ->
                    TextButton(onClick = { confirm = candidate }) { Text(stringResource(MR.strings.or7_legacy)) }
                }
            }
        }
    }
}

@Composable
private fun ExportIssues(failed: List<QueueRow>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val report = diagnosticText(
                failed.map {
                    val download = it.item
                    Issue(
                        it.position,
                        it.reason ?: FailureCode.OTHER,
                        if (download.pages == null) download.savedNames.size else download.downloadedImages,
                        download.knownPageCount,
                        download.failedPage,
                        download.httpStatus,
                    )
                },
            )
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                            .bufferedWriter().use { it.write(report) }
                    }
                    context.toast(MR.strings.om_exported)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    context.toast(MR.strings.om_export_error)
                }
            }
        }
    }
    OutlinedButton(
        onClick = { launcher.launch("Orpheus-download-errors.txt") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(MR.strings.om_export)) }
}
