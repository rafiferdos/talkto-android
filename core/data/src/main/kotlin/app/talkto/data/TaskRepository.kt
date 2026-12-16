package app.talkto.data

import app.talkto.model.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Clock

/** To-dos: the open ones (soonest due first, no date last), the finished ones, and the ones with a reminder to schedule. */
class TaskRepository(private val db: TalktoDatabase, private val clock: Clock = Clock.systemUTC()) {
    private val dao get() = db.tasks()
    private val steps = ListSerializer(String.serializer())

    /** Inserts (id 0) or updates; returns it as stored. A task deleted while it was open for editing comes back as a new one. */
    suspend fun upsert(t: Task): Task {
        val now = clock.millis()
        val old = if (t.id != 0L) dao.get(t.id) else null
        val id = if (old != null) { dao.update(row(t.copy(createdAt = old.createdAt, updatedAt = now))); t.id }
        else dao.insert(row(t.copy(id = 0, createdAt = t.createdAt.takeIf { it != 0L } ?: now, updatedAt = now)))
        return get(id)!!
    }

    suspend fun get(id: Long): Task? = dao.get(id)?.let(::task)

    suspend fun setDone(id: Long, done: Boolean) {
        val t = dao.get(id) ?: return
        dao.update(t.copy(doneAt = if (done) clock.millis() else null, updatedAt = clock.millis()))
    }

    suspend fun delete(id: Long) { dao.delete(id) }

    suspend fun open(): List<Task> = dao.open().map(::task)
    suspend fun done(limit: Int = 200): List<Task> = dao.done(limit).map(::task)
    suspend fun all(): List<Task> = dao.all().map(::task)

    /** Open tasks that want an alert: what the scheduler sets alarms for. */
    suspend fun withReminders(): List<Task> = dao.reminders().map(::task)

    fun observeOpen(): Flow<List<Task>> = db.invalidationTracker.createFlow("tasks").map { open() }
    fun observeDone(limit: Int = 200): Flow<List<Task>> = db.invalidationTracker.createFlow("tasks").map { done(limit) }

    /** Adds a task from an export unless one with the same title and creation time is here. */
    suspend fun importTask(t: Task): Boolean {
        if (dao.sameCount(t.title, t.createdAt) > 0) return false
        dao.insert(row(t.copy(id = 0)))
        return true
    }

    private fun row(t: Task) = TaskRow(
        t.id, t.title, t.detail, Json.encodeToString(steps, t.steps), t.dueAt, t.dueHasTime, t.remindAt, t.repeat, t.priority, t.doneAt,
        t.createdAt, t.updatedAt, t.sourceDictationId, t.sort,
    )

    private fun task(r: TaskRow) = Task(
        r.id, r.title, r.detail, runCatching { Json.decodeFromString(steps, r.steps) }.getOrDefault(emptyList()), r.dueAt, r.dueHasTime, r.remindAt,
        r.repeat, r.priority, r.doneAt, r.createdAt, r.updatedAt, r.sourceDictationId, r.sort,
    )
}
