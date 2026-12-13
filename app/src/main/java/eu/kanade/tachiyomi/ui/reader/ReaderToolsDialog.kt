package eu.kanade.tachiyomi.ui.reader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableIntStateOf
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun ReaderToolsDialog(
    state: ReaderViewModel.State,
    session: ReaderSession,
    preferences: ReaderPreferences,
    mode: ReadingMode,
    onMode: (ReadingMode) -> Unit,
    start: (Int) -> Unit,
    privateReading: Boolean,
    dismiss: () -> Unit,
    jump: (Int) -> Unit,
) {
    val manga = state.manga
    val chapter = state.currentChapter?.chapter
    val total = state.totalPages
    val current = state.currentPage
    var input by remember(chapter?.id) { mutableStateOf("") }
    val index = pageIndex(input, total)
    val context = LocalContext.current
    var remaining by remember { mutableStateOf(session.remaining) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(MR.strings.omr_tools)) },
        confirmButton = {
            TextButton(onClick = dismiss) { Text(stringResource(MR.strings.action_close)) }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (current in 1..total && manga != null && chapter != null && !state.isLoadingAdjacentChapter) {
                    Text(
                        stringResource(MR.strings.omr_position, current, total),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    LinearProgressIndicator(progress = { current.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(12) },
                        label = { Text(stringResource(MR.strings.omr_page)) },
                        modifier = Modifier.fillMaxWidth(),
                        isError = input.isNotEmpty() && index == null,
                        supportingText = {
                            if (input.isNotEmpty() && index == null) Text(stringResource(MR.strings.omr_range, total))
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { index?.let(jump) }),
                        singleLine = true,
                    )
                    Button(
                        enabled = index != null,
                        onClick = { index?.let(jump) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(MR.strings.omr_jump)) }
                    val paceStore = remember { context.getSharedPreferences("orpheus_pace", 0) }
                    val key = "pace-${manga.id}"
                    var seconds by remember(key, privateReading) {
                        mutableIntStateOf(if (privateReading) 15 else paceStore.getInt(key, 15)
                            .takeIf { it in ReadingPace.choices } ?: 15)
                    }
                    val scrolling = state.viewer is eu.kanade.tachiyomi.ui.reader.viewer.webtoon.WebtoonViewer
                    Text(stringResource(MR.strings.o2_pace), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(if (scrolling) MR.strings.o2_hint_scroll else MR.strings.o2_hint_page))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReadingPace.choices.forEach { value ->
                            FilterChip(value == seconds, { seconds = value },
                                { Text(stringResource(MR.strings.o2_seconds, value)) })
                        }
                    }
                    if (!scrolling) {
                        Text(stringResource(MR.strings.o2_estimate, ReadingPace(seconds).minutes(current, total)))
                    }
                    Text(stringResource(MR.strings.o2_end), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = {
                        if (!privateReading) paceStore.edit().putInt(key, seconds).apply()
                        start(seconds)
                    }, enabled = scrolling || current < total) { Text(stringResource(MR.strings.o2_start)) }
                    Text(stringResource(MR.strings.o2_profile), style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReadingMode.entries.filterNot { it == ReadingMode.DEFAULT }.forEach { choice ->
                            FilterChip(mode == choice, { onMode(choice) }, { Text(stringResource(choice.stringRes)) })
                        }
                    }
                    val full by preferences.fullscreen.collectAsState()
                    val volume by preferences.readWithVolumeKeys.collectAsState()
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(full, { preferences.fullscreen.set(!full) }, { Text(stringResource(MR.strings.o2_immersive)) })
                        FilterChip(volume, { preferences.readWithVolumeKeys.set(!volume) }, { Text(stringResource(MR.strings.o2_volume)) })
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            val sharp by preferences.sharpen.collectAsState()
                            FilterChip(sharp, { preferences.sharpen.set(!sharp) }, { Text(stringResource(MR.strings.o2_sharp)) })
                        }
                    }
                    if (privateReading) {
                        Text(stringResource(MR.strings.omr_private), style = MaterialTheme.typography.bodySmall)
                    } else {
                        val key = remember(manga.id, chapter.id) {
                            ReadingJournal.chapterKey(manga.source, manga.url, chapter.url)
                        }
                        var marks by remember(key) { mutableStateOf(ReadingJournal.pages(context, key)) }
                        OutlinedButton(
                            onClick = { marks = ReadingJournal.togglePage(context, key, current) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(if (current in marks) MR.strings.omr_remove else MR.strings.omr_save))
                        }
                        if (marks.any { it in 1..total }) {
                            Text(stringResource(MR.strings.omr_saved), style = MaterialTheme.typography.labelLarge)
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (page in marks.filter { it in 1..total }) {
                                    AssistChip(
                                        onClick = { jump(page - 1) },
                                        label = { Text(stringResource(MR.strings.omr_page_n, page)) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(stringResource(MR.strings.omr_unavailable))
                }
                Text(
                    stringResource(MR.strings.omr_session, (session.elapsed / MINUTE_MS).toInt()),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    remaining?.let { stringResource(MR.strings.omr_left, ((it + MINUTE_MS - 1) / MINUTE_MS).toInt()) }
                        ?: stringResource(MR.strings.omr_reminder),
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (minutes in listOf(0, 15, 30, 60)) {
                        AssistChip(
                            onClick = {
                                session.schedule(minutes)
                                remaining = session.remaining
                            },
                            label = {
                                Text(
                                    if (minutes == 0) stringResource(MR.strings.off)
                                    else stringResource(MR.strings.minute_short, minutes),
                                )
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
internal fun BreakReminder(session: ReaderSession) {
    AlertDialog(
        onDismissRequest = { session.schedule(0) },
        title = { Text(stringResource(MR.strings.omr_break)) },
        text = { Text(stringResource(MR.strings.omr_break_hint)) },
        confirmButton = {
            TextButton(onClick = { session.schedule(0) }) { Text(stringResource(MR.strings.action_resume)) }
        },
        dismissButton = {
            TextButton(onClick = { session.schedule(5) }) { Text(stringResource(MR.strings.omr_snooze)) }
        },
    )
}
