package app.talkto.model

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the Tasks area holds. A row with a negative id is new: the repository gives it its real one. */
data class TaskBoard(
    val tasks: List<Task> = emptyList(),
    val projects: List<Project> = listOf(Project.inbox),
    val sections: List<Section> = emptyList(),
    val labels: List<Label> = emptyList(),
    val comments: List<Comment> = emptyList(),
    val activity: List<Activity> = emptyList(),
    val prefs: TaskPrefs = TaskPrefs(),
) {
    fun task(id: Long) = tasks.firstOrNull { it.id == id }
    fun project(id: Long) = projects.firstOrNull { it.id == id }
    fun projectNamed(name: String) = projects.firstOrNull { it.name.equals(name.trim(), true) }
    fun subtasks(id: Long) = tasks.filter { it.parentId == id }.sortedBy { it.sort }
    fun comments(id: Long) = comments.filter { it.taskId == id }.sortedBy { it.createdAt }
}

/** A change that could not be made on its own: which of [candidates] was meant, or (empty) no task matched; [needsTime]: it has no time to ring at. */
data class Unresolved(val op: EditOp, val phrase: String, val candidates: List<Task>, val needsTime: Boolean = false)

data class TaskOutcome(
    val board: TaskBoard,
    val added: List<Long> = emptyList(),
    val changed: List<Long> = emptyList(),
    /** Where the words asked to go. */
    val view: TaskView? = null,
    /** A spoken question's answer, or why something could not be done. */
    val answer: String? = null,
    val pending: Unresolved? = null,
    /** At least one new alert was made, so the permissions are worth checking. */
    val reminder: Boolean = false,
    val undo: Boolean = false,
    val touched: Long? = null,
)

/**
 * The one place a task changes: voice, taps, the widget and the notification all come here. Pure, so the same code is tested on the JVM and runs
 * in the app. The app saves the difference between the board it gave and the board it got back, and Undo saves the difference the other way.
 */
object TaskEngine {
    fun apply(board: TaskBoard, commands: List<Command>, now: ZonedDateTime, allDayMinute: Int = Repeats.ALL_DAY_MINUTE, source: Long? = null, last: Long? = null): TaskOutcome {
        val run = Run(board, now, allDayMinute, source, last)
        commands.forEach { run.command(it, commands.size == 1) }
        return TaskOutcome(run.board, run.added, run.changed.filter { it !in run.added }, run.view, run.answer, run.pending, run.reminder, run.undo, run.touched)
    }

    /** Checks [id] off (or back on): a repeating task moves to its next time instead of finishing; finishing a task finishes its sub-tasks. */
    fun setDone(board: TaskBoard, id: Long, done: Boolean, now: ZonedDateTime, allDayMinute: Int = Repeats.ALL_DAY_MINUTE): TaskBoard =
        Run(board, now, allDayMinute, null, null).also { it.done(id, done) }.board

    /** [id] and everything under it goes, with its comments. */
    fun delete(board: TaskBoard, id: Long, now: ZonedDateTime): TaskBoard = Run(board, now, Repeats.ALL_DAY_MINUTE, null, null).also { it.remove(id) }.board

    /** A task made or edited by hand: new names become projects and labels, an all-day alert gets the chosen time. */
    fun save(board: TaskBoard, task: Task, now: ZonedDateTime, allDayMinute: Int = Repeats.ALL_DAY_MINUTE): Pair<TaskBoard, Long> {
        val run = Run(board, now, allDayMinute, null, null)
        val id = run.put(task)
        return run.board to id
    }

    /**
     * Drags task [id] [by] places in its project's manual list, where a section heading counts as a place, so dragging past a heading moves the
     * task into that section. The new order is written to `sort`.
     */
    fun move(board: TaskBoard, id: Long, by: Int): TaskBoard {
        val task = board.task(id) ?: return board
        val open = board.tasks.filter { !it.done && it.parentId == null && it.projectId == task.projectId }.sortedWith(TaskSort.by("manual"))
        val sections = board.sections.filter { it.projectId == task.projectId }.sortedBy { it.sort }
        // a heading is (section id, null), a task is (its section, itself); the part without a section has no heading
        val entries: MutableList<Pair<Long?, Task?>> = (
            open.filter { t -> sections.none { it.id == t.sectionId } }.map { null as Long? to it } +
                sections.flatMap { s -> listOf<Pair<Long?, Task?>>(s.id to null) + open.filter { it.sectionId == s.id }.map { s.id to it } }
            ).toMutableList()
        val from = entries.indexOfFirst { it.second?.id == id }
        if (from < 0 || by == 0) return board
        val moved = entries.removeAt(from)
        val to = (from + by).coerceIn(0, entries.size)
        entries.add(to, moved)
        var section: Long? = null
        var order = 0
        val placed = HashMap<Long, Pair<Long?, Int>>()
        for ((s, t) in entries) if (t == null) section = s else placed[t.id] = section to ++order
        return board.copy(tasks = board.tasks.map { t -> placed[t.id]?.let { (s, n) -> t.copy(sectionId = s, sort = n) } ?: t })
    }

