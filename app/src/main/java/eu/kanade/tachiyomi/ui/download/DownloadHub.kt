package eu.kanade.tachiyomi.ui.download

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
import androidx.compose.material.icons.outlined.Tune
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
import eu.kanade.tachiyomi.data.download.diagnosticText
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

private val FailureCode.description
    get() = when (this) {
        FailureCode.STORAGE -> MR.strings.om_storage
        FailureCode.NO_SPACE -> MR.strings.download_insufficient_space
        FailureCode.TIMEOUT -> MR.strings.om_timeout
        FailureCode.CONNECTION -> MR.strings.om_connection
        FailureCode.EMPTY -> MR.strings.page_list_empty_error
        FailureCode.INCOMPLETE -> MR.strings.om_incomplete
        FailureCode.INPUT_OUTPUT -> MR.strings.om_io
        FailureCode.INTERRUPTED -> MR.strings.om_interrupted
        FailureCode.OTHER -> MR.strings.download_notifier_unknown_error
    }

@Composable
internal fun DownloadHub() {
    val manager = remember { Injekt.get<DownloadManager>() }
    val nav = LocalNavigator.currentOrThrow
    val restore by manager.restoreState.collectAsState()
    val rows by remember { manager.observeRows() }.collectAsState(initial = null)
    val running by remember { manager.isDownloaderRunning }.collectAsState(initial = manager.isRunning)
    var group by rememberSaveable { mutableStateOf(QueueGroup.ALL) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(MR.strings.pref_category_downloads),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            IconButton(onClick = { nav.push(DownloadQueueScreen) }) {
                Icon(Icons.Outlined.Tune, stringResource(MR.strings.om_organize))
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
        QueuePlanner(manager, snapshot.isNotEmpty())
        val groups = remember(snapshot) {
            QueueGroup.entries.associateWith { filter -> snapshot.filter { filter.includes(it.state) } }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(QueueGroup.entries.toList()) { filter ->
                FilterChip(
                    selected = group == filter,
                    onClick = { group = filter },
                    label = { Text(stringResource(filter.title) + "  " + groups.getValue(filter).size) },
                )
            }
        }
        val failed = groups.getValue(QueueGroup.FAILED)
        if (snapshot.isNotEmpty()) {
            val action = when {
                running -> MR.strings.action_pause
                failed.isNotEmpty() -> MR.strings.om_retry
                else -> MR.strings.action_resume
            }
            Button(
                onClick = { if (running) manager.pauseDownloads() else manager.startDownloads() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(action)) }
        }
        val visible = groups.getValue(group)
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(
                        when (group) {
                            QueueGroup.ALL -> MR.strings.om_empty_queue
                            QueueGroup.ACTIVE -> MR.strings.om_empty_active
                            QueueGroup.WAITING -> MR.strings.om_empty_waiting
                            QueueGroup.FAILED -> MR.strings.om_empty_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            if (group == QueueGroup.FAILED) ExportIssues(failed)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(visible, key = { it.item.chapter.id }) { row ->
                    QueueCard(row) { nav.push(MangaScreen(row.item.manga.id)) }
                }
            }
        }
    }
}

@Composable
private fun QueueCard(row: QueueRow, open: () -> Unit) {
    val item = row.item
    Surface(
        onClick = open,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MangaCover.Book(data = item.manga.asMangaCover(), modifier = Modifier.width(60.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.manga.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    item.chapter.name + " · " + item.source.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                when (row.state) {
                    Download.State.ERROR -> Text(
                        stringResource((row.reason ?: FailureCode.OTHER).description),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Download.State.DOWNLOADING -> {
                        val percent by remember(item) { item.progressFlow }.collectAsState(item.progress)
                        Text(
                            stringResource(MR.strings.om_active) + " · " + percent.coerceIn(0, 100) + "%",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        RateLabel(item)
                        LinearProgressIndicator(
                            progress = { percent.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> Text(stringResource(MR.strings.om_waiting), color = MaterialTheme.colorScheme.primary)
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
                    Issue(it.position, it.reason ?: FailureCode.OTHER, it.item.downloadedImages, it.item.pages?.size)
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
