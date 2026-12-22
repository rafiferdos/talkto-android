package app.talkto.ui.tasks

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.design.ruleColor
import app.talkto.model.Karma
import app.talkto.model.Org
import app.talkto.model.Project
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.TaskList
import app.talkto.model.TaskSort
import app.talkto.model.TaskView
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.GripVertical
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Star
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pages of the Tasks area that are not the default list. [row] draws one task the way the default list does. */
class PageScope(val board: TaskBoard, val now: ZonedDateTime, val vm: TasksViewModel, val row: @Composable (Task, Boolean) -> Unit)

/** The chips that move between pages. The open one is filled; the tags are `tasks-view-<name>`. */
@Composable
fun ViewChips(view: TaskView, onGo: (TaskView) -> Unit) {
    val pages = listOf(
        TaskView.All to R.string.tasks_view_all, TaskView.Today to R.string.tasks_section_today, TaskView.Upcoming to R.string.tasks_section_upcoming,
        TaskView.Projects to R.string.tasks_view_projects, TaskView.Browse to R.string.tasks_view_filters, TaskView.Search("") to R.string.tasks_view_search,
        TaskView.Completed to R.string.tasks_view_completed, TaskView.Productivity to R.string.tasks_view_productivity,
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        pages.forEach { (page, label) ->
            val name = if (page is TaskView.Search) "search" else page.key
            val selected = when (view) {
                is TaskView.Project -> page == TaskView.Projects
                is TaskView.Label, is TaskView.Filter -> page == TaskView.Browse
                is TaskView.Search -> page is TaskView.Search
                else -> view == page
            }
            // tabs, not a row of boxes: only the page you are on has a shape
            FilterChip(selected, { onGo(page) }, { Text(stringResource(label)) }, Modifier.testTag("tasks-view-$name"), shape = CircleShape, border = null)
        }
    }
}