    /** A project made from a saved template. */
    fun useTemplate(board: TaskBoard, template: Template, name: String, now: ZonedDateTime): TaskBoard =
        Run(board, now, Repeats.ALL_DAY_MINUTE, null, null).also { it.instantiate(template, name) }.board

    fun templateOf(board: TaskBoard, projectId: Long, name: String): Template {
        val sections = board.sections.filter { it.projectId == projectId }.sortedBy { it.sort }
        val tasks = board.tasks.filter { it.projectId == projectId && it.parentId == null && !it.done }.sortedBy { it.sort }
        return Template(
            name, sections.map { it.name },
            tasks.map { t -> TemplateTask(t.title, t.detail, sections.firstOrNull { it.id == t.sectionId }?.name, t.priority, t.labels, board.subtasks(t.id).map { it.title }) },
        )
    }

    private class Run(var board: TaskBoard, val now: ZonedDateTime, val allDayMinute: Int, val source: Long?, val last: Long?) {
        val zone: ZoneId = now.zone
        val nowMs = now.toInstant().toEpochMilli()
        val added = mutableListOf<Long>()
        val changed = mutableListOf<Long>()
        var view: TaskView? = null
        var answer: String? = null
        var pending: Unresolved? = null
        var reminder = false
        var undo = false
        var touched: Long? = last

        private fun <T> newId(list: List<T>, id: (T) -> Long) = minOf(0L, list.minOfOrNull(id) ?: 0L) - 1

        private fun log(kind: String, t: Task) {
            board = board.copy(activity = board.activity + Activity(newId(board.activity) { it.id }, kind, t.id, t.title, nowMs, t.priority, t.projectId))
        }

        private fun replace(t: Task) { board = board.copy(tasks = board.tasks.map { if (it.id == t.id) t.copy(updatedAt = nowMs) else it }) }

        private fun labelsExist(names: List<String>) {
            for (n in names) if (board.labels.none { it.name.equals(n, true) }) board = board.copy(labels = board.labels + Label(newId(board.labels) { it.id }, n))
        }

        fun projectFor(name: String, create: Boolean = true): Project? = board.projectNamed(name) ?: if (!create) null else {
            val p = Project(newId(board.projects) { it.id }, name.trim().replaceFirstChar { it.titlecase(Locale.ROOT) }, sort = (board.projects.maxOfOrNull { it.sort } ?: 0) + 1)
            board = board.copy(projects = board.projects + p)
            p
        }

        private fun sectionFor(name: String, projectId: Long): Section = board.sections.firstOrNull { it.projectId == projectId && it.name.equals(name, true) } ?: run {
            val s = Section(newId(board.sections) { it.id }, projectId, name.replaceFirstChar { it.titlecase(Locale.ROOT) }, (board.sections.maxOfOrNull { it.sort } ?: 0) + 1)
            board = board.copy(sections = board.sections + s)
            s
        }

        private fun nextSort(projectId: Long) = (board.tasks.filter { it.projectId == projectId }.maxOfOrNull { it.sort } ?: 0) + 1

        /** Adds [task] (id 0) or writes it over the one with its id; returns the id. */
        fun put(task: Task): Long {
            val due = task.dueAt
            var t = if (task.remindAt != null && due != null && !task.dueHasTime) task.copy(remindAt = Repeats.alertAt(due, false, zone, allDayMinute)) else task
            labelsExist(t.labels)
            val old = if (t.id != 0L) board.task(t.id) else null
            if (old != null) {
                replace(t)
                // a task moved to another project takes its sub-tasks with it
                if (old.projectId != t.projectId) board = board.copy(tasks = board.tasks.map { if (it.parentId == t.id) it.copy(projectId = t.projectId, sectionId = t.sectionId) else it })
                if (t.hasReminder && (t.remindAt != old.remindAt || t.reminders != old.reminders)) reminder = true
                return t.id
            }
            t = t.copy(id = newId(board.tasks) { it.id }, createdAt = t.createdAt.takeIf { it != 0L } ?: nowMs, updatedAt = nowMs, sort = if (t.sort != 0) t.sort else nextSort(t.projectId))
            board = board.copy(tasks = board.tasks + t)
            if (t.hasReminder) reminder = true
            log("added", t)
            return t.id
        }

