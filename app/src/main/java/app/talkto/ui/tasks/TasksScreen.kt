package app.talkto.ui.tasks

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.talkto.design.Motion
import kotlin.math.roundToInt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.LocalReducedMotion
import app.talkto.design.clockStyle
import app.talkto.design.TalktoOrb
import app.talkto.design.TalktoScreen
import app.talkto.design.glass
import app.talkto.design.glassSource
import app.talkto.design.rememberGlass
import app.talkto.design.ruleColor
import app.talkto.model.OrbMode
import app.talkto.model.Task
import app.talkto.model.TaskGroups
import app.talkto.tasks.TaskCapture
import app.talkto.ui.voice.rememberVoiceStarter
import app.talkto.voice.Origin
import app.talkto.voice.VoiceState
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Repeat
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.Trash2
import kotlinx.coroutines.delay
import java.time.ZoneId

/** Opens the page for the app: the microphone permission is asked (with the notification one) before a recording starts. */
@Composable
fun TasksRoute(onBack: () -> Unit, openTask: Long = 0, vm: TasksViewModel = hiltViewModel()) {
    val starter = rememberVoiceStarter({ vm.start() })
    TasksScreen(vm, onBack, openTask, onMic = { starter() })
}

/** What the strip above the dock says for a few seconds: a batch of new tasks or a finished one, with Undo when there is something to take back. */
internal data class Strip(val text: String, val tag: String, val millis: Long, val onUndo: (() -> Unit)? = null)

