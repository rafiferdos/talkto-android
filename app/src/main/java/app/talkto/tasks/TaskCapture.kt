package app.talkto.tasks

import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.model.Command
import app.talkto.model.EditOp
import app.talkto.model.Repeats
import app.talkto.model.Task
import app.talkto.model.TaskCommands
import app.talkto.model.TaskMatch
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Everything that makes tasks out of words, in one place that outlives any screen: what was said to the Tasks page's microphone, what was typed in its
 * field, and the text of a note ("Make tasks"). Each task is saved and its reminder set; [status] tells the page what happened so it can offer Undo.
 * A recording that finishes while the page is closed is still turned into tasks. Spoken changes to existing tasks ("mark X done", "move X to Friday") go
 * through the same functions, so alarms always follow, and a change that matches no task (or two) is asked about, never turned into a new task.
 */
@Singleton
class TaskCapture @Inject constructor(
    private val controller: VoiceController,
    private val extractor: TaskExtractor,
    private val tasks: TaskRepository,
    private val reminders: ReminderScheduler,
    private val dictations: DictationRepository,
    private val settings: SettingsRepository,
) {
    sealed interface Status {
        data object Idle : Status
        /** The words are in; the tasks are being read out of them. */
        data object Finding : Status
        /** [reminder] is true when at least one of them will alert, so the page can check the permissions that needs. */
        data class Added(val ids: List<Long>, val reminder: Boolean, val serial: Long) : Status
        /** Nothing in the words reads as something to do. */
        data class Nothing(val serial: Long) : Status
        /**
         * The words changed existing tasks (or asked for a change that needs an answer): [added] are new, [before] are the tasks as they were (Undo puts them back),
         * [changed] are the ids touched, [pending] is a change that could not be made on its own.
         */
        data class Changed(val added: List<Long>, val before: List<Task>, val changed: List<Long>, val reminder: Boolean, val pending: Pending?, val serial: Long) : Status
    }

    /**
     * A spoken change that needs the person: [candidates] are the tasks it could mean (empty: none matched); [needsTime] says a reminder was asked for a task that
     * has no time. [words] is everything that was said and [alone] that this was the only command in it, so "Add as a new task" is safe to offer.
     */
    data class Pending(val op: EditOp, val phrase: String, val candidates: List<Task>, val words: String, val alone: Boolean, val needsTime: Boolean = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status
    private var serial = 0L
    private var lastDictation = 0L
    /** The task the last command touched: "it" and "that" mean this one. */
    @Volatile private var touched: Long? = null

    init {
        scope.launch {
            controller.state.collect { s ->
                // keyed on the dictation, so a state seen twice (a rebuilt screen, a retry) never adds the tasks twice
                if (s is VoiceState.Done && s.origin == Origin.Tasks && s.dictationId != 0L && s.dictationId != lastDictation) {
                    lastDictation = s.dictationId
                    val text = dictations.get(s.dictationId)?.text.orEmpty()
                    controller.acknowledge()
                    add(text, plain = false, source = s.dictationId)
                }
            }
        }
    }

    /**
     * Reads [text] and does what it says: new tasks, and (when [edits] is on) changes to the open ones. [plain] skips the model (a typed line: no need to wait
     * for one). A note's text ("Make tasks") never changes tasks, so [edits] is off there.
     */
    suspend fun add(text: String, plain: Boolean, source: Long? = null, edits: Boolean = true): Status {
        _status.value = Status.Finding
        val now = ZonedDateTime.now()
        val open = if (edits) runCatching { tasks.open() }.getOrDefault(emptyList()) else emptyList()
        val commands = runCatching {
            if (plain) TaskCommands.plain(text, now, open, touched) else extractor.plan(text, now, open, touched).commands
        }.getOrDefault(emptyList())
        return perform(commands, text, source)
    }

    private suspend fun perform(commands: List<Command>, words: String, source: Long?): Status {
        val now = ZonedDateTime.now()
        val added = mutableListOf<Task>()
        val before = LinkedHashMap<Long, Task>()
        val changed = mutableListOf<Long>()
        val current = HashMap<Long, Task>()
        var pending: Pending? = null
        var reminder = false
        for (c in commands) when (c) {
            is Command.Add -> save(c.draft.toTask(source)).let { added += it; touched = it.id; reminder = reminder || it.remindAt != null }
            is Command.Edit -> when (val m = c.target) {
                is TaskMatch.Result.Match -> {
                    val original = m.task
                    val t = current[original.id] ?: original
                    var ok = true
                    when (c.op) {
                        EditOp.Complete -> { before.getOrPut(original.id) { original }; setDone(t, true) }
                        EditOp.Reopen -> { before.getOrPut(original.id) { original }; setDone(t, false) }
                        EditOp.Delete -> { before.getOrPut(original.id) { original }; delete(t.id) }
                        else -> {
                            val next = TaskCommands.change(c.op, t, now, settings.allDayMinute)
                            if (next == null) { ok = false; pending = pending ?: Pending(c.op, c.phrase, listOf(t), words, commands.size == 1, needsTime = true) }
                            else {
                                before.getOrPut(original.id) { original }
                                val saved = save(next)
                                current[original.id] = saved
                                reminder = reminder || (saved.remindAt != null && saved.remindAt != t.remindAt)
                            }
                        }
                    }
                    if (ok) { touched = original.id; if (original.id !in changed) changed += original.id }
                }
                is TaskMatch.Result.Ambiguous -> pending = pending ?: Pending(c.op, c.phrase, m.tasks, words, commands.size == 1)
                TaskMatch.Result.None -> pending = pending ?: Pending(c.op, c.phrase, emptyList(), words, commands.size == 1)
            }
        }
        val next = when {
            changed.isEmpty() && pending == null -> if (added.isEmpty()) Status.Nothing(++serial) else Status.Added(added.map { it.id }, reminder, ++serial)
            else -> Status.Changed(added.map { it.id }, before.values.toList(), changed, reminder, pending, ++serial)
        }
        _status.value = next
        return next
    }

    /** The person picked which task a [Pending] change meant. */
    suspend fun choose(p: Pending, task: Task): Status = perform(listOf(Command.Edit(p.op, p.phrase, TaskMatch.Result.Match(task))), p.words, null)

    /** The words named no task and the person wants them as a new task after all. */
    suspend fun addAsNew(p: Pending): Status = add(p.words, plain = true, edits = false)

    /** Saves [t] (new or edited) and sets or removes its alarm. An all-day task's alert is at Settings > Tasks and reminders' time, whoever worked the reminder out. */
    suspend fun save(t: Task): Task {
        val due = t.dueAt
        val fixed = if (t.remindAt != null && due != null && !t.dueHasTime) t.copy(remindAt = Repeats.alertAt(due, false, java.time.ZoneId.systemDefault(), settings.allDayMinute)) else t
        return tasks.upsert(fixed).also(reminders::schedule)
    }

    /** The all-day time was changed in Settings: every open all-day task with a reminder moves to it. */
    fun retimeAllDay() { scope.launch { tasks.open().filter { it.remindAt != null && it.dueAt != null && !it.dueHasTime }.forEach { save(it) } } }   // own scope: leaving Settings must not stop it half way

    /** Checks a task off (or back on). A repeating task is not finished by checking it: it moves on to its next day, like the notification's Done. */
    suspend fun setDone(t: Task, done: Boolean) {
        val zone = java.time.ZoneId.systemDefault()
        val next = if (done && t.repeat != null && t.dueAt != null) Repeats.next(t.dueAt!!, t.repeat!!, zone, maxOf(System.currentTimeMillis(), t.dueAt!!)) else null
        if (next != null) { save(t.copy(dueAt = next, remindAt = t.remindAt?.let { Repeats.alertAt(next, t.dueHasTime, zone, settings.allDayMinute) })); return }
        tasks.setDone(t.id, done); tasks.get(t.id)?.let(reminders::schedule)
    }

    suspend fun delete(id: Long) { tasks.delete(id); reminders.cancel(id) }

    /** Takes back a batch (the review strip's Undo). */
    suspend fun undo(ids: List<Long>) { ids.forEach { delete(it) }; clear() }

    /** Takes back everything one utterance did: its new tasks go, every changed task is put back as it was (a deleted one comes back, its alarm with it). */
    suspend fun undo(s: Status.Changed) {
        s.added.forEach { delete(it) }
        s.before.forEach { save(it) }
        clear()
    }

    fun clear() { _status.value = Status.Idle }
}
