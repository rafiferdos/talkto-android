package app.talkto.rn

import android.content.Context
import android.net.Uri
import app.talkto.R
import app.talkto.model.Due
import app.talkto.model.FileStore
import app.talkto.model.Karma
import app.talkto.model.Names
import app.talkto.model.Org
import app.talkto.model.Project
import app.talkto.model.Reminder
import app.talkto.model.Repeats
import app.talkto.model.Task
import app.talkto.model.TaskBlock
import app.talkto.model.TaskBoard
import app.talkto.model.TaskFilter
import app.talkto.model.TaskGroups
import app.talkto.model.TaskList
import app.talkto.model.TaskSort
import app.talkto.model.TaskSyntax
import app.talkto.model.TaskView
import app.talkto.model.WhenParser
import app.talkto.tasks.TaskCapture
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

// What the Tasks page shows and what it sends back, in plain maps. Pure but for the strings, so TasksBridgeTest calls these directly.

internal fun viewOf(key: String): TaskView {
    val (kind, rest) = key.substringBefore(':') to key.substringAfter(':', "")
    return when (kind) {
        "today" -> TaskView.Today; "upcoming" -> TaskView.Upcoming; "projects" -> TaskView.Projects; "filters" -> TaskView.Browse
        "completed" -> TaskView.Completed; "productivity" -> TaskView.Productivity
        "project" -> TaskView.Project(rest.toLong()); "label" -> TaskView.Label(rest); "filter" -> TaskView.Filter(rest); "search" -> TaskView.Search(rest)
        else -> TaskView.All
    }
}

private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
private fun format(ms: Long, pattern: String, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern(pattern))

private fun row(t: Task, board: TaskBoard, now: ZonedDateTime, underDay: Boolean): Map<String, Any?> {
    val zone = now.zone
    val ms = now.toInstant().toEpochMilli()
    val subs = board.subtasks(t.id)
    return mapOf(
        "id" to t.id, "title" to t.title, "detail" to t.detail, "done" to t.done,
        "due" to TaskGroups.dueLabel(t, ms, zone, underDay),
        "late" to (!t.done && t.dueAt != null && if (t.dueHasTime) t.dueAt!! < ms else day(t.dueAt!!, zone) < now.toLocalDate()),
        "bell" to t.hasReminder, "repeat" to t.repeat, "priority" to t.priority.coerceIn(0, 3), "labels" to t.labels,
        "deadline" to t.deadlineAt?.let { "{" + format(it, "d MMM", zone) + "}" },
        "project" to board.project(t.projectId)?.takeIf { it.id != Project.INBOX }?.let { mapOf("id" to it.id, "name" to it.name, "color" to it.color) },
        "subs" to mapOf("done" to subs.count { it.done }, "all" to subs.size),
        "comments" to board.comments(t.id).size,
    )
}

