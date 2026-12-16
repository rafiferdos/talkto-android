package app.talkto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.Group
import app.talkto.design.TalktoMono

/** "09:00" for [minute] minutes after midnight. */
fun clockText(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

/**
 * Settings > Tasks and reminders. [exact] says whether the phone lets the app ring alarms on time and [onFix] opens the system page that allows it;
 * [onAllDayChanged] runs after a new all-day time is saved, so reminders already set can move to it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TasksSettings(settings: SettingsRepository, exact: Boolean, onFix: () -> Unit, onAllDayChanged: () -> Unit) {
    var minute by remember { mutableIntStateOf(settings.allDayMinute) }
    var short by remember { mutableIntStateOf(settings.snoozeShort) }
    var long by remember { mutableIntStateOf(settings.snoozeLong) }
    var picking by remember { mutableStateOf(false) }
    Group(stringResource(R.string.settings_cat_tasks)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tasks_settings_allday), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                OutlinedButton({ picking = true }, Modifier.testTag("settings-allday-time")) { Text(clockText(minute), fontFamily = TalktoMono, fontSize = 16.sp, fontWeight = FontWeight.Medium) }
            }
            Text(stringResource(R.string.tasks_settings_allday_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.tasks_settings_snooze_short), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsRepository.SNOOZE_SHORT.forEach { m -> FilterChip(short == m, { short = m; settings.snoozeShort = m }, { Text(snoozeText(m)) }, Modifier.testTag("settings-snooze-short-$m")) }
            }
            Text(stringResource(R.string.tasks_settings_snooze_long), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsRepository.SNOOZE_LONG.forEach { m -> FilterChip(long == m, { long = m; settings.snoozeLong = m }, { Text(snoozeText(m)) }, Modifier.testTag("settings-snooze-long-$m")) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).testTag("settings-alarms-status")) {
                    Text(stringResource(R.string.tasks_settings_alarms), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(if (exact) R.string.tasks_settings_alarms_on else R.string.tasks_settings_alarms_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!exact) OutlinedButton(onFix, Modifier.testTag("settings-alarms-fix")) { Text(stringResource(R.string.tasks_settings_fix)) }
            }
        }
    }
    if (picking) {
        val state = rememberTimePickerState(minute / 60, minute % 60, android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current))
        AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({
                    minute = state.hour * 60 + state.minute; settings.allDayMinute = minute; picking = false; onAllDayChanged()
                }, Modifier.testTag("settings-allday-ok")) { Text(stringResource(R.string.tasks_settings_ok)) }
            },
            dismissButton = { TextButton({ picking = false }) { Text(stringResource(R.string.tasks_settings_cancel)) } },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun snoozeText(m: Int) = if (m % 60 == 0) stringResource(R.string.tasks_settings_hours, m / 60) else stringResource(R.string.tasks_settings_minutes, m)
