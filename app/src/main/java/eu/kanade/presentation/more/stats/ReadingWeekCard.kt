package eu.kanade.presentation.more.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.MINUTE_MS
import eu.kanade.tachiyomi.ui.reader.ReadingJournal
import eu.kanade.tachiyomi.ui.reader.ReadingWeek
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SectionCard
import tachiyomi.presentation.core.i18n.stringResource
import java.time.format.DateTimeFormatter

@Composable
internal fun LazyItemScope.ReadingWeekCard() {
    val context = LocalContext.current
    var week by remember { mutableStateOf(ReadingJournal.week(context)) }
    var goal by remember { mutableIntStateOf(ReadingJournal.goal(context)) }
    var enabled by remember { mutableStateOf(ReadingJournal.enabled(context)) }
    var revision by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val recordLabel = stringResource(MR.strings.omr_record)
    SectionCard(MR.strings.omr_week) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(MR.strings.omr_total, (week.total / MINUTE_MS).toInt()),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(MR.strings.omr_streak, week.streak),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium,
            )
            if (week.total == 0L) {
                Text(stringResource(MR.strings.omr_no_data))
            } else {
                WeekBars(week)
            }
            Text(
                stringResource(MR.strings.omr_goal, (week.today / MINUTE_MS).toInt(), goal),
                style = MaterialTheme.typography.titleMedium,
            )
            LinearProgressIndicator(progress = { week.goalProgress(goal) }, modifier = Modifier.fillMaxWidth())
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (minutes in listOf(10, 20, 30, 45, 60)) {
                    FilterChip(
                        selected = goal == minutes,
                        onClick = {
                            ReadingJournal.setGoal(context, minutes)
                            goal = minutes
                        },
                        label = { Text(stringResource(MR.strings.minute_short, minutes)) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(recordLabel, Modifier.weight(1f))
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        ReadingJournal.setEnabled(context, it)
                        enabled = it
                    },
                    modifier = Modifier.semantics { contentDescription = recordLabel },
                )
            }
            Text(
                stringResource(MR.strings.omr_method),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            MonthlySummary(goal, revision)
            TextButton(onClick = { confirm = true }) { Text(stringResource(MR.strings.omr_clear)) }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(MR.strings.omr_clear)) },
            text = { Text(stringResource(MR.strings.omr_clear_hint)) },
            confirmButton = {
                TextButton(onClick = {
                    ReadingJournal.clear(context)
                    revision++
                    week = ReadingJournal.week(context)
                    confirm = false
                }) { Text(stringResource(MR.strings.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}

@Composable
private fun WeekBars(week: ReadingWeek) {
    val locale = LocalConfiguration.current.locales[0]
    val dayName = remember(locale) { DateTimeFormatter.ofPattern("EEEEE", locale) }
    val spokenDate = remember(locale) { DateTimeFormatter.ofPattern("EEEE d MMMM", locale) }
    val peak = week.days.maxOf { it.millis }.coerceAtLeast(MINUTE_MS)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        for (day in week.days) {
            val minutes = (day.millis / MINUTE_MS).toInt()
            val label = spokenDate.format(day.date) + " · " + stringResource(MR.strings.minute_short, minutes)
            val today = day.date == week.days.last().date
            val barColor = when {
                day.millis == 0L -> MaterialTheme.colorScheme.outlineVariant
                today -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Column(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(minutes.toString(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Box(
                    Modifier.width(16.dp)
                        .height((4f + 76f * day.millis / peak).dp)
                        .background(barColor, MaterialTheme.shapes.small),
                )
                Text(
                    dayName.format(day.date),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
