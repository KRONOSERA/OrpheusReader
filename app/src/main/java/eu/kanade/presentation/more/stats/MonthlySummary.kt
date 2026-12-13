package eu.kanade.presentation.more.stats

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.ReadingJournal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun MonthlySummary(goal: Int, revision: Int) {
    val context = LocalContext.current
    val report = remember(goal, revision) { ReadingJournal.month(context, goal) }
    if (report.minutes < 1) return
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<Boolean?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null && uri.scheme == "content") scope.launch {
            saved = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                        it.write(report.csv().encodeToByteArray())
                    }
                }.isSuccess
            }
        }
    }
    HorizontalDivider()
    Text(stringResource(MR.strings.o2_monthly), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(MR.strings.o2_activity, report.active, report.minutes.toInt()))
    Text(stringResource(MR.strings.o2_habit, report.average.toInt(), report.reached))
    Text(stringResource(MR.strings.o2_best, report.best))
    val delta = if (report.difference > 0) "+" + report.difference else report.difference.toString()
    Text(stringResource(MR.strings.o2_delta, delta))
    listOfNotNull(
        MR.strings.o2_badge_week.takeIf { report.best >= 7 },
        MR.strings.o2_badge_hours.takeIf { report.minutes >= 600 },
        MR.strings.o2_badge_goal.takeIf { report.reached >= 10 },
    ).forEach { title ->
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
            Text("★  " + stringResource(title), Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
    OutlinedButton(onClick = {
        try { export.launch("Orpheus-${report.days.last().date}.csv") } catch (_: Exception) { saved = false }
    }) { Text(stringResource(MR.strings.o2_report)) }
    saved?.let { Text(stringResource(if (it) MR.strings.o2_report_ok else MR.strings.o2_report_failed)) }
}