private fun hasNotifications(context: android.content.Context) =
    Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(vm: TasksViewModel, onBack: () -> Unit, openTask: Long = 0, onMic: () -> Unit, permissionMissing: (() -> Boolean)? = null) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val open by vm.open.collectAsStateWithLifecycle()
    val board by vm.board.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val voice by vm.voice.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val origin by vm.origin.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val archived = board.projects.filter { it.archived }.map { it.id }.toSet()
    val groups = remember(open, now, archived) { open?.let { list -> TaskGroups.page(list, archived, now, zone) } }

    val view by vm.view.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Task?>(null) }
    var strip by remember { mutableStateOf<Strip?>(null) }
    var which by remember { mutableStateOf<TaskCapture.Pending?>(null) }
    val modelNote by vm.modelNote.collectAsStateWithLifecycle()
    val ink by vm.ink.collectAsStateWithLifecycle()
    var highlight by remember { mutableStateOf(emptySet<Long>()) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var explain by remember { mutableStateOf(false) }
    var field by rememberSaveable { mutableStateOf("") }
    val reduced = LocalReducedMotion.current
    val files = app.talkto.ui.LocalFileStore.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    /** The two reminder permissions are explained once, when the first reminder is made, and only if one is missing. */
    fun explainReminders() { if (!vm.permissionExplained && (permissionMissing?.invoke() ?: !(hasNotifications(context) && vm.exactAlarms))) { vm.permissionExplained = true; explain = true } }

    // a notification tap opens that task's sheet once: saving or closing it must not bring it back when the list changes
    var openHandled by rememberSaveable(openTask) { mutableStateOf(false) }
    LaunchedEffect(openTask, open, done) {
        if (openTask > 0 && !openHandled && editing == null) (open.orEmpty() + done).firstOrNull { it.id == openTask }?.let { editing = it; openHandled = true }
    }
    LaunchedEffect(status) {
        when (val st = status) {
            is TaskCapture.Status.Added -> {
                strip = Strip(context.resources.getQuantityString(R.plurals.tasks_added, st.ids.size, st.ids.size), "tasks-review", 6_000) { val c = st.change; if (c != null) vm.revert(c) else vm.undo(st.ids) }
                highlight = st.ids.toSet()
                vm.dismissStatus()
                if (st.reminder) explainReminders()
            }
            is TaskCapture.Status.Changed -> {
                val n = st.changed.size + st.added.size
                if (n > 0) strip = Strip(context.getString(R.string.tasks_changed, st.added.size, st.changed.size), "tasks-review", 6_000) { vm.undo(st) }
                highlight = (st.added + st.changed).toSet()
                which = st.pending
                st.answer?.let { strip = Strip(it, "tasks-answer", 8_000) }
                vm.dismissStatus()
                if (st.reminder) explainReminders()
            }
            is TaskCapture.Status.Nothing -> { strip = Strip(context.getString(R.string.tasks_nothing), "tasks-review", 4_000); vm.dismissStatus() }
            is TaskCapture.Status.Said -> { st.text?.let { strip = Strip(it, "tasks-answer", 8_000) }; vm.dismissStatus() }
            else -> Unit
        }
    }
    LaunchedEffect(highlight) { if (highlight.isNotEmpty()) { delay(1_600); highlight = emptySet() } }
    LaunchedEffect(strip) { strip?.let { delay(it.millis); if (strip === it) strip = null } }

    val glass = rememberGlass()
    val headOverdue = stringResource(R.string.tasks_section_overdue); val headToday = stringResource(R.string.tasks_section_today); val headSomeday = stringResource(R.string.tasks_section_someday)
    val recording = voice as? VoiceState.Recording
    val mine = origin == Origin.Tasks
    TalktoScreen(
        stringResource(R.string.tasks_title), stringResource(R.string.navigate_back), onBack, Modifier.testTag("tasks-screen"),
        floating = {
            RecordingStage(
                glass, recording != null && mine, vm.micLevel, recording?.seconds ?: 0, live.noteText() + (if (live.partial.isNotBlank()) " " + live.partial else ""), modelNote, ink.strokes, reduced, { vm.forgetComment(); onMic() }, vm::stop,
            ) {
                which?.let { WhichPanel(it, vm, onGone = { which = null }) }
                strip?.let { s -> StripBar(s) { strip = null } }
                if (status is TaskCapture.Status.Finding || (mine && voice is VoiceState.Transcribing)) FindingPanel()
            }
        },
    ) { slot ->
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(slot.source.glassSource(glass).fillMaxSize(), listState, contentPadding = PaddingValues(top = slot.topPad + 8.dp, bottom = 220.dp)) {
            item(key = "views") { ViewChips(view, vm::go) }
            item(key = "summary") {
                val o = groups?.openCount ?: 0; val late = groups?.overdue?.size ?: 0
                Text(
                    if (late > 0) stringResource(R.string.tasks_summary_overdue, o, late) else stringResource(R.string.tasks_summary, o),
                    Modifier.padding(horizontal = 20.dp).testTag("tasks-summary"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "field") {
                QuickAddField(field, { field = it }, board) { vm.addTyped(field); field = "" }
            }
            if (view != app.talkto.model.TaskView.All) {
                page(view, PageScope(board, java.time.ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), vm) { t, underDay ->
                    TaskRow(t, now, zone, t.id in highlight, underDay, vm, { strip = it }, { editing = it })
                })
                return@LazyColumn
            }
            val g = groups
            if (g != null && g.openCount == 0 && done.isEmpty()) item(key = "empty") {
                NothingYet { field = it }
            }
            if (g != null) {
                if (g.overdue.isNotEmpty()) section(headOverdue, g.overdue, "overdue", now, zone, highlight, vm, { strip = it }, { editing = it }, inverseCount = true)
                if (g.today.isNotEmpty()) section(headToday, g.today, "today", now, zone, highlight, vm, { strip = it }, { editing = it })
                if (g.upcoming.isNotEmpty()) {
                    item(key = "head-upcoming") { SectionHead(stringResource(R.string.tasks_section_upcoming), g.upcoming.sumOf { it.tasks.size }, "tasks-section-upcoming") }
                    g.upcoming.forEach { day ->
                        item(key = "day-${day.date}") { Text(day.date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.getDefault())), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(day.tasks, key = { "t-${it.id}" }) { t -> TaskRow(t, now, zone, t.id in highlight, true, vm, { strip = it }, { editing = it }) }
                    }
                }
                if (g.someday.isNotEmpty()) section(headSomeday, g.someday, "someday", now, zone, highlight, vm, { strip = it }, { editing = it })
            }
            if (done.isNotEmpty()) {
                item(key = "head-done") { SectionHead(stringResource(R.string.tasks_section_done), done.size, "tasks-section-done", toggle = showDone) { showDone = !showDone } }
                if (showDone) items(done, key = { "d-${it.id}" }) { t -> TaskRow(t, now, zone, false, false, vm, { strip = it }, { editing = it }) }
            }
        }
    }

    editing?.let { t ->
        fun save(saved: Task, subs: List<Task>, then: () -> Unit = {}) {
            editing = null
            vm.saveWithSubtasks(saved, subs) { s -> if (s.hasReminder && !t.hasReminder) explainReminders(); then() }
        }
        TaskEditSheet(
            t, board, vm.exactAlarms,
            TaskSheetActions(
                onDismiss = { editing = null },
                onSave = { saved, subs -> save(saved, subs) },
                onDelete = { editing = null; vm.delete(t) { change -> strip = Strip(context.getString(R.string.tasks_deleted), "tasks-snack", 5_000) { vm.revert(change) } } },
                onDuplicate = { editing = null; vm.duplicate(t) },
                onComment = { vm.comment(t.id, it) },
                onSpokenComment = { saved, subs -> save(saved, subs) { vm.commentNextRecording(saved.id); onMic() } },
                onDeleteComment = vm::deleteComment,
                onAttach = { uri, text -> scope.launch { attachImage(context, files, uri)?.let { vm.attach(t.id, text.ifBlank { context.getString(R.string.task_comment_image) }, it) } } },
            ),
        )
    }
    if (explain) ReminderPermissionSheet(vm.exactAlarms, onDismiss = { explain = false })
}

/** No tasks: says how to make one and shows what can be said. A tap on an example puts it in the field, so the first task can be tried without talking. */
@Composable
private fun NothingYet(onTry: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp).testTag("tasks-empty")) {
        Text(stringResource(R.string.tasks_empty_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.tasks_empty), Modifier.padding(top = 6.dp, bottom = 14.dp), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        listOf(R.string.tasks_example_1, R.string.tasks_example_2, R.string.tasks_example_3).forEach { id ->
            val said = stringResource(id)
            HorizontalDivider(color = ruleColor())
            Text("\u201C$said\u201D", Modifier.fillMaxWidth().clickable { onTry(said) }.padding(vertical = 15.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String, tasks: List<Task>, tag: String, now: Long, zone: ZoneId, highlight: Set<Long>, vm: TasksViewModel, show: (Strip) -> Unit, edit: (Task) -> Unit, inverseCount: Boolean = false,
) {
    item(key = "head-$tag") { SectionHead(title, tasks.size, "tasks-section-$tag", inverse = inverseCount) }
    items(tasks, key = { "t-${it.id}" }) { t -> TaskRow(t, now, zone, t.id in highlight, false, vm, show, edit) }
}

@Composable
private fun SectionHead(title: String, count: Int, tag: String, inverse: Boolean = false, toggle: Boolean? = null, onToggle: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp).then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier).padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 40.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Box(if (inverse) Modifier.clip(RoundedCornerShape(50)).background(scheme.inverseSurface).padding(horizontal = 9.dp, vertical = 2.dp) else Modifier) {
            Text("$count", style = MaterialTheme.typography.bodySmall, color = if (inverse) scheme.inverseOnSurface else scheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        if (toggle != null) Icon(if (toggle) Lucide.ChevronUp else Lucide.ChevronDown, null, tint = scheme.onSurfaceVariant)
    }
}

/** One task: a check, the title, and a line of facts (when, bell, repeat, steps, priority), none of them coloured. Swipe right to finish, left to delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskRow(t: Task, now: Long, zone: ZoneId, highlighted: Boolean, underDay: Boolean, vm: TasksViewModel, show: (Strip) -> Unit, edit: (Task) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val board by vm.board.collectAsStateWithLifecycle()
    val subs = board.subtasks(t.id)
    val box = rememberSwipeToDismissBoxState()
    val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
    // one swipe is one action: the box keeps reporting its dismissed value until it has slid back (a quick Undo brings the task back under the same box),
    // so the answer is only given again once the box is settled
    var handled by remember(t.id) { mutableStateOf(false) }
    // The box state is saved with the list item: a quick Undo puts the row back in the same frame and it comes back already dismissed (the test caught
    // the task being finished again). Such a state is slid back without acting; only a box that has been seen settled answers a swipe.
    var armed by remember(t.id) { mutableStateOf(false) }
    LaunchedEffect(box.currentValue) {
        if (box.currentValue == SwipeToDismissBoxValue.Settled) { armed = true; handled = false } else if (!armed) box.snapTo(SwipeToDismissBoxValue.Settled)
    }
    val flash by animateColorAsState(if (highlighted) scheme.surfaceContainerHighest else Color.Transparent, tween(if (LocalReducedMotion.current) 0 else 1_600), label = "task-flash")
    SwipeToDismissBox(
        box,
        backgroundContent = {
            val toEnd = box.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(Modifier.fillMaxSize().background(scheme.surfaceContainerHighest).padding(horizontal = 24.dp), contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd) {
                Icon(if (toEnd) Lucide.Check else Lucide.Trash2, null, tint = scheme.onSurface)
            }
        },
        enableDismissFromStartToEnd = !t.done,
        onDismiss = { dir ->
            if (armed && !handled) {
                handled = true
                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    // a repeating task only moved to its next time: Undo puts back everything the check changed
                    vm.setDone(t, true) { change -> show(Strip(context.getString(R.string.tasks_completed), "tasks-snack", 5_000) { vm.revert(change) }) }
                } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                    vm.delete(t) { change -> show(Strip(context.getString(R.string.tasks_deleted), "tasks-snack", 5_000) { vm.revert(change) }) }
                }
            }
            swipeScope.launch { box.reset() }   // a row that stays (a repeating task) must slide back
        },
        modifier = Modifier.testTag("task-${t.id}"),
    ) {
        Column(Modifier.fillMaxWidth().background(scheme.background).background(flash)) {
            Row(Modifier.fillMaxWidth().clickable { edit(t) }.heightIn(min = 56.dp).padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clickable(onClickLabel = stringResource(if (t.done) R.string.tasks_uncheck else R.string.tasks_check)) { vm.toggle(t) }.testTag("task-check-${t.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).then(if (t.done) Modifier.background(scheme.onSurfaceVariant) else Modifier.border(BorderStroke(2.dp, scheme.outline), CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) { if (t.done) Icon(Lucide.Check, null, Modifier.size(16.dp), tint = scheme.inverseOnSurface) }
                }
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(
                        t.title, maxLines = 2, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                        color = if (t.done) scheme.onSurfaceVariant else scheme.onSurface,
                        textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    )
                    val due = TaskGroups.dueLabel(t, now, zone, underDay)
                    if (due != null || t.hasReminder || t.repeat != null || subs.isNotEmpty() || t.priority > 0 || t.labels.isNotEmpty() || t.deadlineAt != null) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (due != null) Text(due, Modifier.testTag("task-due-${t.id}"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        if (t.hasReminder) Icon(Lucide.Bell, stringResource(R.string.tasks_bell), Modifier.size(14.dp).testTag("task-bell-${t.id}"), tint = scheme.onSurfaceVariant)
                        if (t.repeat != null) Icon(Lucide.Repeat, stringResource(R.string.tasks_repeats), Modifier.size(14.dp).testTag("task-repeat-${t.id}"), tint = scheme.onSurfaceVariant)
                        if (subs.isNotEmpty()) Text("${subs.count { it.done }}/${subs.size}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        if (t.priority > 0) Text("p${4 - t.priority.coerceAtMost(3)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = scheme.onSurfaceVariant)
                        t.deadlineAt?.let { Text("{" + java.time.Instant.ofEpochMilli(it).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) + "}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
                        t.labels.forEach { Text("@$it", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1) }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(start = 56.dp), color = ruleColor())
        }
    }
}

@Composable
private fun StripBar(s: Strip, onGone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().testTag(s.tag), shape = MaterialTheme.shapes.medium, color = scheme.inverseSurface) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.text, Modifier.weight(1f), color = scheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
            s.onUndo?.let { undo -> TextButton({ undo(); onGone() }, Modifier.testTag("tasks-undo")) { Text(stringResource(R.string.tasks_undo), color = scheme.inversePrimary) } }
        }
    }
}

@Composable
private fun FindingPanel() {
    Surface(Modifier.fillMaxWidth().testTag("tasks-finding"), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text(stringResource(R.string.tasks_finding) + "…", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The recording moment. Idle, the orb sits on a glass pill at the bottom. When a recording starts the orb flies to the middle of the screen and grows
 * (64 to 220 dp, weighty springs), the page behind blurs under an ink scrim, and the words appear under it with the time and a filled Stop pill. Tapping the orb
 * or the pill stops; the orb then flies back. With reduced motion the orb stays where it is and the blur and words fade in.
 * [below] is what sits above the pill at the bottom (strips, the "which one?" question).
 */
@Composable
private fun BoxScope.RecordingStage(
    glass: dev.chrisbanes.haze.HazeState, recording: Boolean, level: () -> Float, seconds: Int, text: String, modelNote: app.talkto.voice.VoiceController.ModelNote?, ink: List<app.talkto.model.InkStroke>, reduced: Boolean,
    onStart: () -> Unit, onStop: () -> Unit, below: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val density = androidx.compose.ui.platform.LocalDensity.current
    val stage = animateFloatAsState(if (recording) 1f else 0f, if (reduced) tween(150) else Motion.weighty(), label = "tasks-stage")
    val open by remember { androidx.compose.runtime.derivedStateOf { stage.value > 0.001f } }   // the flight itself is read only while drawing
    val ime = WindowInsets.ime; val nav = WindowInsets.navigationBars
    var origin by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var slot by remember { mutableStateOf<Offset?>(null) }
    Box(Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot(); box = it.size }) {
        if (open) Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = stage.value.coerceIn(0f, 1f) }.glass(glass, strength = 0.35f, blur = 28).background(scheme.surface.copy(alpha = 0.72f))
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = {}).testTag("tasks-recording-scrim"),
        )
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // with the keyboard open the message stands on it (the orb stays behind it): under it nobody could reach Undo
            Column(Modifier.offset { IntOffset(0, -(ime.getBottom(this) - nav.getBottom(this) - 94.dp.roundToPx()).coerceAtLeast(0)) }, verticalArrangement = Arrangement.spacedBy(10.dp)) { below() }
            Box(
                Modifier.size(80.dp).graphicsLayer { alpha = (1f - stage.value).coerceIn(0f, 1f) }.clip(CircleShape).glass(glass, strength = 0.55f).border(1.dp, ruleColor(), CircleShape).onGloballyPositioned { slot = it.boundsInRoot().center },
            )
        }
        slot?.let { c ->
            val big = with(density) { 220.dp.toPx() }
            val rest = 72f / 220f
            val home = c - origin
            val middle = Offset(box.width / 2f, box.height * 0.36f)
            Box(
                Modifier.size(220.dp).graphicsLayer {
                    val fly = if (reduced) 0f else stage.value
                    val centre = androidx.compose.ui.geometry.lerp(home, middle, fly)
                    translationX = centre.x - big / 2; translationY = centre.y - big / 2
                    scaleX = rest + (1f - rest) * fly; scaleY = scaleX
                }.clip(CircleShape)
                    .testTag(if (recording) "tasks-orb" else "tasks-mic")
                    .clickable(onClickLabel = stringResource(if (recording) R.string.tasks_stop else R.string.tasks_mic), onClick = if (recording) onStop else onStart)
                    .semantics { contentDescription = if (recording) "Stop" else "Add tasks by voice" },
            ) { TalktoOrb(level, Modifier.fillMaxSize(), mode = if (recording) OrbMode.Listening else OrbMode.Idle, animate = recording && !reduced) }
            // the words sit where the orb ends up, so with reduced motion (the orb stays down) they and Stop are still on screen
            if (open) Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp).offset { IntOffset(0, (middle.y + big / 2 + with(density) { 16.dp.toPx() }).roundToInt()) }.graphicsLayer { alpha = stage.value.coerceIn(0f, 1f) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("%d:%02d".format(seconds / 60, seconds % 60), style = clockStyle(15.sp), color = scheme.onSurfaceVariant)
                app.talkto.ui.voice.VoiceModelChip(modelNote, scheme.onSurfaceVariant)
                Box(Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("tasks-live-panel"), contentAlignment = Alignment.Center) {
                    if (text.isBlank() && ink.isNotEmpty()) app.talkto.design.ToneParagraph(emptyList(), 22.sp, scheme.onSurface, ink = ink.takeLast(12))
                    else Text(
                        text.ifBlank { stringResource(R.string.tasks_listening) }, Modifier.testTag("tasks-live-text"), maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.StartEllipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleLarge, color = if (text.isBlank()) scheme.onSurfaceVariant else scheme.onSurface,
                    )
                }
                Surface(
                    onClick = onStop, Modifier.heightIn(min = 48.dp).testTag("tasks-stop"), shape = CircleShape, color = scheme.inverseSurface, contentColor = scheme.inverseOnSurface,
                ) {
                    Row(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(14.dp).background(scheme.inverseOnSurface, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
                        Text(stringResource(R.string.tasks_stop), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** A spoken change that needs an answer: which task it meant, or whether to keep the words as a new task. */
@Composable
private fun WhichPanel(p: TaskCapture.Pending, vm: TasksViewModel, onGone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().testTag("tasks-which"), shape = RoundedCornerShape(16.dp), color = scheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(if (p.needsTime) R.string.tasks_which_time else if (p.candidates.isEmpty()) R.string.tasks_which_none else R.string.tasks_which, p.phrase),
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface,
            )
            if (!p.needsTime) p.candidates.forEach { t ->
                TextButton({ vm.choose(p, t); onGone() }, Modifier.fillMaxWidth().testTag("tasks-which-${t.id}")) { Text(t.title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!p.needsTime && p.alone) TextButton({ vm.addAsNew(p); onGone() }, Modifier.testTag("tasks-which-new")) { Text(stringResource(R.string.tasks_which_new)) }
                TextButton(onGone, Modifier.testTag("tasks-which-dismiss")) { Text(stringResource(R.string.dialog_cancel)) }
            }
        }
    }
}

// ---- the two reminder permissions ----------------------------------------------------------------------------------

/** Shown with the first reminder, only when a permission is missing: notifications (Android 13 and up) and exact alarms (Android 12 and up). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderPermissionSheet(exactNow: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val notifications = remember(tick) { hasNotifications(context) }
    val exact = remember(tick, exactNow) { Build.VERSION.SDK_INT < 31 || context.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    androidx.compose.material3.ModalBottomSheet(onDismiss, Modifier.testTag("reminder-permission-sheet"), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(stringResource(R.string.reminder_permission_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            PermissionRow(stringResource(R.string.reminder_permission_notifications), notifications, "perm-notifications") { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
            PermissionRow(stringResource(R.string.reminder_permission_alarms), exact, "perm-alarms") {
                if (Build.VERSION.SDK_INT >= 31) context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Text(stringResource(R.string.reminder_permission_note), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onDismiss, Modifier.padding(top = 8.dp).testTag("perm-later")) { Text(stringResource(R.string.reminder_permission_later)) }
        }
    }
}

@Composable
private fun PermissionRow(name: String, allowed: Boolean, tag: String, onAllow: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        HorizontalDivider(color = ruleColor())
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(stringResource(if (allowed) R.string.reminder_permission_allowed else R.string.reminder_permission_needed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!allowed) TextButton(onAllow, Modifier.testTag(tag)) { Text(stringResource(R.string.reminder_permission_allow)) }
        }
    }
}

/** Copies a picked picture into the app's image folder, as a note's picture is; null when it cannot be read. */
// shortcut: the file stays when its comment is deleted (Undo needs it), sweep orphans if storage ever matters
internal suspend fun attachImage(context: android.content.Context, files: app.talkto.model.FileStore, uri: Uri): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    runCatching {
        val type = context.contentResolver.getType(uri).orEmpty()
        val path = files.imagePath(if (type.endsWith("png")) "png" else if (type.endsWith("webp")) "webp" else "jpg")
        context.contentResolver.openInputStream(uri)!!.use { input -> files.file(path).outputStream().use { input.copyTo(it) } }
        path
    }.getOrNull()
}
