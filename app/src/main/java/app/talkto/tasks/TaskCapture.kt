package app.talkto.tasks

import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.model.Command
import app.talkto.model.EditOp
import app.talkto.model.Names
import app.talkto.model.Org
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.TaskCommands
import app.talkto.model.TaskEngine
import app.talkto.model.TaskExtraction
import app.talkto.model.TaskMatch
import app.talkto.model.TaskOutcome
import app.talkto.model.TaskView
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Everything that makes or changes tasks, in one place that outlives any screen: what was said to the Tasks page's microphone, what was typed in its
 * field, the text of a note ("Make tasks"), and every tap. Each change is worked out by [TaskEngine], saved as a difference, and its alarms set;
 * [status] tells the page what happened so it can offer Undo, and [view] is the page the words asked for. A recording that finishes while the page
 * is closed is still turned into tasks. A change that matches no task (or two) is asked about, never turned into a new task.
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
    /** What one action did, so Undo can put it back. */
    class Change(val before: TaskBoard, val after: TaskBoard)

    sealed interface Status {
        data object Idle : Status
        /** The words are in; the tasks are being read out of them. */
        data object Finding : Status
        /** Only new tasks. [reminder] is true when at least one of them will alert, so the page can check the permissions that needs. */
        data class Added(val ids: List<Long>, val reminder: Boolean, val serial: Long, val change: Change? = null) : Status
        /** Nothing in the words reads as something to do. */
        data class Nothing(val serial: Long) : Status
        /** Nothing was changed: a question's answer, a page that was asked for, or why something could not be done. */
        data class Said(val text: String?, val serial: Long) : Status
        /** Existing things changed (or a change needs an answer): [added] tasks are new, [changed] were touched, [pending] could not be done on its own. */
        data class Changed(val added: List<Long>, val changed: List<Long>, val reminder: Boolean, val pending: Pending?, val serial: Long, val change: Change, val answer: String? = null) : Status
    }

    /**
     * A spoken change that needs the person: [candidates] are the tasks it could mean (empty: none matched); [needsTime] says a reminder was asked for a task that
     * has no time. [words] is everything that was said and [alone] that this was the only command in it, so "Add as a new task" is safe to offer.
     */
    data class Pending(val op: EditOp, val phrase: String, val candidates: List<Task>, val words: String, val alone: Boolean, val needsTime: Boolean = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status
    private val _view = MutableStateFlow<TaskView>(TaskView.All)
    /** The page of the Tasks area that is open; voice moves it too. */
    val view: StateFlow<TaskView> = _view
    /** Set while the next recording is a comment on this task and not a command. */
    @Volatile var commentFor: Long? = null
    private var serial = 0L
    private var lastDictation = 0L
    private var lastChange: Change? = null
    /** The task the last command touched: "it" and "that" mean this one. */
    @Volatile private var touched: Long? = null

    init {
        scope.launch {
            controller.state.collect { s ->
                // keyed on the dictation, so a state seen twice (a rebuilt screen, a retry) never adds the tasks twice
                if (s is VoiceState.Done && s.origin == Origin.Tasks && s.dictationId != 0L && s.dictationId != lastDictation) {
                    lastDictation = s.dictationId
                    val record = dictations.get(s.dictationId)
                    controller.acknowledge()
                    val comment = commentFor.also { commentFor = null }
                    if (comment != null) comment(comment, record?.text.orEmpty(), record?.audioPath)
                    else add(record?.text.orEmpty(), plain = false, source = s.dictationId)
                }
            }
        }
    }

    fun go(view: TaskView) { _view.value = view }

    private val allDay get() = settings.allDayMinute

    private suspend fun board() = tasks.board().copy(prefs = settings.taskPrefs)

    /** Reads the board, lets [work] change it, saves the difference and sets the alarms. */
    private suspend fun <T> change(work: (TaskBoard, ZonedDateTime) -> Pair<TaskBoard, T>): Pair<Change, T> = lock.withLock {
        val before = board()
        val (after, value) = work(before, ZonedDateTime.now())
        val saved = tasks.commit(before, after)
        if (after.prefs != before.prefs) settings.taskPrefs = after.prefs
        reminders.sync(before, saved, allDay)
        Change(before, saved) to value
    }

    /**
     * Reads [text] and does what it says: new tasks, and (when [edits] is on) changes to what exists. [plain] skips the model (a typed line: no need to wait
     * for one). A note's text ("Make tasks") only ever adds, so [edits] is off there.
     */
    suspend fun add(text: String, plain: Boolean, source: Long? = null, edits: Boolean = true): Status {
        _status.value = Status.Finding
        val now = ZonedDateTime.now()
        val board = board()
        val open = if (edits) board.tasks.filter { !it.done } else emptyList()
        val names = Names.of(board)
        val commands = runCatching {
            when {
                !edits && plain -> TaskExtraction.fallback(text, now, names).map { Command.Add(it) }
                !edits -> extractor.extract(text, now).tasks.map { Command.Add(it) }
                plain -> TaskCommands.plain(text, now, open, touched, names)
                else -> extractor.plan(text, now, open, touched, names).commands
            }
        }.getOrDefault(emptyList())
        return perform(commands.map(::inView), text, source)
    }

    /** As in Todoist, a task added on a project's, a label's or Today's page goes there unless the words say otherwise. */
    private fun inView(c: Command): Command {
        if (c !is Command.Add) return c
        val d = c.draft
        return Command.Add(
            when (val v = _view.value) {
                is TaskView.Project -> if (d.project != null || v.id == app.talkto.model.Project.INBOX) d else d.copy(project = projectName(v.id))
                is TaskView.Label -> d.copy(labels = (d.labels + v.name).distinct())
                TaskView.Today -> if (d.dueAt != null) d else d.copy(dueAt = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
                else -> d
            },
        )
    }

    private var names: Map<Long, String> = emptyMap()
    private fun projectName(id: Long) = names[id]

    /** Runs commands made by the screen itself (a button that does what a sentence would). */
    suspend fun run(vararg commands: Command): Status = perform(commands.toList(), "", null)
    suspend fun run(org: Org): Status = run(Command.Organise(org))

    private suspend fun perform(commands: List<Command>, words: String, source: Long?): Status {
        if ((commands.singleOrNull() as? Command.Organise)?.org == Org.Undo) {
            val last = lastChange
            val next = if (last == null) Status.Said("There is nothing to undo.", ++serial) else { revert(last); Status.Said("Undone.", ++serial) }
            _status.value = next
            return next
        }
        val (change, outcome) = change { board, now ->
            names = board.projects.associate { it.id to it.name }
            val o: TaskOutcome = TaskEngine.apply(board, commands, now, allDay, source, touched)
            moveSort(o.board) to o
        }
        val made = change.after.tasks.map { it.id }.toSet() - change.before.tasks.map { it.id }.toSet()
        // a project made just now has its real id only after saving
        outcome.view?.let { v ->
            _view.value = if (v is TaskView.Project && v.id < 0) outcome.board.project(v.id)?.let { p -> change.after.projectNamed(p.name) }?.let { TaskView.Project(it.id) } ?: v else v
        }
        val added = change.after.tasks.filter { it.id in made && it.parentId.let { p -> p == null || p !in made } }.map { it.id }
        touched = outcome.touched?.let { if (it < 0) added.lastOrNull() else it }
        val boardChanged = change.before != change.after
        if (boardChanged) lastChange = change
        val pending = outcome.pending?.let { Pending(it.op, it.phrase, it.candidates, words, commands.size == 1, it.needsTime) }
        val next = when {
            !boardChanged && pending == null -> if (outcome.answer != null || outcome.view != null) Status.Said(outcome.answer, ++serial) else Status.Nothing(++serial)
            pending == null && outcome.changed.isEmpty() && outcome.answer == null && added.isNotEmpty() -> Status.Added(added, outcome.reminder, ++serial, change)
            else -> Status.Changed(added, outcome.changed, outcome.reminder, pending, ++serial, change, outcome.answer)
        }
        _status.value = next
        return next
    }

    /** "Sort by priority" is stored for whichever page is open. */
    private fun moveSort(b: TaskBoard): TaskBoard {
        val key = _view.value.key
        fun moved(m: Map<String, String>) = m[TaskEngine.CURRENT]?.let { m - TaskEngine.CURRENT + (key to it) } ?: m
        return b.copy(prefs = b.prefs.copy(sort = moved(b.prefs.sort), group = moved(b.prefs.group)))
    }

    /** The person picked which task a [Pending] change meant. */
    suspend fun choose(p: Pending, task: Task): Status = perform(listOf(Command.Edit(p.op, p.phrase, TaskMatch.Result.Match(task))), p.words, null)

    /** The words named no task and the person wants them as a new task after all. */
    suspend fun addAsNew(p: Pending): Status = add(p.words, plain = true, edits = false)

    suspend fun comment(taskId: Long, text: String, audioPath: String? = null, filePath: String? = null) {
        if (text.isBlank()) return
        val task = tasks.get(taskId) ?: return
        perform(listOf(Command.Edit(EditOp.Comment(text.trim(), audioPath, filePath), task.title, TaskMatch.Result.Match(task))), text, null)
    }

    /** Saves [t] (new or edited) and sets or removes its alarm. An all-day task's alert is at Settings > Tasks and reminders' time, whoever worked the reminder out. */
    suspend fun save(t: Task): Task {
        val (change, id) = change { board, now -> TaskEngine.save(board, t, now, allDay) }
        lastChange = change
        val real = if (id > 0) id else (change.after.tasks.map { it.id } - change.before.tasks.map { it.id }.toSet()).first()
        return change.after.task(real)!!.also { reminders.schedule(it, allDay) }
    }

    /** The all-day time was changed in Settings: every open all-day task with a reminder moves to it. */
    fun retimeAllDay() { scope.launch { tasks.open().filter { it.hasReminder && it.dueAt != null && !it.dueHasTime }.forEach { save(it); reminders.schedule(it, allDay) } } }   // own scope: leaving Settings must not stop it half way

    /** Checks a task off (or back on). A repeating task is not finished by checking it: it moves on to its next day, like the notification's Done. */
    suspend fun setDone(t: Task, done: Boolean): Change = change { board, now -> TaskEngine.setDone(board, t.id, done, now, allDay) to Unit }.first.also { lastChange = it }

    /** The "when" menu of a row: a new day, with the alarm following the way it does when the words ask. */
    suspend fun reschedule(t: Task, due: app.talkto.model.Due): Change =
        change { board, now -> TaskEngine.apply(board, listOf(Command.Edit(EditOp.Reschedule(due), t.title, TaskMatch.Result.Match(t))), now, allDay, null, null).board to Unit }.first.also { lastChange = it }

    suspend fun delete(id: Long): Change {
        val c = change { board, now -> TaskEngine.delete(board, id, now) to Unit }.first
        reminders.cancel(id)
        return c.also { lastChange = it }
    }

    suspend fun deleteComment(id: Long) { lastChange = change { board, _ -> board.copy(comments = board.comments.filter { it.id != id }) to Unit }.first }

    /** A drag on a project's page. */
    suspend fun move(id: Long, by: Int) { lastChange = change { board, _ -> TaskEngine.move(board, id, by) to Unit }.first }

    /** Takes back one action: what it made goes, what it changed or removed comes back as it was, alarms included. */
    suspend fun revert(c: Change) {
        lock.withLock {
            val now = board()
            val saved = tasks.commit(c.after, c.before)
            if (c.after.prefs != c.before.prefs) settings.taskPrefs = c.before.prefs
            reminders.sync(now, saved, allDay)
        }
        if (lastChange === c) lastChange = null
        clear()
    }

    /** Takes back a batch of new tasks (the review strip's Undo). */
    suspend fun undo(ids: List<Long>) { ids.forEach { delete(it) }; clear() }

    suspend fun undo(s: Status.Changed) = revert(s.change)

    fun clear() { _status.value = Status.Idle }
}