        private fun add(d: TaskDraft, parent: Task? = null) {
            val projectId = parent?.projectId ?: d.project?.let { projectFor(it)!!.id } ?: Project.INBOX
            val sectionId = parent?.sectionId ?: d.section?.let { sectionFor(it, projectId).id }
            val id = put(d.toTask(source).copy(projectId = projectId, sectionId = sectionId, parentId = parent?.id))
            added += id
            touched = id
            d.steps.forEach { step -> put(Task(title = step, parentId = id, projectId = projectId, sectionId = sectionId, sourceDictationId = source)).also { added += it } }
        }

        fun done(id: Long, done: Boolean) {
            val t = board.task(id) ?: return
            if (!done) { replace(t.copy(doneAt = null)); return }
            if (t.done) return
            log("completed", t)
            val rule = t.repeat
            val due = t.dueAt
            if (rule != null && due != null) {
                // "every!" counts from the day it was done, keeping the time of day
                val from = if (t.repeatFromDone) now.toLocalDate().atTime(Instant.ofEpochMilli(due).atZone(zone).toLocalTime()).atZone(zone).toInstant().toEpochMilli() else due
                val next = Repeats.next(from, rule, zone, if (t.repeatFromDone) from else maxOf(nowMs, due))
                if (next != null) {
                    replace(t.copy(dueAt = next, remindAt = t.remindAt?.let { Repeats.alertAt(next, t.dueHasTime, zone, allDayMinute) }))
                    board = board.copy(tasks = board.tasks.map { if (it.parentId == id) it.copy(doneAt = null) else it })
                    return
                }
            }
            replace(t.copy(doneAt = nowMs))
            board.subtasks(id).filter { !it.done }.forEach { done(it.id, true) }
        }

        private fun family(id: Long): Set<Long> = setOf(id) + board.subtasks(id).flatMap { family(it.id) }

        fun remove(id: Long) {
            val t = board.task(id) ?: return
            log("deleted", t)
            val gone = family(id)
            board = board.copy(tasks = board.tasks.filter { it.id !in gone }, comments = board.comments.filter { it.taskId !in gone })
        }

        private fun duplicate(t: Task, parentId: Long?): Long {
            val id = put(t.copy(id = 0, parentId = parentId, doneAt = null, createdAt = 0, sort = 0))
            added += id
            board.subtasks(t.id).forEach { duplicate(it, id) }
            return id
        }

        fun command(c: Command, alone: Boolean) {
            when (c) {
                is Command.Add -> add(c.draft)
                is Command.Edit -> edit(c)
                is Command.Organise -> organise(c.org)
            }
        }

        private fun edit(c: Command.Edit) {
            val m = c.target
            if (m !is TaskMatch.Result.Match) {
                pending = pending ?: Unresolved(c.op, c.phrase, (m as? TaskMatch.Result.Ambiguous)?.tasks.orEmpty())
                return
            }
            val t = board.task(m.task.id) ?: return
            touched = t.id
            when (val op = c.op) {
                EditOp.Complete -> done(t.id, true)
                EditOp.Reopen -> done(t.id, false)
                EditOp.Delete -> remove(t.id)
                is EditOp.AddStep -> add(TaskDraft(op.step), parent = t)
                is EditOp.MoveProject -> {
                    val p = projectFor(op.name, create = false) ?: run { answer = "There is no project called ${op.name}."; return }
                    put(t.copy(projectId = p.id, sectionId = null, parentId = null, sort = nextSort(p.id)))
                }
                is EditOp.MoveSection -> put(t.copy(sectionId = sectionFor(op.name, t.projectId).id))
                is EditOp.Comment -> board = board.copy(comments = board.comments + Comment(newId(board.comments) { it.id }, t.id, op.text, op.audioPath, nowMs))
                EditOp.Duplicate -> duplicate(t, t.parentId)
                is EditOp.Under -> {
                    val parent = TaskMatch.find(op.parent, board.tasks.filter { !it.done && it.id !in family(t.id) }, last)
                    if (parent !is TaskMatch.Result.Match) { answer = "I could not tell which task \"${op.parent}\" is."; return }
                    put(t.copy(parentId = parent.task.id, projectId = parent.task.projectId, sectionId = parent.task.sectionId))
                }
                is EditOp.Position -> {
                    val sorts = board.tasks.filter { it.projectId == t.projectId }.map { it.sort }
                    put(t.copy(sort = if (op.top) sorts.min() - 1 else sorts.max() + 1))
                }
                else -> {
                    val next = TaskCommands.change(op, t, now, allDayMinute)
                    if (next == null) { pending = pending ?: Unresolved(op, c.phrase, listOf(t), needsTime = true); return }
                    put(next)
                }
            }
            if (t.id !in changed) changed += t.id
        }

