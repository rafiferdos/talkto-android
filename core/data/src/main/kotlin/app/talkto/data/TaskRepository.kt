package app.talkto.data

import androidx.room3.withWriteTransaction
import app.talkto.model.Activity
import app.talkto.model.Comment
import app.talkto.model.Label
import app.talkto.model.Project
import app.talkto.model.Reminder
import app.talkto.model.Section
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock

/**
 * The Tasks area: to-dos with their projects, sections, labels, comments, reminders and activity. Changes made by [app.talkto.model.TaskEngine]
 * are saved as the difference between two boards ([commit]); the single-task calls serve the scheduler and the notification.
 */
class TaskRepository(private val db: TalktoDatabase, private val clock: Clock = Clock.systemUTC()) {
    private val dao get() = db.tasks()

    /** Inserts (id 0) or updates; returns it as stored. A task deleted while it was open for editing comes back as a new one. */
    suspend fun upsert(t: Task): Task = db.withWriteTransaction {
        val now = clock.millis()
        val old = if (t.id != 0L) dao.get(t.id) else null
        val id = if (old != null) { dao.update(row(t.copy(createdAt = old.createdAt, updatedAt = now))); t.id }
        else dao.insert(row(t.copy(id = 0, createdAt = t.createdAt.takeIf { it != 0L } ?: now, updatedAt = now)))
        links(t.copy(id = id), labelIds(t.labels))
        get(id)!!
    }

    suspend fun get(id: Long): Task? = dao.get(id)?.let { r -> tasks(listOf(r)).single() }

    suspend fun setDone(id: Long, done: Boolean) {
        val t = dao.get(id) ?: return
        dao.update(t.copy(doneAt = if (done) clock.millis() else null, updatedAt = clock.millis()))
    }

    /** [id] and its sub-tasks, with their labels, reminders and comments. */
    suspend fun delete(id: Long) {
        dao.children(id).forEach { delete(it) }
        dao.unlabel(id); dao.deleteRemindersOf(id); dao.deleteCommentsOf(id); dao.delete(id)
    }

    suspend fun open(): List<Task> = tasks(dao.open())
    suspend fun done(limit: Int = 200): List<Task> = tasks(dao.done(limit))
    suspend fun all(): List<Task> = tasks(dao.all())

    /** Open tasks that want an alert: what the scheduler sets alarms for. */
    suspend fun withReminders(): List<Task> = open().filter { it.hasReminder }

    fun observeOpen(): Flow<List<Task>> = db.invalidationTracker.createFlow("tasks", "task_labels", "reminders").map { open() }
    fun observeArchivedProjects(): Flow<Set<Long>> = db.invalidationTracker.createFlow("projects").map { dao.projects().filter { it.archived }.map { it.id }.toSet() }
    fun observeDone(limit: Int = 200): Flow<List<Task>> = db.invalidationTracker.createFlow("tasks").map { done(limit) }
    fun observeBoard(): Flow<TaskBoard> = db.invalidationTracker.createFlow("tasks", "projects", "sections", "labels_t", "task_labels", "comments", "reminders", "activity").map { board() }

    /** Everything, in one read. The Inbox is made here on a database that has never had it (a new install). */
    suspend fun board(): TaskBoard {
        var projects = dao.projects()
        if (projects.none { it.id == Project.INBOX }) { dao.insert(row(Project.inbox)); projects = dao.projects() }
        return TaskBoard(
            tasks = all(),
            projects = projects.map { Project(it.id, it.name, it.color, it.favorite, it.archived, it.parentId, it.view, it.sort) },
            sections = dao.sections().map { Section(it.id, it.projectId, it.name, it.sort) },
            labels = dao.labels().map { Label(it.id, it.name, it.color, it.favorite) },
            comments = dao.comments().map { Comment(it.id, it.taskId, it.text, it.audioPath, it.createdAt, it.filePath) },
            activity = dao.activity().map { Activity(it.id, it.kind, it.taskId, it.title, it.at, it.priority, it.projectId) },
        )
    }

