package app.talkto.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import app.talkto.design.TalktoMono
import app.talkto.model.Repeats
import app.talkto.model.Task
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.X
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Everything about one task in one sheet: words, steps, when, the reminder, the repeat, the weight. Save writes it all at once (and the alarm follows). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditSheet(task: Task, exactAlarms: Boolean, onDismiss: () -> Unit, onSave: (Task) -> Unit, onDelete: () -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    var title by remember { mutableStateOf(task.title) }
    var detail by remember { mutableStateOf(task.detail) }
    val steps = remember { mutableStateListOf<String>().also { it.addAll(task.steps) } }
    var date by remember { mutableStateOf(task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }) }
    var time by remember { mutableStateOf(if (task.dueHasTime) task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().withSecond(0).withNano(0) } else null) }
    var remind by remember { mutableStateOf(task.remindAt != null) }
    var repeat by remember { mutableStateOf(task.repeat) }
    var priority by remember { mutableStateOf(task.priority.coerceIn(0, 3)) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    fun built(): Task {
        val due = date?.let { d -> (time?.let { d.atTime(it) } ?: d.atStartOfDay()).atZone(zone).toInstant().toEpochMilli() }
        return task.copy(
            title = title.trim(), detail = detail.trim(), steps = steps.map { it.trim() }.filter { it.isNotEmpty() },
            dueAt = due, dueHasTime = due != null && time != null,
            remindAt = if (remind && due != null) Repeats.alertAt(due, time != null, zone) else null,
            repeat = repeat.takeIf { due != null }, priority = priority,
        )
    }

    ModalBottomSheet(onDismiss, Modifier.testTag("task-edit-sheet"), sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().testTag("task-edit-title"), label = { Text(stringResource(R.string.task_edit_title)) }, maxLines = 3)
            OutlinedTextField(detail, { detail = it }, Modifier.fillMaxWidth().testTag("task-edit-detail"), label = { Text(stringResource(R.string.task_edit_detail)) }, minLines = 2, maxLines = 6)

            Label(R.string.task_edit_steps)
            Column(Modifier.testTag("task-edit-steps"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                steps.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(s, { steps[i] = it }, Modifier.weight(1f).testTag("task-edit-step-$i"), singleLine = true)
                        IconButton({ steps.removeAt(i) }) { Icon(Lucide.X, stringResource(R.string.task_edit_step_remove)) }
                    }
                }
                TextButton({ steps += "" }, Modifier.testTag("task-edit-step-add")) { Icon(Lucide.Plus, null, Modifier.padding(end = 6.dp)); Text(stringResource(R.string.task_edit_step_add)) }
            }

            Label(R.string.task_edit_due)
            FlowRow(Modifier.testTag("task-edit-due"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = LocalDate.now(zone)
                Chip(R.string.task_due_none, date == null, "task-due-none") { date = null; time = null; remind = false; repeat = null }
                Chip(R.string.task_due_today, date == today, "task-due-today") { date = today }
                Chip(R.string.task_due_tomorrow, date == today.plusDays(1), "task-due-tomorrow") { date = today.plusDays(1) }
                Chip(R.string.task_due_pick, date != null && date != today && date != today.plusDays(1), "task-due-pick") { pickDate = true }
            }
            date?.let { d ->
                Text(d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy")) + (time?.let { "  " + it.format(DateTimeFormatter.ofPattern("HH:mm")) } ?: ""), fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(R.string.task_time_none, time == null, "task-time-none") { time = null }
                    Chip(R.string.task_time_nine, time == LocalTime.of(9, 0), "task-time-nine") { time = LocalTime.of(9, 0) }
                    Chip(R.string.task_time_pick, time != null && time != LocalTime.of(9, 0), "task-time-pick") { pickTime = true }
                }
            }

            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.task_edit_reminder), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (date == null) Text(stringResource(R.string.task_reminder_needs_date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (remind && !exactAlarms) Text(stringResource(R.string.task_reminder_late), Modifier.testTag("task-edit-late"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(remind && date != null, { remind = it }, Modifier.testTag("task-edit-reminder"), enabled = date != null)
            }

            Label(R.string.task_edit_repeat)
            FlowRow(Modifier.testTag("task-edit-repeat"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_repeat_none, repeat == null, "task-repeat-none", enabled = date != null) { repeat = null }
                listOf("daily" to R.string.task_repeat_daily, "weekdays" to R.string.task_repeat_weekdays, "weekly" to R.string.task_repeat_weekly, "monthly" to R.string.task_repeat_monthly).forEach { (k, label) ->
                    Chip(label, repeat == k, "task-repeat-$k", enabled = date != null) { repeat = k }
                }
            }

            Label(R.string.task_edit_priority)
            FlowRow(Modifier.testTag("task-edit-priority"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_priority_none, priority == 0, "task-priority-0") { priority = 0 }
                (1..3).forEach { p -> FilterChip(priority == p, { priority = p }, { Text("!".repeat(p), fontFamily = TalktoMono) }, Modifier.testTag("task-priority-$p")) }
            }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onDelete, Modifier.weight(1f).testTag("task-edit-delete")) { Text(stringResource(R.string.task_delete)) }
                androidx.compose.material3.Button({ onSave(built()) }, Modifier.weight(1f).testTag("task-edit-save"), enabled = title.isNotBlank()) { Text(stringResource(R.string.task_save)) }
            }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (date ?: LocalDate.now(zone)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = { TextButton({ state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }; pickDate = false }, Modifier.testTag("task-date-ok")) { Text(stringResource(R.string.task_ok)) } },
            dismissButton = { TextButton({ pickDate = false }) { Text(stringResource(R.string.task_cancel)) } },
        ) { DatePicker(state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(time?.hour ?: 9, time?.minute ?: 0)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton({ time = LocalTime.of(state.hour, state.minute); pickTime = false }, Modifier.testTag("task-time-ok")) { Text(stringResource(R.string.task_ok)) } },
            dismissButton = { TextButton({ pickTime = false }) { Text(stringResource(R.string.task_cancel)) } },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun Label(res: Int) = Text(stringResource(res).uppercase(), fontFamily = TalktoMono, fontSize = 11.sp, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Chip(label: Int, selected: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) =
    FilterChip(selected, onClick, { Text(stringResource(label)) }, Modifier.testTag(tag), enabled = enabled)
