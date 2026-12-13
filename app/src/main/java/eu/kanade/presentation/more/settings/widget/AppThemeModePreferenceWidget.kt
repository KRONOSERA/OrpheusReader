package eu.kanade.presentation.more.settings.widget

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.ThemeMode
import eu.kanade.domain.ui.model.ThemeSchedule
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import java.util.Calendar

private val options = listOf(
    listOf(ThemeMode.SYSTEM to MR.strings.theme_system, ThemeMode.SCHEDULED to MR.strings.omt_schedule),
    listOf(ThemeMode.LIGHT to MR.strings.theme_light, ThemeMode.DARK to MR.strings.theme_dark),
)

@Composable
internal fun AppThemeModePreferenceWidget(preferences: UiPreferences) {
    val mode by preferences.themeMode.collectAsState()
    val schedule by preferences.themeSchedule.collectAsState()
    BasePreferenceWidget(
        subcomponent = {
            Column(Modifier.fillMaxWidth().padding(horizontal = PrefsHorizontalPadding)) {
                options.forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (choice, label) ->
                            FilterChip(
                                modifier = Modifier.weight(1f),
                                selected = choice == mode,
                                onClick = { preferences.themeMode.set(choice) },
                                label = {
                                    Text(stringResource(label), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                                },
                            )
                        }
                    }
                }
                if (mode == ThemeMode.SCHEDULED) {
                    ScheduleControls(schedule, preferences.themeSchedule::set)
                }
            }
        },
    )
}

@Composable
private fun ScheduleControls(schedule: ThemeSchedule, update: (ThemeSchedule) -> Unit) {
    val context = LocalContext.current
    var editingLight by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val formatter = DateFormat.getTimeFormat(context)
    fun formatted(minutes: Int): String {
        val calendar = Calendar.getInstance().apply {
            set(2000, Calendar.JANUARY, 15, minutes / 60, minutes % 60, 0)
        }
        return formatter.format(calendar.time)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { editingLight = true }, modifier = Modifier.weight(1f)) {
            Text(stringResource(MR.strings.omt_light_at, formatted(schedule.lightAt)), textAlign = TextAlign.Center)
        }
        OutlinedButton(onClick = { editingLight = false }, modifier = Modifier.weight(1f)) {
            Text(stringResource(MR.strings.omt_dark_at, formatted(schedule.darkAt)), textAlign = TextAlign.Center)
        }
    }
    Text(
        stringResource(if (invalid) MR.strings.omt_distinct else MR.strings.omt_local),
        Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall,
        color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val light = editingLight ?: return
    DisposableEffect(context, light, schedule) {
        val start = if (light) schedule.lightAt else schedule.darkAt
        val dialog = TimePickerDialog(
            context,
            { _, hour, minute ->
                val picked = hour * 60 + minute
                invalid = picked == (if (light) schedule.darkAt else schedule.lightAt)
                if (!invalid) {
                    update(if (light) schedule.copy(lightAt = picked) else schedule.copy(darkAt = picked))
                }
            },
            start / 60,
            start % 60,
            DateFormat.is24HourFormat(context),
        )
        dialog.setOnDismissListener { editingLight = null }
        dialog.show()
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}
