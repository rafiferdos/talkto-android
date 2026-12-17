package app.talkto.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.model.Reminder
import app.talkto.model.Repeats
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.WhenParser
import app.talkto.ui.editor.Player
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.X
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** What the detail sheet can do besides Save. */
class TaskSheetActions(
    val onDismiss: () -> Unit,
    val onSave: (Task, List<Task>) -> Unit,
    val onDelete: () -> Unit,
    val onDuplicate: () -> Unit,
    val onComment: (String) -> Unit,
    /** The task is saved and the next recording becomes a comment on it. */
    val onSpokenComment: (Task, List<Task>) -> Unit,
    val onDeleteComment: (Long) -> Unit,
    val onAttach: (android.net.Uri, String) -> Unit,
)

private enum class Pick { Date, Time, Deadline }

/** Everything about one task in one sheet. Save writes it all at once (and the alarm follows); comments are added as they are written. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditSheet(task: Task, board: TaskBoard, exactAlarms: Boolean, actions: TaskSheetActions) {
    val zone = remember { ZoneId.systemDefault() }
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    var title by remember { mutableStateOf(task.title) }
    var detail by remember { mutableStateOf(task.detail) }
    val subs = remember { mutableStateListOf<Task>().also { it.addAll(board.subtasks(task.id)) } }
    var date by remember { mutableStateOf(task.dueAt?.let(::day)) }
    var time by remember { mutableStateOf(if (task.dueHasTime) task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().withSecond(0).withNano(0) } else null) }
    var remind by remember { mutableStateOf(task.remindAt != null) }
    var repeat by remember { mutableStateOf(task.repeat) }
    var repeatText by remember { mutableStateOf("") }
    var fromDone by remember { mutableStateOf(task.repeatFromDone) }
    var priority by remember { mutableStateOf(task.priority.coerceIn(0, 3)) }
    var deadline by remember { mutableStateOf(task.deadlineAt?.let(::day)) }
    var duration by remember { mutableStateOf(task.durationMin) }
    val reminders = remember { mutableStateListOf<Reminder>().also { it.addAll(task.reminders) } }
    var project by remember { mutableStateOf(task.projectId) }
    var section by remember { mutableStateOf(task.sectionId) }
    val labels = remember { mutableStateListOf<String>().also { it.addAll(task.labels) } }
    var newLabel by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf<Pick?>(null) }
    val files = app.talkto.ui.LocalFileStore.current
    val attach = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { actions.onAttach(it, comment.trim()); comment = "" }
    }

    fun built(): Task {
        val due = date?.let { d -> (time?.let { d.atTime(it) } ?: d.atStartOfDay()).atZone(zone).toInstant().toEpochMilli() }
        return task.copy(
            title = title.trim(), detail = detail.trim(),
            dueAt = due, dueHasTime = due != null && time != null,
            remindAt = if (remind && due != null) Repeats.alertAt(due, time != null, zone) else null,
            repeat = repeat.takeIf { due != null }, repeatFromDone = fromDone && repeat != null && due != null, priority = priority,
            deadlineAt = deadline?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(), durationMin = duration,
            reminders = reminders.toList(), projectId = project, sectionId = section,
            labels = (labels + listOf(newLabel.trim()).filter { it.isNotEmpty() }).distinct(),
        )
    }
    fun subtasks() = subs.toList()

    ModalBottomSheet(actions.onDismiss, Modifier.testTag("task-edit-sheet"), sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().testTag("task-edit-title"), label = { Text(stringResource(R.string.task_edit_title)) }, maxLines = 3)
            OutlinedTextField(detail, { detail = it }, Modifier.fillMaxWidth().testTag("task-edit-detail"), label = { Text(stringResource(R.string.task_edit_detail)) }, minLines = 2, maxLines = 6)

            Label(R.string.task_edit_steps)
            Column(Modifier.testTag("task-edit-steps"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                subs.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(s.done, { subs[i] = s.copy(doneAt = if (it) System.currentTimeMillis() else null) }, Modifier.testTag("task-detail-sub-check-$i"))
                        OutlinedTextField(s.title, { subs[i] = s.copy(title = it) }, Modifier.weight(1f).testTag("task-edit-step-$i"), singleLine = true)
                        IconButton({ subs.removeAt(i) }) { Icon(Lucide.X, stringResource(R.string.task_edit_step_remove)) }
                    }
                }
                TextButton({ subs += Task(id = -(subs.size + 1L), title = "", sort = subs.size + 1) }, Modifier.testTag("task-edit-step-add")) { Icon(Lucide.Plus, null, Modifier.padding(end = 6.dp)); Text(stringResource(R.string.task_edit_step_add)) }
            }

            Label(R.string.task_edit_due)
            FlowRow(Modifier.testTag("task-edit-due"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = LocalDate.now(zone)
                Chip(R.string.task_due_none, date == null, "task-due-none") { date = null; time = null; remind = false; repeat = null }
                Chip(R.string.task_due_today, date == today, "task-due-today") { date = today }
                Chip(R.string.task_due_tomorrow, date == today.plusDays(1), "task-due-tomorrow") { date = today.plusDays(1) }
                Chip(R.string.task_due_pick, date != null && date != today && date != today.plusDays(1), "task-due-pick") { pick = Pick.Date }
            }
            date?.let { d ->
                Fact(d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy")) + (time?.let { "  " + it.format(DateTimeFormatter.ofPattern("HH:mm")) } ?: ""))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(R.string.task_time_none, time == null, "task-time-none") { time = null }
                    Chip(R.string.task_time_nine, time == LocalTime.of(9, 0), "task-time-nine") { time = LocalTime.of(9, 0) }
                    Chip(R.string.task_time_pick, time != null && time != LocalTime.of(9, 0), "task-time-pick") { pick = Pick.Time }
                }
            }

            Label(R.string.task_edit_deadline)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_due_none, deadline == null, "task-detail-deadline-none") { deadline = null }
                FilterChip(deadline != null, { pick = Pick.Deadline }, { Text(deadline?.format(DateTimeFormatter.ofPattern("EEE d MMM")) ?: stringResource(R.string.task_due_pick)) }, Modifier.testTag("task-detail-deadline"))
            }

            Label(R.string.task_edit_duration)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_priority_none, duration == null, "task-detail-duration-none") { duration = null }
                (listOf(15, 30, 45, 60, 90, 120) + listOfNotNull(duration)).distinct().sorted().forEach { m ->
                    FilterChip(duration == m, { duration = m }, { Text("$m min", fontFamily = TalktoMono) }, Modifier.testTag("task-detail-duration-$m"))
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
            // more reminders: so long before the due time, each removable
            reminders.forEachIndexed { i, r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Fact(r.offsetMin?.let { stringResource(R.string.task_reminder_before, it) } ?: r.at?.let { Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm")) }.orEmpty(), Modifier.weight(1f))
                    IconButton({ reminders.removeAt(i) }, Modifier.testTag("task-detail-reminder-remove-$i")) { Icon(Lucide.X, stringResource(R.string.task_edit_reminder_remove)) }
                }
            }
            if (date != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 30, 60, 1440).forEach { m ->
                    TextButton({ if (reminders.none { it.offsetMin == m }) reminders += Reminder(offsetMin = m) }, Modifier.testTag("task-detail-reminder-add-$m")) { Text(stringResource(R.string.task_reminder_add, m)) }
                }
            }

            Label(R.string.task_edit_repeat)
            FlowRow(Modifier.testTag("task-edit-repeat"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_repeat_none, repeat == null, "task-repeat-none", enabled = date != null) { repeat = null }
                listOf("daily" to R.string.task_repeat_daily, "weekdays" to R.string.task_repeat_weekdays, "weekly" to R.string.task_repeat_weekly, "monthly" to R.string.task_repeat_monthly, "yearly" to R.string.task_repeat_yearly).forEach { (k, label) ->
                    Chip(label, repeat == k, "task-repeat-$k", enabled = date != null) { repeat = k }
                }
            }
            if (date != null) {
                // any other rule is typed as it would be said: "every 2 weeks", "every last friday"
                OutlinedTextField(
                    repeatText,
                    { text ->
                        repeatText = text
                        WhenParser.parse(text, ZonedDateTime.now(zone))?.let { d -> if (d.repeat != null) { repeat = d.repeat; fromDone = d.fromDone } }
                    },
                    Modifier.fillMaxWidth().testTag("task-detail-repeat-text"), singleLine = true, label = { Text(stringResource(R.string.task_edit_repeat_text)) },
                )
                repeat?.let { Fact(it) }
                if (repeat != null) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.task_repeat_from_done), Modifier.weight(1f))
                    Switch(fromDone, { fromDone = it }, Modifier.testTag("task-detail-from-done"))
                }
            }

            Label(R.string.task_edit_priority)
            FlowRow(Modifier.testTag("task-edit-priority"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_priority_none, priority == 0, "task-priority-0") { priority = 0 }
                // the tag is the stored weight; what is shown is Todoist's p1 (highest) to p3
                (3 downTo 1).forEach { w -> FilterChip(priority == w, { priority = w }, { Text("P${4 - w}", fontFamily = TalktoMono) }, Modifier.testTag("task-priority-$w")) }
            }

            Label(R.string.task_edit_project)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                board.projects.filter { !it.archived || it.id == project }.forEach { p ->
                    FilterChip(project == p.id, { if (project != p.id) { project = p.id; section = null } }, { Text(p.name) }, Modifier.testTag("task-detail-project-${p.id}"))
                }
            }
            val sections = board.sections.filter { it.projectId == project }.sortedBy { it.sort }
            if (sections.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(R.string.task_section_none, sections.none { it.id == section }, "task-detail-section-none") { section = null }
                sections.forEach { s -> FilterChip(section == s.id, { section = s.id }, { Text(s.name) }, Modifier.testTag("task-detail-section-${s.id}")) }
            }

            Label(R.string.task_edit_labels)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (board.labels.map { it.name } + labels).distinct().forEach { l ->
                    FilterChip(l in labels, { if (!labels.remove(l)) labels += l }, { Text("@$l", fontFamily = TalktoMono) }, Modifier.testTag("task-detail-label-$l"))
                }
            }
            OutlinedTextField(newLabel, { newLabel = it }, Modifier.fillMaxWidth().testTag("task-detail-label-new"), singleLine = true, label = { Text(stringResource(R.string.task_edit_label_new)) })

            Label(R.string.task_edit_comments)
            board.comments(task.id).forEach { c ->
                Column(Modifier.fillMaxWidth().testTag("task-detail-comment-${c.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton({ actions.onDeleteComment(c.id) }) { Icon(Lucide.X, stringResource(R.string.task_comment_remove)) }
                    }
                    c.audioPath?.let { Player(it) }
                    c.filePath?.let { path ->
                        val bitmap = remember(path) { runCatching { android.graphics.BitmapFactory.decodeFile(files.resolve(path).path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull() }
                        bitmap?.let { androidx.compose.foundation.Image(it.asImageBitmap(), stringResource(R.string.task_comment_image), Modifier.fillMaxWidth().heightIn(max = 200.dp).testTag("task-detail-comment-image-${c.id}")) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(comment, { comment = it }, Modifier.weight(1f).testTag("task-detail-comment-field"), label = { Text(stringResource(R.string.task_comment_new)) }, maxLines = 4)
                IconButton({ if (comment.isNotBlank()) { actions.onComment(comment.trim()); comment = "" } }, Modifier.testTag("task-detail-comment-add")) { Icon(Lucide.Plus, stringResource(R.string.task_comment_add)) }
                IconButton({ attach.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.testTag("task-detail-comment-attach")) { Icon(Lucide.Image, stringResource(R.string.task_comment_attach)) }
                IconButton({ actions.onSpokenComment(built(), subtasks()) }, Modifier.testTag("task-detail-comment-mic")) { Icon(Lucide.Mic, stringResource(R.string.task_comment_speak)) }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(actions.onDuplicate, Modifier.testTag("task-detail-duplicate")) { Text(stringResource(R.string.task_duplicate)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(actions.onDelete, Modifier.weight(1f).testTag("task-edit-delete")) { Text(stringResource(R.string.task_delete)) }
                Button({ actions.onSave(built(), subtasks()) }, Modifier.weight(1f).testTag("task-edit-save"), enabled = title.isNotBlank()) { Text(stringResource(R.string.task_save)) }
            }
        }
    }

    when (pick) {
        Pick.Date, Pick.Deadline -> {
            val deadlinePick = pick == Pick.Deadline
            val state = rememberDatePickerState(initialSelectedDateMillis = ((if (deadlinePick) deadline else date) ?: LocalDate.now(zone)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { pick = null },
                confirmButton = {
                    TextButton({
                        state.selectedDateMillis?.let { val d = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate(); if (deadlinePick) deadline = d else date = d }
                        pick = null
                    }, Modifier.testTag("task-date-ok")) { Text(stringResource(R.string.task_ok)) }
                },
                dismissButton = { TextButton({ pick = null }) { Text(stringResource(R.string.task_cancel)) } },
            ) { DatePicker(state) }
        }
        Pick.Time -> {
            val state = rememberTimePickerState(time?.hour ?: 9, time?.minute ?: 0)
            AlertDialog(
                onDismissRequest = { pick = null },
                confirmButton = { TextButton({ time = LocalTime.of(state.hour, state.minute); pick = null }, Modifier.testTag("task-time-ok")) { Text(stringResource(R.string.task_ok)) } },
                dismissButton = { TextButton({ pick = null }) { Text(stringResource(R.string.task_cancel)) } },
                text = { TimePicker(state) },
            )
        }
        null -> Unit
    }
}

@Composable
private fun Label(res: Int) = Text(stringResource(res).uppercase(), fontFamily = TalktoMono, fontSize = 11.sp, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Fact(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Chip(label: Int, selected: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) =
    FilterChip(selected, onClick, { Text(stringResource(label)) }, Modifier.testTag(tag), enabled = enabled)