/** Everything the open page shows. [events] are the calendar's next seven days (start to title), or null when the person did not ask for them. */
internal fun tasksPage(context: Context, board: TaskBoard, view: TaskView, now: ZonedDateTime, events: List<Pair<Long, String>>?): Map<String, Any?> {
    val zone = now.zone
    val ms = now.toInstant().toEpochMilli()
    val today = now.toLocalDate()
    val archived = board.projects.filter { it.archived }.map { it.id }.toSet()
    val open = board.tasks.filter { !it.done }
    val groups = TaskGroups.page(open, archived, ms, zone)
    val project = (view as? TaskView.Project)?.let { board.project(it.id) }
    val sort = board.prefs.sort[view.key]
    val group = board.prefs.group[view.key]

    fun block(key: String, title: String, tasks: List<Task>, sectionId: Long? = null, underDay: Boolean = false, reschedule: Boolean = false) = mapOf(
        "key" to key, "title" to title, "sectionId" to sectionId, "count" to tasks.size, "canReschedule" to reschedule, "rows" to tasks.map { row(it, board, now, underDay) },
    )

    val blocks: List<Map<String, Any?>> = when {
        view == TaskView.All -> buildList {
            if (groups.overdue.isNotEmpty()) add(block("overdue", context.getString(R.string.tasks_section_overdue), groups.overdue))
            if (groups.today.isNotEmpty()) add(block("today", context.getString(R.string.tasks_section_today), groups.today))
            groups.upcoming.forEach { add(block("day-${it.date}", it.date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), it.tasks, underDay = true)) }
            if (groups.someday.isNotEmpty()) add(block("someday", context.getString(R.string.tasks_section_someday), groups.someday))
            val done = board.tasks.filter { it.done }.sortedByDescending { it.doneAt }.take(200)
            if (done.isNotEmpty()) add(block("done", context.getString(R.string.tasks_section_done), done))
        }
        view == TaskView.Projects || view == TaskView.Browse || view == TaskView.Productivity || (view is TaskView.Search && view.query.isBlank()) -> emptyList()
        project?.view == "calendar" -> open.filter { it.projectId == project.id && it.dueAt != null }.sortedWith(TaskSort.by("date"))
            .groupBy { day(it.dueAt!!, zone) }.map { (d, l) -> block("day-$d", d.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), l, underDay = true) }
        else -> {
            // a board is always its sections, in the order the person dragged them into
            val built: List<TaskBlock> = if (project?.view == "board") TaskList.build(view, board, now, "manual", "section") else TaskList.build(view, board, now, sort, group)
            built.map { block(it.key, it.title, it.tasks, it.sectionId, reschedule = it.key == "overdue") }
        }
    }

    val counts = open.filter { it.parentId == null }.groupingBy { it.projectId }.eachCount()
    val live = board.projects.filter { !it.archived }
    // favourites first, then the tree: a project under its parent
    fun tree(parent: Long?, depth: Int): List<Pair<Project, Int>> =
        live.filter { p -> if (parent == null) p.parentId == null || live.none { it.id == p.parentId } else p.parentId == parent }
            .sortedWith(compareBy({ !it.favorite }, { it.sort }, { it.id })).flatMap { listOf(it to depth) + tree(it.id, depth + 1) }
    val projects = (tree(null, 0) + board.projects.filter { it.archived }.map { it to 0 }).map { (p, depth) ->
        mapOf(
            "id" to p.id, "name" to p.name, "color" to p.color, "depth" to depth, "count" to (counts[p.id] ?: 0), "favorite" to p.favorite, "archived" to p.archived, "layout" to p.view,
            "sections" to board.sections.filter { it.projectId == p.id }.sortedBy { it.sort }.map { mapOf("id" to it.id, "name" to it.name) },
        )
    }
    val labelCounts = open.flatMap { it.labels }.groupingBy { it.lowercase() }.eachCount()
    val dayCounts = open.filter { it.dueAt != null }.groupingBy { day(it.dueAt!!, zone) }.eachCount()
    val late = groups.overdue.size

    return mapOf(
        "view" to view.key,
        "title" to context.getString(R.string.tasks_title),
        "summary" to if (late > 0) context.getString(R.string.tasks_summary_overdue, groups.openCount, late) else context.getString(R.string.tasks_summary, groups.openCount),
        "manual" to (view is TaskView.Project && (sort == null || sort == "manual") && (group == null || group == "section")),
        "sort" to sort, "group" to group,
        "blocks" to blocks,
        "projects" to projects,
        "labels" to board.labels.sortedWith(compareBy({ !it.favorite }, { it.name.lowercase() }))
            .map { mapOf("id" to it.id, "name" to it.name, "color" to it.color, "favorite" to it.favorite, "count" to (labelCounts[it.name.lowercase()] ?: 0)) },
        "filters" to board.prefs.filters.map { f -> mapOf("name" to f.name, "query" to f.query, "count" to open.count { TaskFilter.matches(f.query, it, board, now) }) },
        "templates" to board.prefs.templates.map { it.name },
        "week" to if (view != TaskView.Upcoming) null else (0L..6L).map { today.plusDays(it) }.map { d ->
            mapOf(
                "day" to d.toString(), "name" to d.format(DateTimeFormatter.ofPattern("EEE")), "tasks" to (dayCounts[d] ?: 0),
                "events" to events.orEmpty().filter { day(it.first, zone) == d }.map { format(it.first, "EEE d HH:mm", zone) + "  " + it.second },
            )
        },
        "month" to if (project?.view != "calendar") null else open.filter { it.projectId == project.id && it.dueAt != null }.groupingBy { day(it.dueAt!!, zone) }.eachCount()
            .map { (d, n) -> mapOf("day" to d.toString(), "tasks" to n) },
        "activity" to if (view != TaskView.Completed) null else board.activity.sortedByDescending { it.at }.take(100)
            .map { mapOf("id" to it.id, "at" to format(it.at, "d MMM HH:mm", zone), "kind" to it.kind, "title" to it.title) },
        "goals" to if (view != TaskView.Productivity) null else board.prefs.karma.let { k ->
            val r = Karma.report(board.activity, k, now)
            mapOf(
                "points" to r.points, "level" to r.level, "today" to r.today, "week" to r.week, "daily" to k.dailyGoal, "weekly" to k.weeklyGoal,
                "streak" to r.dailyStreak, "weekStreak" to r.weeklyStreak, "vacation" to k.vacation, "daysOff" to k.daysOff.sorted(),
            )
        },
        "today" to today.toString(), "tomorrow" to today.plusDays(1).toString(),
        "calendar" to (events != null),
    )
}

