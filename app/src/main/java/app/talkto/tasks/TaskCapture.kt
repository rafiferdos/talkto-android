package app.talkto.tasks

import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.model.Repeats
import app.talkto.model.Task
import app.talkto.model.TaskExtraction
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
 * A recording that finishes while the page is closed is still turned into tasks.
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
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status
    private var serial = 0L
    private var lastDictation = 0L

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

    /** Reads [text] and saves what it says to do. [plain] skips the model (a typed line: no need to wait for one). */
    suspend fun add(text: String, plain: Boolean, source: Long? = null): Status {
        _status.value = Status.Finding
        val now = ZonedDateTime.now()
        val drafts = runCatching { (if (plain) TaskExtraction.extract(text, now, null) else extractor.extract(text, now)).tasks }.getOrDefault(emptyList())
        val saved = drafts.map { save(it.toTask(source)) }
        val next = if (saved.isEmpty()) Status.Nothing(++serial) else Status.Added(saved.map { it.id }, saved.any { it.remindAt != null }, ++serial)
        _status.value = next
        return next
    }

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

    fun clear() { _status.value = Status.Idle }
}