    /**
     * Writes what differs between [before] and [after] and nothing else, so it also undoes: `commit(after, before)` puts back what was changed,
     * with the same ids. Rows with a negative id are new and get a real one. Returns [after] with the real ids.
     */
    suspend fun commit(before: TaskBoard, after: TaskBoard): TaskBoard = db.withWriteTransaction {
        /** Applies one table's difference; returns old (negative) id to new id. */
        suspend fun <T> table(old: List<T>, new: List<T>, id: (T) -> Long, insert: suspend (T) -> Long, update: suspend (T) -> Unit, delete: suspend (Long) -> Unit): Map<Long, Long> {
            val was = old.associateBy(id)
            val kept = new.map(id).toSet()
            old.filter { id(it) !in kept }.forEach { delete(id(it)) }
            val made = HashMap<Long, Long>()
            for (x in new) {
                val o = was[id(x)]
                if (o == null) made[id(x)] = insert(x) else if (o != x) update(x)
            }
            return made
        }

        val projects = table(before.projects, after.projects, { it.id }, { dao.insert(row(it.copy(id = it.id.coerceAtLeast(0), parentId = null))) }, { dao.update(row(it)) }, { dao.deleteProject(it) })
        fun project(id: Long) = projects[id] ?: id
        // a parent made in the same change is known only now
        for (p in after.projects) if (p.parentId != null && (p.id in projects || p.parentId in projects)) dao.update(row(p.copy(id = project(p.id), parentId = project(p.parentId!!))))

        val sections = table(
            before.sections, after.sections, { it.id },
            { dao.insert(SectionRow(it.id.coerceAtLeast(0), project(it.projectId), it.name, it.sort)) },
            { dao.update(SectionRow(it.id, project(it.projectId), it.name, it.sort)) }, { dao.deleteSection(it) },
        )
        val labels = table(
            before.labels, after.labels, { it.id },
            { dao.insert(TaskLabelRow(it.id.coerceAtLeast(0), it.name, it.color, it.favorite)) },
            { dao.update(TaskLabelRow(it.id, it.name, it.color, it.favorite)) }, { dao.deleteLabel(it) },
        )
        fun placed(t: Task, ids: Map<Long, Long>) = t.copy(
            id = ids[t.id] ?: t.id, projectId = project(t.projectId), sectionId = t.sectionId?.let { sections[it] ?: it }, parentId = t.parentId?.let { ids[it] ?: it },
        )
        val tasks = table(
            before.tasks, after.tasks, { it.id },
            { dao.insert(row(placed(it, emptyMap()).copy(id = it.id.coerceAtLeast(0)))) },
            { dao.update(row(placed(it, emptyMap()))) },
            { dao.unlabel(it); dao.deleteRemindersOf(it); dao.delete(it) },
        )
        val labelIds = after.labels.associate { it.name.lowercase() to (labels[it.id] ?: it.id) }
        val was = before.tasks.associateBy { it.id }
        for (t in after.tasks) {
            val old = was[t.id]
            val p = placed(t, tasks)
            if (old == null && t.parentId != null) dao.update(row(p))   // the parent's real id is known only now
            if (old == null || old.labels != t.labels || old.reminders != t.reminders) links(p, t.labels.mapNotNull { labelIds[it.lowercase()] })
        }
        fun task(id: Long) = tasks[id] ?: id
        table(
            before.comments, after.comments, { it.id },
            { dao.insert(CommentRow(it.id.coerceAtLeast(0), task(it.taskId), it.text, it.audioPath, it.createdAt, it.filePath)) },
            { dao.update(CommentRow(it.id, task(it.taskId), it.text, it.audioPath, it.createdAt, it.filePath)) }, { dao.deleteComment(it) },
        )
        table(
            before.activity, after.activity, { it.id },
            { dao.insert(ActivityRow(it.id.coerceAtLeast(0), it.kind, task(it.taskId), it.title, it.at, it.priority, project(it.projectId))) },
            {}, { dao.deleteActivity(it) },
        )
        board().copy(prefs = after.prefs)
    }