// ---- the sheet of one task -------------------------------------------------------------------------------------------

internal fun dayLabel(day: String): String = LocalDate.parse(day).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy"))

internal fun taskDetail(context: Context, board: TaskBoard, id: Long, files: FileStore, zone: ZoneId = ZoneId.systemDefault()): Map<String, Any?>? {
    val t = board.task(id) ?: return null
    return mapOf(
        "id" to t.id, "title" to t.title, "detail" to t.detail,
        "day" to t.dueAt?.let { day(it, zone).toString() },
        "time" to if (t.dueHasTime) t.dueAt?.let { format(it, "HH:mm", zone) } else null,
        "deadline" to t.deadlineAt?.let { day(it, zone).toString() },
        "duration" to t.durationMin, "remind" to (t.remindAt != null),
        "reminders" to t.reminders.map { r ->
            mapOf("at" to r.at, "offset" to r.offsetMin, "label" to (r.offsetMin?.let { context.getString(R.string.task_reminder_before, it) } ?: r.at?.let { format(it, "EEE d MMM HH:mm", zone) }.orEmpty()))
        },
        "repeat" to t.repeat, "repeatFromDone" to t.repeatFromDone, "priority" to t.priority.coerceIn(0, 3),
        "projectId" to t.projectId, "sectionId" to t.sectionId, "labels" to t.labels,
        "subs" to board.subtasks(t.id).map { mapOf("id" to it.id, "title" to it.title, "done" to it.done) },
        "comments" to board.comments(t.id).map { c ->
            mapOf("id" to c.id, "text" to c.text, "audio" to c.audioPath, "picture" to c.filePath?.let { p -> Uri.fromFile(files.file(p)).toString() })
        },
    )
}