        fun instantiate(template: Template, name: String) {
            val p = projectFor(name)!!
            template.sections.forEach { sectionFor(it, p.id) }
            template.tasks.forEach { tt ->
                val id = put(Task(title = tt.title, detail = tt.detail, priority = tt.priority, labels = tt.labels, projectId = p.id, sectionId = tt.section?.let { sectionFor(it, p.id).id }))
                added += id
                tt.subtasks.forEach { added += put(Task(title = it, parentId = id, projectId = p.id)) }
            }
        }

        private fun missing(kind: String, name: String) { answer = "There is no $kind called $name." }

        private fun withProject(name: String, block: (Project) -> Unit) { board.projectNamed(name)?.let(block) ?: missing("project", name) }

        private fun update(p: Project) { board = board.copy(projects = board.projects.map { if (it.id == p.id) p else it }) }
        private fun update(l: Label) { board = board.copy(labels = board.labels.map { if (it.id == l.id) l else it }) }
        private fun prefs(change: (TaskPrefs) -> TaskPrefs) { board = board.copy(prefs = change(board.prefs)) }

        private fun projectOrLabel(name: String, label: Boolean?, onProject: (Project) -> Unit, onLabel: (Label) -> Unit) {
            val p = if (label != true) board.projectNamed(name) else null
            val l = board.labels.firstOrNull { it.name.equals(name, true) }
            when {
                p != null -> onProject(p)
                l != null && label != false -> onLabel(l)
                else -> missing(if (label == true) "label" else "project", name)
            }
        }