fun LazyListScope.page(view: TaskView, s: PageScope) {
    when (view) {
        TaskView.All -> Unit
        TaskView.Projects -> projects(s)
        TaskView.Browse -> filters(s)
        TaskView.Productivity -> item(key = "productivity") { Productivity(s) }
        is TaskView.Search -> search(view, s)
        TaskView.Upcoming -> { item(key = "week") { Week(s) }; blocks(view, s) }
        is TaskView.Project -> {
            val project = s.board.project(view.id) ?: return
            item(key = "project-head") { ProjectHead(project, s) }
            when (project.view) {
                "board" -> item(key = "board") { Board(project, s) }
                "calendar" -> item(key = "calendar") { MonthCalendar(project, s) }
                else -> blocks(view, s)
            }
        }
        TaskView.Completed -> {
            blocks(view, s)
            if (s.board.activity.isNotEmpty()) {
                item(key = "activity-head") { Heading(stringResource(R.string.tasks_activity)) }
                items(s.board.activity.sortedByDescending { it.at }.take(100), key = { "act-${it.id}" }) { a ->
                    Text(
                        Instant.ofEpochMilli(a.at).atZone(s.now.zone).format(DateTimeFormatter.ofPattern("d MMM HH:mm")) + "  " + a.kind + "  " + a.title,
                        Modifier.padding(horizontal = 20.dp, vertical = 6.dp).testTag("activity-${a.id}"), fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        else -> blocks(view, s)
    }
}

/** The view's blocks, with "sort" and "group" on top and, on Today, "reschedule all" beside Overdue. */
private fun LazyListScope.blocks(view: TaskView, s: PageScope) {
    val sort = s.board.prefs.sort[view.key]
    val group = s.board.prefs.group[view.key]
    val blocks = TaskList.build(view, s.board, s.now, sort, group)
    if (view != TaskView.Completed) item(key = "order") { OrderRow(sort, group, s.vm) }
    if (blocks.all { it.tasks.isEmpty() && it.sectionId == null }) item(key = "page-empty") { Empty(stringResource(R.string.tasks_page_empty)) }
    val manual = view is TaskView.Project && (sort == null || sort == "manual") && (group == null || group == "section")
    blocks.forEach { block ->
        if (block.title.isNotEmpty()) item(key = "block-${block.key}") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 40.dp).testTag(if (block.sectionId != null) "section-${block.sectionId}" else "tasks-block-${block.key}"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(block.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text("${block.tasks.size}", fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                if (block.key == "overdue") TextButton(
                    { s.vm.run(Org.RescheduleOverdue(app.talkto.model.WhenParser.parse("today", s.now)!!)) }, Modifier.testTag("tasks-reschedule-all"),
                ) { Text(stringResource(R.string.tasks_reschedule_all)) }
                if (block.sectionId != null) {
                    val section = s.board.sections.firstOrNull { it.id == block.sectionId }
                    val project = section?.let { s.board.project(it.projectId) }
                    if (section != null && project != null) Menu("section-menu-${section.id}", listOf(stringResource(R.string.task_delete) to { s.vm.run(Org.DeleteSection(section.name, project.name)) }))
                }
            }
        }
        items(block.tasks, key = { "v-${block.key}-${it.id}" }) { t -> if (manual && !t.done) Draggable(t, s) else s.row(t, false) }
    }
}

/** A row with a grip: drag it up or down to reorder (across a section heading to move it there). TalkBack gets the same as two actions. */
@Composable
private fun Draggable(t: Task, s: PageScope) {
    var dy by remember(t.id) { mutableFloatStateOf(0f) }
    val step = with(LocalDensity.current) { 58.dp.toPx() }
    val up = stringResource(R.string.tasks_move_up); val down = stringResource(R.string.tasks_move_down)
    Row(Modifier.fillMaxWidth().graphicsLayer { translationY = dy }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { s.row(t, false) }
        Box(
            Modifier.size(48.dp).testTag("task-grip-${t.id}")
                .pointerInput(t.id) {
                    detectDragGestures(
                        onDragEnd = { val by = (dy / step).roundToInt(); dy = 0f; if (by != 0) s.vm.move(t.id, by) },
                        onDragCancel = { dy = 0f },
                    ) { change, amount -> change.consume(); dy += amount.y }
                }
                .semantics {
                    contentDescription = "Reorder ${t.title}"
                    customActions = listOf(CustomAccessibilityAction(up) { s.vm.move(t.id, -1); true }, CustomAccessibilityAction(down) { s.vm.move(t.id, 1); true })
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Lucide.GripVertical, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun OrderRow(sort: String?, group: String?, vm: TasksViewModel) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Choice("tasks-sort", stringResource(R.string.tasks_sort) + ": " + (sort ?: "default"), TaskSort.keys, vm::sort)
        Choice("tasks-group", stringResource(R.string.tasks_group) + ": " + (group ?: "default"), TaskList.groupKeys, vm::group)
    }
}

@Composable
private fun Choice(tag: String, label: String, keys: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }, Modifier.testTag(tag)) { Text(label, fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(open, { open = false }) { keys.forEach { k -> DropdownMenuItem({ Text(k) }, { open = false; onPick(k) }, Modifier.testTag("$tag-$k")) } }
    }
}

@Composable
private fun Menu(tag: String, items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.testTag(tag)) { Icon(Lucide.EllipsisVertical, stringResource(R.string.tasks_more)) }
        DropdownMenu(open, { open = false }) { items.forEachIndexed { i, (label, act) -> DropdownMenuItem({ Text(label) }, { open = false; act() }, Modifier.testTag("$tag-$i")) } }
    }
}

@Composable
private fun NameDialog(title: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, Modifier.testTag("tasks-name-field"), singleLine = true) },
        confirmButton = { TextButton({ if (name.isNotBlank()) { onName(name.trim()); onDismiss() } }, Modifier.testTag("tasks-name-ok")) { Text(stringResource(R.string.task_ok)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.task_cancel)) } },
    )
}

@Composable
private fun AddRow(label: String, tag: String, onName: (String) -> Unit) {
    var ask by remember { mutableStateOf(false) }
    TextButton({ ask = true }, Modifier.padding(horizontal = 12.dp).testTag(tag)) { Text(label) }
    if (ask) NameDialog(label, { ask = false }, onName)
}

