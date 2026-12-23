package app.talkto.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.talkto.data.TaskRepository
import app.talkto.model.Command
import app.talkto.model.KarmaSettings
import app.talkto.model.LiveTranscript
import app.talkto.model.Org
import app.talkto.model.Task
import app.talkto.model.TaskBoard
import app.talkto.model.TaskView
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The Tasks area: the board, the page that is open, what the microphone and the typed field made, and every change (always through [TaskCapture], so the alarm follows). */
@HiltViewModel
class TasksViewModel @Inject constructor(
    private val capture: TaskCapture,
    repo: TaskRepository,
    private val reminders: ReminderScheduler,
    private val controller: VoiceController,
    private val settings: SettingsRepository,
) : ViewModel() {
    /** Null until the first read, so the page does not flash "no tasks". */
    val open: StateFlow<List<Task>?> = repo.observeOpen().map<List<Task>, List<Task>?> { it }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val done: StateFlow<List<Task>> = repo.observeDone().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val board: StateFlow<TaskBoard> = repo.observeBoard().combine(settings.taskPrefsFlow) { b, p -> b.copy(prefs = p) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskBoard())
    val view: StateFlow<TaskView> = capture.view
    val status: StateFlow<TaskCapture.Status> = capture.status
    val voice: StateFlow<VoiceState> = controller.state
    val live: StateFlow<LiveTranscript> = controller.live
    val origin: StateFlow<Origin> = controller.originFlow
    val modelNote = controller.modelNote
    val ink = controller.ink
    val micLevel = controller.micLevel

    fun go(view: TaskView) = capture.go(view)

    /** Begins a recording for this page (the caller has the microphone permission). */
    fun start() = controller.requestStart(origin = Origin.Tasks)
    fun stop() = controller.stop()
    /** The next recording becomes a comment on [taskId]. */
    fun commentNextRecording(taskId: Long) { capture.commentFor = taskId }
    fun forgetComment() { capture.commentFor = null }

    fun addTyped(text: String) { if (text.isNotBlank()) viewModelScope.launch { capture.add(text.trim(), plain = true) } }
    fun save(t: Task, then: (Task) -> Unit = {}) { viewModelScope.launch { then(capture.save(t)) } }

    /** The detail sheet's Save: the task, its sub-tasks as edited, and the ones taken away. */
    fun saveWithSubtasks(t: Task, subtasks: List<Task>, then: (Task) -> Unit = {}) {
        viewModelScope.launch {
            val saved = capture.save(t)
            val kept = subtasks.map { it.id }.toSet()
            board.value.subtasks(saved.id).filter { it.id !in kept }.forEach { capture.delete(it.id) }
            subtasks.filter { it.title.isNotBlank() }.forEach { s -> capture.save(s.copy(title = s.title.trim(), parentId = saved.id, projectId = saved.projectId, sectionId = saved.sectionId)) }
            then(saved)
        }
    }

    fun toggle(t: Task) = setDone(t, !t.done)
    /** Explicit, so a swipe that reports twice cannot finish and then unfinish a task. */
    fun setDone(t: Task, done: Boolean, then: (TaskCapture.Change) -> Unit = {}) { viewModelScope.launch { then(capture.setDone(t, done)) } }
    /** [then] gets what was removed, so Undo can bring it all back (sub-tasks, comments, alarms). */
    fun delete(t: Task, then: (TaskCapture.Change) -> Unit = {}) { viewModelScope.launch { then(capture.delete(t.id)) } }
    fun revert(change: TaskCapture.Change) { viewModelScope.launch { capture.revert(change) } }
    fun duplicate(t: Task) = run(Command.Edit(app.talkto.model.EditOp.Duplicate, t.title, app.talkto.model.TaskMatch.Result.Match(t)))
    fun deleteComment(id: Long) { viewModelScope.launch { capture.deleteComment(id) } }
    fun undo(ids: List<Long>) { viewModelScope.launch { capture.undo(ids) } }
    fun undo(s: TaskCapture.Status.Changed) { viewModelScope.launch { capture.undo(s) } }
    /** The person picked which task a spoken change meant. */
    fun choose(p: TaskCapture.Pending, t: Task) { viewModelScope.launch { capture.choose(p, t) } }
    /** A spoken change named no task: keep the words as a new task. */
    fun addAsNew(p: TaskCapture.Pending) { viewModelScope.launch { capture.addAsNew(p) } }
    fun dismissStatus() = capture.clear()

    /** A button that does what a sentence would. */
    fun run(org: Org) { viewModelScope.launch { capture.run(org) } }
    fun run(command: Command) { viewModelScope.launch { capture.run(command) } }
    fun comment(taskId: Long, text: String) { viewModelScope.launch { capture.comment(taskId, text) } }
    fun attach(taskId: Long, text: String, filePath: String) { viewModelScope.launch { capture.comment(taskId, text, filePath = filePath) } }
    fun move(taskId: Long, by: Int) { viewModelScope.launch { capture.move(taskId, by) } }
    fun sort(key: String) = prefs { it.copy(sort = it.sort + (view.value.key to key)) }
    fun group(key: String) = prefs { it.copy(group = it.group + (view.value.key to key)) }
    fun karma(change: (KarmaSettings) -> KarmaSettings) = prefs { it.copy(karma = change(it.karma)) }
    private fun prefs(change: (app.talkto.model.TaskPrefs) -> app.talkto.model.TaskPrefs) { settings.taskPrefs = change(settings.taskPrefs) }

    var calendar: Boolean
        get() = settings.taskCalendar
        set(v) { settings.taskCalendar = v }

    /** True when alarms are on time (the exact-alarm permission); false when they may be a few minutes late. */
    val exactAlarms get() = reminders.exact
    var permissionExplained: Boolean
        get() = settings.reminderPermissionAsked
        set(v) { settings.reminderPermissionAsked = v }
}