/** [old] with what the sheet holds. Times are put together here, and the alert at the task's time follows the switch. */
internal fun edited(old: Task, d: Map<String, Any?>, zone: ZoneId): Task {
    val date = (d["day"] as String?)?.let(LocalDate::parse)
    val time = (d["time"] as String?)?.let(LocalTime::parse)
    val due = date?.let { day -> (time?.let { day.atTime(it) } ?: day.atStartOfDay()).atZone(zone).toInstant().toEpochMilli() }
    val repeat = (d["repeat"] as String?).takeIf { due != null }
    return old.copy(
        title = (d["title"] as String).trim().ifEmpty { old.title }, detail = (d["detail"] as String).trim(),
        dueAt = due, dueHasTime = due != null && time != null,
        remindAt = if (d["remind"] == true && due != null) Repeats.alertAt(due, time != null, zone) else null,
        repeat = repeat, repeatFromDone = d["repeatFromDone"] == true && repeat != null,
        priority = (d["priority"] as Number).toInt(),
        deadlineAt = (d["deadline"] as String?)?.let { LocalDate.parse(it).atStartOfDay(zone).toInstant().toEpochMilli() },
        durationMin = (d["duration"] as Number?)?.toInt(),
        reminders = (d["reminders"] as List<*>).map { it as Map<*, *> }.map { Reminder((it["at"] as Number?)?.toLong(), (it["offset"] as Number?)?.toInt()) },
        projectId = (d["projectId"] as Number).toLong(), sectionId = (d["sectionId"] as Number?)?.toLong(),
        labels = (d["labels"] as List<*>).map { (it as String).trim() }.filter { it.isNotEmpty() }.distinct(),
    )
}

/** The sheet's sub-tasks. A new one has an id below zero. */
internal fun subtasksOf(d: Map<String, Any?>): List<Task> = (d["subs"] as List<*>).map { it as Map<*, *> }.mapIndexed { i, s ->
    Task(id = (s["id"] as Number).toLong(), title = s["title"] as String, doneAt = if (s["done"] == true) System.currentTimeMillis() else null, sort = i + 1)
}

internal fun dueOf(to: String, now: ZonedDateTime): Due? =
    if (to.length == 10 && to[4] == '-') Due(LocalDate.parse(to).atStartOfDay(now.zone).toInstant().toEpochMilli(), false, null, to, emptyList()) else WhenParser.parse(to, now)

// ---- quick add -------------------------------------------------------------------------------------------------------

/** What quick add understands in [text], to show under the field. */
internal fun read(text: String, board: TaskBoard, now: ZonedDateTime = ZonedDateTime.now()): List<Map<String, String>> {
    val mods = TaskSyntax.read(text, now, Names.of(board))
    val zone = now.zone
    return buildList {
        fun put(tag: String, value: String) { add(mapOf("tag" to tag, "value" to value)) }
        WhenParser.parse(mods.strip(text), now)?.let { d ->
            put("quickadd-date", format(d.at, if (d.hasTime) "EEE d MMM HH:mm" else "EEE d MMM", zone))
            d.repeat?.let { put("quickadd-repeat", it) }
        }
        mods.project?.let { put("quickadd-project", "#$it") }
        mods.section?.let { put("quickadd-section", "/$it") }
        mods.labels.forEach { put("quickadd-label", "@$it") }
        mods.priority?.let { put("quickadd-priority", "p${4 - it}") }
        mods.deadlineAt?.let { put("quickadd-deadline", "{" + format(it, "d MMM", zone) + "}") }
        mods.durationMin?.let { put("quickadd-duration", "$it min") }
        mods.remindBefore.forEach { put("quickadd-reminder", "−$it min") }
    }
}

/** The stretches of [text] quick add read, as start and end. None when folding changed the length (Bangla composed letters): the positions would be off. */
internal fun marks(text: String, board: TaskBoard, now: ZonedDateTime = ZonedDateTime.now()): List<List<Int>> {
    if (WhenParser.fold(text).length != text.length) return emptyList()
    return (TaskSyntax.read(text, now, Names.of(board)).spans + WhenParser.parse(text, now)?.spans.orEmpty())
        .filter { it.first >= 0 && it.last < text.length }.map { listOf(it.first, it.last + 1) }
}

// ---- the buttons that do what a sentence would -----------------------------------------------------------------------