@Composable
private fun Empty(text: String) = Text(text, Modifier.padding(horizontal = 20.dp, vertical = 24.dp).testTag("tasks-empty"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

/** A ruled row: a colour dot (data the person chose), a name, a count, and a menu. */
@Composable
private fun NamedRow(name: String, color: String, count: Int, tag: String, indent: Int = 0, star: Boolean = false, menu: List<Pair<String, () -> Unit>>, onClick: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(start = (20 + indent * 20).dp, end = 8.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(projectColor(color)))
            Text(name, Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (star) Icon(Lucide.Star, stringResource(R.string.tasks_favorite), Modifier.padding(end = 8.dp).size(14.dp))
            Text("$count", fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Menu("$tag-menu", menu)
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

/** The colours a person can give a project or label; "grey" is the default. */
@Composable
fun projectColor(name: String): androidx.compose.ui.graphics.Color = when (name) {
    "red" -> androidx.compose.ui.graphics.Color(0xFFD4534F)
    "orange" -> androidx.compose.ui.graphics.Color(0xFFD9822B)
    "yellow" -> androidx.compose.ui.graphics.Color(0xFFC9A227)
    "green" -> androidx.compose.ui.graphics.Color(0xFF3F9B4F)
    "teal" -> androidx.compose.ui.graphics.Color(0xFF1FA58A)
    "blue" -> androidx.compose.ui.graphics.Color(0xFF3B82D9)
    "purple" -> androidx.compose.ui.graphics.Color(0xFF7B61FF)
    "pink" -> androidx.compose.ui.graphics.Color(0xFFD65A93)
    else -> MaterialTheme.colorScheme.outline
}

private fun LazyListScope.projects(s: PageScope) {
    val open = s.board.tasks.filter { !it.done && it.parentId == null }.groupingBy { it.projectId }.eachCount()
    val live = s.board.projects.filter { !it.archived }
    // favourites first, then the tree: a project under its parent, indented
    fun tree(parent: Long?, depth: Int): List<Pair<Project, Int>> =
        live.filter { p -> if (parent == null) p.parentId == null || live.none { it.id == p.parentId } else p.parentId == parent }
            .sortedWith(compareBy({ !it.favorite }, { it.sort }, { it.id })).flatMap { listOf(it to depth) + tree(it.id, depth + 1) }
    items(tree(null, 0), key = { "p-${it.first.id}" }) { (p, depth) -> ProjectRowItem(p, depth, open[p.id] ?: 0, s) }
    item(key = "add-project") { AddRow(stringResource(R.string.tasks_add_project), "project-add") { s.vm.run(Org.CreateProject(it)) } }
    val archived = s.board.projects.filter { it.archived }
    if (archived.isNotEmpty()) {
        item(key = "archived-head") { Heading(stringResource(R.string.tasks_archived)) }
        items(archived, key = { "a-${it.id}" }) { p ->
            NamedRow(p.name, p.color, open[p.id] ?: 0, "project-${p.id}", menu = listOf(stringResource(R.string.tasks_unarchive) to { s.vm.run(Org.ArchiveProject(p.name, false)) })) { s.vm.go(TaskView.Project(p.id)) }
        }
    }
    val templates = s.board.prefs.templates
    if (templates.isNotEmpty()) {
        item(key = "templates-head") { Heading(stringResource(R.string.tasks_templates)) }
        items(templates, key = { "tpl-${it.name}" }) { t ->
            var ask by remember { mutableStateOf(false) }
            TextButton({ ask = true }, Modifier.padding(horizontal = 12.dp).testTag("template-${t.name}")) { Text(stringResource(R.string.tasks_use_template, t.name)) }
            if (ask) NameDialog(stringResource(R.string.tasks_add_project), { ask = false }) { s.vm.run(Org.UseTemplate(t.name, it)) }
        }
    }
}

@Composable
private fun ProjectRowItem(p: Project, depth: Int, count: Int, s: PageScope) {
    var sub by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(false) }
    val menu = buildList {
        add(stringResource(if (p.favorite) R.string.tasks_unfavorite else R.string.tasks_favorite) to { s.vm.run(Org.Favorite(p.name, !p.favorite, false)) })
        add(stringResource(R.string.tasks_colour) to { color = true })
        add(stringResource(R.string.tasks_save_template) to { s.vm.run(Org.SaveTemplate(p.name, p.name)) })
        if (p.id != Project.INBOX) {
            add(stringResource(R.string.tasks_add_subproject) to { sub = true })
            add(stringResource(R.string.tasks_archive) to { s.vm.run(Org.ArchiveProject(p.name, true)) })
            add(stringResource(R.string.task_delete) to { s.vm.run(Org.DeleteProject(p.name)) })
        }
    }
    NamedRow(p.name, p.color, count, "project-${p.id}", depth, p.favorite, menu) { s.vm.go(TaskView.Project(p.id)) }
    if (sub) NameDialog(stringResource(R.string.tasks_add_subproject), { sub = false }) { s.vm.run(Org.CreateProject(it, p.name)) }
    if (color) ColorDialog({ color = false }) { s.vm.run(Org.Color(p.name, it, false)) }
}

@Composable
private fun ColorDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tasks_colour)) },
        text = { Column { Project.colors.forEach { c -> TextButton({ onPick(c); onDismiss() }, Modifier.testTag("colour-$c")) { Box(Modifier.padding(end = 8.dp).size(10.dp).clip(CircleShape).background(projectColor(c))); Text(c) } } } },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.task_cancel)) } },
    )
}

