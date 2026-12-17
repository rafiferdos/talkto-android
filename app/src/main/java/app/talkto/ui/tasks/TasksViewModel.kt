package app.talkto.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.talkto.data.TaskRepository
import app.talkto.model.LiveTranscript
import app.talkto.model.Task
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The Tasks page: the open and finished tasks, what the microphone and the typed field made, and every change to a task (always through [TaskCapture], so the alarm follows). */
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
    val status: StateFlow<TaskCapture.Status> = capture.status
    val voice: StateFlow<VoiceState> = controller.state
    val live: StateFlow<LiveTranscript> = controller.live
    val origin: StateFlow<Origin> = controller.originFlow
    val modelNote = controller.modelNote

    /** Begins a recording for this page (the caller has the microphone permission). */
    fun start() = controller.requestStart(origin = Origin.Tasks)
    fun stop() = controller.stop()

    fun addTyped(text: String) { if (text.isNotBlank()) viewModelScope.launch { capture.add(text.trim(), plain = true) } }
    fun save(t: Task, then: (Task) -> Unit = {}) { viewModelScope.launch { then(capture.save(t)) } }
    fun toggle(t: Task) = setDone(t, !t.done)
    /** Explicit, so a swipe that reports twice cannot finish and then unfinish a task. */
    fun setDone(t: Task, done: Boolean) { viewModelScope.launch { capture.setDone(t, done) } }
    fun delete(t: Task) { viewModelScope.launch { capture.delete(t.id) } }
    /** Brings back a task that was swiped away (it gets a new id; its alarm is set again). */
    fun restore(t: Task) { viewModelScope.launch { capture.save(t.copy(id = 0)) } }
    fun undo(ids: List<Long>) { viewModelScope.launch { capture.undo(ids) } }
    fun undo(s: TaskCapture.Status.Changed) { viewModelScope.launch { capture.undo(s) } }
    /** The person picked which task a spoken change meant. */
    fun choose(p: TaskCapture.Pending, t: Task) { viewModelScope.launch { capture.choose(p, t) } }
    /** A spoken change named no task: keep the words as a new task. */
    fun addAsNew(p: TaskCapture.Pending) { viewModelScope.launch { capture.addAsNew(p) } }
    fun dismissStatus() = capture.clear()

    /** True when alarms are on time (the exact-alarm permission); false when they may be a few minutes late. */
    val exactAlarms get() = reminders.exact
    var permissionExplained: Boolean
        get() = settings.reminderPermissionAsked
        set(v) { settings.reminderPermissionAsked = v }
}