        private fun organise(o: Org) {
            when (o) {
                is Org.CreateProject -> {
                    if (board.projectNamed(o.name) != null) { answer = "There is already a project called ${o.name}." }
                    else {
                        val parent = o.parent?.let { board.projectNamed(it) }
                        val p = projectFor(o.name)!!
                        if (parent != null) update(p.copy(parentId = parent.id))
                    }
                    board.projectNamed(o.name)?.let { view = TaskView.Project(it.id) }
                }
                is Org.ArchiveProject -> withProject(o.name) { if (it.id != Project.INBOX) update(it.copy(archived = o.archived)) }
                is Org.DeleteProject -> withProject(o.name) { p ->
                    if (p.id == Project.INBOX) { answer = "The Inbox stays."; return@withProject }
                    board.tasks.filter { it.projectId == p.id && it.parentId == null }.forEach { remove(it.id) }
                    board = board.copy(projects = board.projects.filter { it.id != p.id }.map { if (it.parentId == p.id) it.copy(parentId = p.parentId) else it }, sections = board.sections.filter { it.projectId != p.id })
                }
                is Org.ProjectLayout -> withProject(o.name) { update(it.copy(view = if (o.board) "board" else "list")); view = TaskView.Project(it.id) }
                is Org.CreateSection -> withProject(o.project) { sectionFor(o.name, it.id); view = TaskView.Project(it.id) }
                is Org.DeleteSection -> withProject(o.project) { p ->
                    val s = board.sections.firstOrNull { it.projectId == p.id && it.name.equals(o.name, true) } ?: return@withProject missing("section", o.name)
                    board = board.copy(sections = board.sections - s, tasks = board.tasks.map { if (it.sectionId == s.id) it.copy(sectionId = null) else it })
                }
                is Org.CreateLabel -> labelsExist(listOf(o.name))
                is Org.DeleteLabel -> {
                    val l = board.labels.firstOrNull { it.name.equals(o.name, true) } ?: return missing("label", o.name)
                    board = board.copy(labels = board.labels - l, tasks = board.tasks.map { t -> t.copy(labels = t.labels.filterNot { it.equals(l.name, true) }) })
                }
                is Org.Favorite -> projectOrLabel(o.name, o.label, { update(it.copy(favorite = o.on)) }, { update(it.copy(favorite = o.on)) })
                is Org.Color -> projectOrLabel(o.name, o.label, { update(it.copy(color = o.color)) }, { update(it.copy(color = o.color)) })
                is Org.Show -> view = when (val v = o.view) {
                    is TaskView.Project -> if (v.id != 0L) v else board.projectNamed(o.name)?.let { TaskView.Project(it.id) } ?: run { missing("project", o.name); null }
                    // a saved filter is asked for by its name
                    is TaskView.Filter -> board.prefs.filters.firstOrNull { it.name.equals(v.query, true) }?.let { TaskView.Filter(it.query) } ?: v
                    else -> v
                }
                is Org.SaveFilter -> {
                    prefs { it.copy(filters = it.filters.filterNot { f -> f.name.equals(o.name, true) } + SavedFilter(o.name, o.query)) }
                    view = TaskView.Filter(o.query)
                }
                is Org.DeleteFilter ->
                    if (board.prefs.filters.none { it.name.equals(o.name, true) }) missing("filter", o.name)
                    else prefs { it.copy(filters = it.filters.filterNot { f -> f.name.equals(o.name, true) }) }
                is Org.RescheduleOverdue -> {
                    val late = TaskList.build(TaskView.All, board, now).firstOrNull { it.key == "overdue" }?.tasks.orEmpty()
                    val day = Instant.ofEpochMilli(o.due.at).atZone(zone).toLocalDate()
                    late.forEach { t ->
                        // each keeps its own time of day unless one was said
                        val time = if (o.due.hasTime) Instant.ofEpochMilli(o.due.at).atZone(zone).toLocalTime() else Instant.ofEpochMilli(t.dueAt!!).atZone(zone).toLocalTime()
                        val at = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
                        TaskCommands.change(EditOp.Reschedule(Due(at, t.dueHasTime || o.due.hasTime, null, "", emptyList())), t, now, allDayMinute)?.let { put(it); changed += t.id }
                    }
                    answer = if (late.isEmpty()) "Nothing is overdue." else "${late.size} overdue moved to ${day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))}."
                }
                is Org.WhatsDue -> {
                    val today = now.toLocalDate()
                    val (from, to) = when (o.day) { "tomorrow" -> today.plusDays(1) to today.plusDays(1); "this week" -> today to today.plusDays(6); else -> today to today }
                    val due = board.tasks.filter { !it.done && it.dueAt != null && Instant.ofEpochMilli(it.dueAt).atZone(zone).toLocalDate().let { d -> d in from..to } }.sortedBy { it.dueAt }
                    val late = if (o.day == "today") board.tasks.count { !it.done && it.dueAt != null && Instant.ofEpochMilli(it.dueAt).atZone(zone).toLocalDate() < today } else 0
                    answer = (if (due.isEmpty()) "Nothing is due ${o.day}." else "${due.size} due ${o.day}: ${due.joinToString(", ") { it.title }}.") + if (late > 0) " $late overdue." else ""
                    view = if (o.day == "today") TaskView.Today else TaskView.Upcoming
                }
                Org.Undo -> undo = true
                is Org.SaveTemplate -> withProject(o.project) { p ->
                    val t = templateOf(board, p.id, o.name)
                    prefs { it.copy(templates = it.templates.filterNot { x -> x.name.equals(o.name, true) } + t) }
                    answer = "Saved ${o.name} as a template."
                }
                is Org.UseTemplate -> {
                    val t = board.prefs.templates.firstOrNull { it.name.equals(o.template, true) } ?: return missing("template", o.template)
                    instantiate(t, o.project)
                    view = board.projectNamed(o.project)?.let { TaskView.Project(it.id) }
                }
                is Org.Goal -> { prefs { it.copy(karma = if (o.weekly) it.karma.copy(weeklyGoal = o.tasks) else it.karma.copy(dailyGoal = o.tasks)) }; view = TaskView.Productivity }
                is Org.Vacation -> { prefs { it.copy(karma = it.karma.copy(vacation = o.on)) }; view = TaskView.Productivity }
                is Org.DayOff -> { prefs { it.copy(karma = it.karma.copy(daysOff = if (o.off) it.karma.daysOff + o.day else it.karma.daysOff - o.day)) }; view = TaskView.Productivity }
                is Org.Sort -> prefs { it.copy(sort = it.sort + (CURRENT to o.key)) }
                is Org.Group -> prefs { it.copy(group = it.group + (CURRENT to o.key)) }
            }
        }
    }

    /** A spoken "sort by" or "group by" is stored under this key; the screen moves it to the view that is open. */
    const val CURRENT = "current"
}