@Composable
private fun ProjectHead(p: Project, s: PageScope) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp).testTag("tasks-project-head"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(projectColor(p.color)))
        Text(p.name, Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        // list, board, calendar, and round again: the button names where it goes
        val next = when (p.view) { "list" -> "board"; "board" -> "calendar"; else -> "list" }
        TextButton({ s.vm.run(Org.ProjectLayout(p.name, next)) }, Modifier.testTag("project-layout")) {
            Text(stringResource(when (next) { "board" -> R.string.tasks_as_board; "calendar" -> R.string.tasks_as_calendar; else -> R.string.tasks_as_list }))
        }
    }
    AddRow(stringResource(R.string.tasks_add_section), "section-add") { s.vm.run(Org.CreateSection(it, p.name)) }
}

/** Sections as columns. A card's grip drags it sideways into another column; its menu does the same without a gesture. */
@Composable
private fun Board(p: Project, s: PageScope) {
    val tasks = s.board.tasks.filter { !it.done && it.parentId == null && it.projectId == p.id }.sortedWith(TaskSort.by("manual"))
    val sections = s.board.sections.filter { it.projectId == p.id }.sortedBy { it.sort }
    val columns = listOf<Pair<app.talkto.model.Section?, List<Task>>>(null to tasks.filter { t -> sections.none { it.id == t.sectionId } }) + sections.map { c -> c to tasks.filter { it.sectionId == c.id } }
    val width = 300.dp
    val step = with(LocalDensity.current) { width.toPx() }
    val none = stringResource(R.string.task_section_none)
    fun moveTo(t: Task, column: Int) {
        val target = columns.getOrNull(column.coerceIn(0, columns.lastIndex))?.first
        if (target?.id != t.sectionId) s.vm.save(t.copy(sectionId = target?.id))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("tasks-board"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        columns.forEachIndexed { i, (section, list) ->
            Column(Modifier.width(width).testTag("board-column-${section?.id ?: 0}")) {
                Text("${section?.name ?: none}  ${list.size}", Modifier.padding(8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                list.forEach { t ->
                    var dx by remember(t.id) { mutableFloatStateOf(0f) }
                    Column(Modifier.fillMaxWidth().graphicsLayer { translationX = dx }) {
                        s.row(t, false)
                        Row {
                            Box(
                                Modifier.size(48.dp).testTag("task-grip-${t.id}").semantics { contentDescription = "Drag ${t.title}" }.pointerInput(t.id, i) {
                                    detectDragGestures(onDragEnd = { val by = (dx / step).roundToInt(); dx = 0f; if (by != 0) moveTo(t, i + by) }, onDragCancel = { dx = 0f }) { change, amount -> change.consume(); dx += amount.x }
                                },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Lucide.GripVertical, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Menu("board-move-${t.id}", columns.mapIndexed { j, (c, _) -> stringResource(R.string.tasks_move_to, c?.name ?: none) to { moveTo(t, j) } })
                        }
                    }
                }
            }
        }
    }
}

/** A month of the project: each day carries how many tasks it holds; tapping a day lists them underneath. */
@Composable
private fun MonthCalendar(p: Project, s: PageScope) {
    val zone = s.now.zone
    var month by remember { mutableStateOf(java.time.YearMonth.from(s.now)) }
    var picked by remember { mutableStateOf(s.now.toLocalDate()) }
    val byDay = s.board.tasks.filter { !it.done && it.projectId == p.id && it.dueAt != null }.groupBy { Instant.ofEpochMilli(it.dueAt!!).atZone(zone).toLocalDate() }
    Column(Modifier.fillMaxWidth().testTag("tasks-calendar-month")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ month = month.minusMonths(1) }, Modifier.testTag("calendar-previous")) { Text("‹") }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ month = month.plusMonths(1) }, Modifier.testTag("calendar-next")) { Text("›") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            java.time.DayOfWeek.entries.forEach {
                Text(it.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Modifier.weight(1f), fontFamily = TalktoMono, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        val blanks = month.atDay(1).dayOfWeek.value - 1   // Monday first
        val cells = List<LocalDate?>(blanks) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                (0..6).forEach { i ->
                    val d = week.getOrNull(i)
                    if (d == null) Spacer(Modifier.weight(1f)) else Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                            .background(if (d == picked) MaterialTheme.colorScheme.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { picked = d }.testTag("calendar-day-$d"),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${d.dayOfMonth}", fontFamily = TalktoMono, fontSize = 14.sp, fontWeight = if (d == s.now.toLocalDate()) FontWeight.Bold else FontWeight.Normal)
                        Text(byDay[d]?.size?.toString() ?: " ", fontFamily = TalktoMono, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        byDay[picked].orEmpty().sortedWith(TaskSort.by("date")).forEach { s.row(it, true) }
    }
}

private fun LazyListScope.filters(s: PageScope) {
    item(key = "filters-head") { Heading(stringResource(R.string.tasks_view_filters)) }
    item(key = "filter-field") {
        var query by remember { mutableStateOf("") }
        Column(Modifier.padding(horizontal = 20.dp)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("filter-field"), singleLine = true, shape = CircleShape, placeholder = { Text(stringResource(R.string.tasks_filter_hint)) })
            Row {
                TextButton({ if (query.isNotBlank()) s.vm.go(TaskView.Filter(query.trim())) }, Modifier.testTag("filter-run")) { Text(stringResource(R.string.tasks_filter_run)) }
                TextButton({ if (query.isNotBlank()) s.vm.run(Org.SaveFilter(query.trim(), query.trim())) }, Modifier.testTag("filter-save")) { Text(stringResource(R.string.task_save)) }
            }
        }
    }
    items(s.board.prefs.filters, key = { "f-${it.name}" }) { f ->
        NamedRow(f.name, "grey", s.board.tasks.count { !it.done && app.talkto.model.TaskFilter.matches(f.query, it, s.board, s.now) }, "filter-saved-${f.name}", menu = listOf(stringResource(R.string.task_delete) to { s.vm.run(Org.DeleteFilter(f.name)) })) { s.vm.go(TaskView.Filter(f.query)) }
    }
    val quick = listOf("today", "overdue", "7 days", "no date", "p1", "recurring")
    items(quick, key = { "q-$it" }) { q -> TextButton({ s.vm.go(TaskView.Filter(q)) }, Modifier.padding(horizontal = 12.dp).testTag("filter-$q")) { Text(q, fontFamily = TalktoMono) } }
    item(key = "labels-head") { Heading(stringResource(R.string.task_edit_labels)) }
    val counts = s.board.tasks.filter { !it.done }.flatMap { it.labels }.groupingBy { it.lowercase() }.eachCount()
    items(s.board.labels.sortedWith(compareBy({ !it.favorite }, { it.name.lowercase() })), key = { "l-${it.id}" }) { l ->
        var color by remember { mutableStateOf(false) }
        NamedRow(
            "@${l.name}", l.color, counts[l.name.lowercase()] ?: 0, "label-${l.id}", star = l.favorite,
            menu = listOf(
                stringResource(if (l.favorite) R.string.tasks_unfavorite else R.string.tasks_favorite) to { s.vm.run(Org.Favorite(l.name, !l.favorite, true)) },
                stringResource(R.string.tasks_colour) to { color = true },
                stringResource(R.string.task_delete) to { s.vm.run(Org.DeleteLabel(l.name)) },
            ),
        ) { s.vm.go(TaskView.Label(l.name)) }
        if (color) ColorDialog({ color = false }) { s.vm.run(Org.Color(l.name, it, true)) }
    }
    item(key = "add-label") { AddRow(stringResource(R.string.tasks_add_label), "label-add") { s.vm.run(Org.CreateLabel(it)) } }
}

private fun LazyListScope.search(view: TaskView.Search, s: PageScope) {
    item(key = "search-field") {
        OutlinedTextField(
            view.query, { s.vm.go(TaskView.Search(it)) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("tasks-search"), singleLine = true, shape = CircleShape,
            placeholder = { Text(stringResource(R.string.tasks_view_search)) },
        )
    }
    if (view.query.isNotBlank()) blocks(view, s)
}

/** The next seven days with how much each holds, and the phone's calendar events if the person let talkto read them. */
@Composable
private fun Week(s: PageScope) {
    val context = LocalContext.current
    val zone = s.now.zone
    var on by remember { mutableStateOf(s.vm.calendar && allowed(context)) }
    var events by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> on = granted; s.vm.calendar = granted }
    LaunchedEffect(on) { events = if (on) withContext(Dispatchers.IO) { calendarEvents(context, s.now.toLocalDate(), zone) } else emptyList() }
    val days = (0L..6L).map { s.now.toLocalDate().plusDays(it) }
    fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val counts = s.board.tasks.filter { !it.done && it.dueAt != null }.groupingBy { dayOf(it.dueAt!!) }.eachCount()
    Column(Modifier.testTag("tasks-week")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            days.forEach { d ->
                Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.format(DateTimeFormatter.ofPattern("EEE")), fontFamily = TalktoMono, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${d.dayOfMonth}", fontFamily = TalktoMono, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(counts[d]?.toString() ?: "·", fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tasks_calendar), Modifier.weight(1f))
            Switch(on, { want -> if (!want) { on = false; s.vm.calendar = false } else if (allowed(context)) { on = true; s.vm.calendar = true } else ask.launch(Manifest.permission.READ_CALENDAR) }, Modifier.testTag("tasks-calendar"))
        }
        events.forEach { (at, title) ->
            Text(
                Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern("EEE d HH:mm")) + "  " + title,
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp).testTag("tasks-calendar-event"), fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/** Read only, seven days from [from]. A provider that is missing or refuses shows nothing. */
private fun calendarEvents(context: Context, from: LocalDate, zone: ZoneId): List<Pair<Long, String>> = runCatching {
    val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, start); ContentUris.appendId(it, from.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()) }.build()
    context.contentResolver.query(uri, arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.TITLE), null, null, CalendarContract.Instances.BEGIN)?.use { c ->
        buildList { while (c.moveToNext() && size < 50) add(c.getLong(0) to c.getString(1).orEmpty()) }
    }.orEmpty()
}.getOrDefault(emptyList())

@Composable
private fun Productivity(s: PageScope) {
    val karma = s.board.prefs.karma
    val r = Karma.report(s.board.activity, karma, s.now)
    Column(Modifier.padding(horizontal = 20.dp).testTag("tasks-productivity"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Spacer(Modifier.height(8.dp))
        @Composable fun fact(label: String, value: String, tag: String) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Text(value, fontFamily = TalktoMono) }
            HorizontalDivider(color = ruleColor())
        }
        fact(stringResource(R.string.tasks_karma), "${r.points}  ${r.level}", "karma-points")
        fact(stringResource(R.string.tasks_today_goal), "${r.today} / ${karma.dailyGoal}", "karma-today")
        fact(stringResource(R.string.tasks_week_goal), "${r.week} / ${karma.weeklyGoal}", "karma-week")
        fact(stringResource(R.string.tasks_daily_streak), "${r.dailyStreak}", "karma-daily-streak")
        fact(stringResource(R.string.tasks_weekly_streak), "${r.weeklyStreak}", "karma-weekly-streak")
        Stepper(stringResource(R.string.tasks_daily_goal), karma.dailyGoal, "goal-daily") { n -> s.vm.karma { it.copy(dailyGoal = n) } }
        Stepper(stringResource(R.string.tasks_weekly_goal), karma.weeklyGoal, "goal-weekly") { n -> s.vm.karma { it.copy(weeklyGoal = n) } }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tasks_vacation), Modifier.weight(1f))
            Switch(karma.vacation, { v -> s.vm.karma { it.copy(vacation = v) } }, Modifier.testTag("karma-vacation"))
        }
        Text(stringResource(R.string.tasks_days_off), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..7).forEach { d ->
                FilterChip(d in karma.daysOff, { s.vm.karma { it.copy(daysOff = if (d in it.daysOff) it.daysOff - d else it.daysOff + d) } }, { Text(java.time.DayOfWeek.of(d).name.take(3)) }, Modifier.testTag("day-off-$d"))
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, tag: String, onSet: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        TextButton({ onSet((value - 1).coerceAtLeast(1)) }, Modifier.testTag("$tag-less")) { Text("−") }
        Text("$value", Modifier.testTag(tag), fontFamily = TalktoMono)
        TextButton({ onSet(value + 1) }, Modifier.testTag("$tag-more")) { Text("+") }
    }
}