/** [name] is the class name in `TaskCommands.kt`; [a] are its arguments in order, as text. */
internal fun orgOf(name: String, a: List<String?>, now: ZonedDateTime): Org {
    fun s(i: Int) = a[i]!!
    fun on(i: Int) = a[i].toBoolean()
    return when (name) {
        "CreateProject" -> Org.CreateProject(s(0), a.getOrNull(1))
        "ArchiveProject" -> Org.ArchiveProject(s(0), on(1))
        "DeleteProject" -> Org.DeleteProject(s(0))
        "ProjectLayout" -> Org.ProjectLayout(s(0), s(1))
        "CreateSection" -> Org.CreateSection(s(0), s(1))
        "DeleteSection" -> Org.DeleteSection(s(0), s(1))
        "CreateLabel" -> Org.CreateLabel(s(0))
        "DeleteLabel" -> Org.DeleteLabel(s(0))
        "Favorite" -> Org.Favorite(s(0), on(1), a.getOrNull(2)?.toBoolean())
        "Color" -> Org.Color(s(0), s(1), a.getOrNull(2)?.toBoolean())
        "RescheduleOverdue" -> Org.RescheduleOverdue(WhenParser.parse(a.getOrNull(0) ?: "today", now)!!)
        "SaveTemplate" -> Org.SaveTemplate(s(0), s(1))
        "UseTemplate" -> Org.UseTemplate(s(0), s(1))
        "SaveFilter" -> Org.SaveFilter(s(0), s(1))
        "DeleteFilter" -> Org.DeleteFilter(s(0))
        else -> error(name)
    }
}

// ---- what just happened ----------------------------------------------------------------------------------------------

/** Turns [TaskCapture.Status] into the strip and the question the page shows. A status is worked out once, so it gets one change number. */
internal class StatusText {
    /** The question that waits for an answer; it stays after the status is dismissed. */
    @Volatile var pending: TaskCapture.Pending? = null
    private var last = -1L
    private var made: Map<String, Any?> = emptyMap()

    @Synchronized fun of(context: Context, status: TaskCapture.Status, keep: (TaskCapture.Change) -> Int): Map<String, Any?> {
        val serial = when (status) {
            is TaskCapture.Status.Added -> status.serial
            is TaskCapture.Status.Changed -> status.serial
            is TaskCapture.Status.Nothing -> status.serial
            is TaskCapture.Status.Said -> status.serial
            TaskCapture.Status.Idle -> return mapOf<String, Any?>("kind" to "idle")
            TaskCapture.Status.Finding -> return mapOf<String, Any?>("kind" to "finding")
        }
        if (serial == last) return made
        last = serial
        val body: Map<String, Any?> = when (status) {
            is TaskCapture.Status.Added -> mapOf<String, Any?>(
                "kind" to "added", "ids" to status.ids, "reminder" to status.reminder, "change" to status.change?.let(keep),
                "text" to context.resources.getQuantityString(R.plurals.tasks_added, status.ids.size, status.ids.size),
            )
            is TaskCapture.Status.Changed -> {
                val answer = status.answer
                val any = status.changed.isNotEmpty() || status.added.isNotEmpty()
                pending = status.pending
                mapOf<String, Any?>(
                    "kind" to "changed", "ids" to status.added + status.changed, "reminder" to status.reminder,
                    "text" to (answer ?: if (any) context.getString(R.string.tasks_changed, status.added.size, status.changed.size) else null),
                    "answer" to (answer != null), "change" to if (answer == null && any) keep(status.change) else null,
                    "which" to status.pending?.let { p ->
                        mapOf<String, Any?>(
                            "phrase" to context.getString(if (p.needsTime) R.string.tasks_which_time else if (p.candidates.isEmpty()) R.string.tasks_which_none else R.string.tasks_which, p.phrase),
                            "options" to if (p.needsTime) emptyList() else p.candidates.map { mapOf<String, Any?>("id" to it.id, "title" to it.title) },
                            "canAdd" to (!p.needsTime && p.alone),
                        )
                    },
                )
            }
            is TaskCapture.Status.Nothing -> mapOf<String, Any?>("kind" to "nothing", "text" to context.getString(R.string.tasks_nothing))
            is TaskCapture.Status.Said -> mapOf<String, Any?>("kind" to "said", "text" to status.text)
            else -> emptyMap()
        }
        made = body + ("serial" to serial)
        return made
    }
}