    /** Adds what an export holds and this phone does not (a task is the same when its title and creation time are); returns how many tasks were new. */
    suspend fun importBoard(file: TaskBoard): Int {
        val now = board()
        var next = -1L
        fun id() = next--
        val projects = now.projects.toMutableList()
        val projectIds = file.projects.associate { p -> p.id to (projects.firstOrNull { it.name.equals(p.name, true) }?.id ?: id().also { projects += p.copy(id = it, parentId = null) }) }
        for (p in file.projects) {
            val mine = projectIds.getValue(p.id)
            val parent = p.parentId?.let(projectIds::get) ?: continue
            projects.replaceAll { if (it.id == mine && mine < 0) it.copy(parentId = parent) else it }
        }
        val sections = now.sections.toMutableList()
        val sectionIds = file.sections.associate { s ->
            val project = projectIds[s.projectId] ?: Project.INBOX
            s.id to (sections.firstOrNull { it.projectId == project && it.name.equals(s.name, true) }?.id ?: id().also { sections += s.copy(id = it, projectId = project) })
        }
        val labels = now.labels.toMutableList()
        for (l in file.labels) if (labels.none { it.name.equals(l.name, true) }) labels += l.copy(id = id())
        val tasks = now.tasks.toMutableList()
        val fresh = HashSet<Long>()
        val taskIds = HashMap<Long, Long>()
        for (t in file.tasks) {
            val same = now.tasks.firstOrNull { it.title == t.title && it.createdAt == t.createdAt }
            taskIds[t.id] = same?.id ?: id().also { fresh += it }
        }
        for (t in file.tasks) {
            val mine = taskIds.getValue(t.id)
            if (mine !in fresh) continue
            tasks += t.copy(id = mine, projectId = projectIds[t.projectId] ?: Project.INBOX, sectionId = t.sectionId?.let(sectionIds::get), parentId = t.parentId?.let(taskIds::get))
        }
        val comments = now.comments + file.comments.filter { taskIds[it.taskId] in fresh }.map { it.copy(id = id(), taskId = taskIds.getValue(it.taskId)) }
        val seen = now.activity.map { Triple(it.kind, it.title, it.at) }.toSet()
        val activity = now.activity + file.activity.filter { Triple(it.kind, it.title, it.at) !in seen }.map { it.copy(id = id(), projectId = projectIds[it.projectId] ?: Project.INBOX) }
        commit(now, TaskBoard(tasks, projects, sections, labels, comments, activity))
        return fresh.size
    }

    private suspend fun labelIds(names: List<String>): List<Long> {
        if (names.isEmpty()) return emptyList()
        val have = dao.labels().associate { it.name.lowercase() to it.id }
        return names.map { have[it.lowercase()] ?: dao.insert(TaskLabelRow(0, it, "grey", false)) }
    }

    private suspend fun links(t: Task, labelIds: List<Long>) {
        dao.unlabel(t.id); dao.deleteRemindersOf(t.id)
        labelIds.forEach { dao.insert(TaskLabelLink(t.id, it)) }
        t.reminders.forEach { dao.insert(ReminderRow(0, t.id, it.at, it.offsetMin)) }
    }

    private suspend fun tasks(rows: List<TaskRow>): List<Task> {
        if (rows.isEmpty()) return emptyList()
        val names = dao.labels().associate { it.id to it.name }
        val labels = dao.labelLinks().groupBy({ it.taskId }, { names[it.labelId] })
        val reminders = dao.reminderRows().groupBy({ it.taskId }, { Reminder(it.at, it.offsetMin) })
        return rows.map { r ->
            Task(
                r.id, r.title, r.detail, r.dueAt, r.dueHasTime, r.remindAt, r.repeat, r.priority, r.doneAt, r.createdAt, r.updatedAt, r.sourceDictationId, r.sort,
                r.projectId, r.sectionId, r.parentId, labels[r.id].orEmpty().filterNotNull().sorted(), r.deadlineAt, r.durationMin, r.repeatFromDone, reminders[r.id].orEmpty(),
            )
        }
    }

    private fun row(t: Task) = TaskRow(
        t.id, t.title, t.detail, "[]", t.dueAt, t.dueHasTime, t.remindAt, t.repeat, t.priority, t.doneAt, t.createdAt, t.updatedAt, t.sourceDictationId, t.sort,
        t.projectId, t.sectionId, t.parentId, t.deadlineAt, t.durationMin, t.repeatFromDone,
    )

    private fun row(p: Project) = ProjectRow(p.id, p.name, p.color, p.favorite, p.archived, p.parentId, p.view, p.sort)
}
