package app.talkto.ui.meeting

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.talkto.data.MeetingRepository
import app.talkto.meeting.MeetingController
import app.talkto.meeting.MeetingModels
import app.talkto.meeting.MeetingProcessor
import app.talkto.meeting.MeetingRecording
import app.talkto.meeting.MeetingWork
import app.talkto.model.Command
import app.talkto.model.FileStore
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.Repeats
import app.talkto.model.SummaryItem
import app.talkto.model.SummarySentence
import app.talkto.model.TaskDraft
import app.talkto.model.WhenParser
import app.talkto.speech.ModelStore
import app.talkto.tasks.TaskCapture
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject

/** The models a meeting needs that are not on the phone, and how far their download is (0..1, null when none runs). */
data class MeetingNeeds(val missing: List<MeetingModels.Wanted> = emptyList(), val progress: Float? = null, val error: String? = null)

internal fun needs(models: MeetingModels, downloads: ModelDownloads, language: () -> String) = combine(downloads.changes, downloads.progress, downloads.errors) { _, progress, errors ->
    val missing = models.wanted(language()).filter { !it.installed }
    val running = missing.filter { it.packId in progress }
    MeetingNeeds(missing, if (running.isEmpty()) null else running.sumOf { it.mb * progress.getValue(it.packId).coerceAtLeast(0f).toDouble() }.toFloat() / missing.sumOf { it.mb }, missing.firstNotNullOfOrNull { errors[it.packId] })
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MeetingsViewModel @Inject constructor(
    repo: MeetingRepository, val controller: MeetingController, private val work: MeetingWork, val settings: SettingsRepository, private val models: MeetingModels, private val downloads: ModelDownloads,
) : ViewModel() {
    val query = MutableStateFlow("")
    /** Null until the first read, so the page does not flash "no meetings". */
    val meetings: StateFlow<List<Meeting>?> = query.flatMapLatest { repo.observeList(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val now = work.now
    val waiting = work.waiting
    val recording: StateFlow<MeetingRecording> = controller.state
    val language = MutableStateFlow(settings.meetingLanguage)
    val needs: StateFlow<MeetingNeeds> = combine(needs(models, downloads) { settings.meetingLanguage }, language) { n, _ -> n.copy(missing = models.wanted().filter { !it.installed }) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MeetingNeeds())

    fun speak(l: String) { settings.meetingLanguage = l; language.value = l }
    fun download() = needs.value.missing.forEach { downloads.start(it.packId) }
    fun cancelDownload() = needs.value.missing.forEach { downloads.cancel(it.packId) }
    fun record() = controller.requestStart(MeetingController.Plan(language = settings.meetingLanguage))
}

/** One action to become a task, as the user leaves it in the review sheet. */
data class ActionDraft(val index: Int, val text: String, val whenSaid: String?, val dueAt: Long?, val dueHasTime: Boolean, val on: Boolean)

@HiltViewModel
class MeetingViewModel @Inject constructor(
    saved: SavedStateHandle, private val repo: MeetingRepository, val controller: MeetingController, private val work: MeetingWork, private val processor: MeetingProcessor,
    val models: MeetingModels, private val downloads: ModelDownloads, private val tasks: TaskCapture, private val settings: SettingsRepository, private val files: FileStore, private val store: ModelStore,
) : ViewModel() {
    val id: Long = saved.get<Long>("id") ?: 0
    val meeting: StateFlow<Meeting?> = repo.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** True once the meeting was read and is not there (deleted, or thrown away while recording). */
    val gone = MutableStateFlow(false)
    val now = work.now
    val waiting = work.waiting
    val needs: StateFlow<MeetingNeeds> = needs(models, downloads) { meeting.value?.language ?: settings.meetingLanguage }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MeetingNeeds())

    init { viewModelScope.launch { var seen = false; repo.observe(id).collect { if (it != null) seen = true; gone.value = it == null && (seen || repo.get(id) == null) } } }

    private fun go(work: suspend () -> Unit) { viewModelScope.launch { work() } }
    fun file(m: Meeting) = m.audioPath?.let { files.resolve(it) }
    fun runNow() = work.runNow(id)
    fun again(step: MeetingStep) = work.again(id, step)
    fun download() = needs.value.missing.forEach { downloads.start(it.packId) }
    private val typing = Mutex()
    /** Saved with every letter and in order, also when the page is left right after the last one. */
    private fun typed(save: suspend () -> Unit) = go { withContext(NonCancellable) { typing.withLock { save() } } }
    fun title(t: String) = typed { repo.setTitle(id, t) }
    fun notes(t: String) = typed { repo.setNotes(id, t) }
    fun rename(speaker: Int, name: String) = go { repo.rename(id, speaker, name) }
    fun merge(from: Int, into: Int) = go { repo.merge(id, from, into) }
    fun markLine(line: Long, kind: String?) = go { repo.setLineMark(line, kind) }
    fun lineSpeaker(line: Long, speaker: Int) = go { repo.setLineSpeaker(line, speaker) }
    fun lineText(line: Long, text: String, language: String?) = go { repo.setText(line, text, language) }
    fun mark(note: String?) = controller.mark(note)
    fun deleteMark(mark: Long) = go { repo.deleteMark(mark) }
    fun answerOffer(take: Boolean) = go { repo.answerOffer(id, take) }
    fun delete() = go { controller.delete(id) }

    private fun edit(change: (MeetingSummary) -> MeetingSummary) = go { meeting.value?.summary?.let { repo.editSummary(id, change(it)) } }
    /** Changes a statement, or removes it when [text] is blank. */
    fun editItem(index: Int, text: String, kind: LineKind) = edit { s -> s.copy(items = s.items.mapIndexedNotNull { i, it -> if (i != index) it else if (text.isBlank()) null else it.copy(text = text.trim(), kind = kind, maybe = it.maybe && kind == it.kind && text.trim() == it.text) }) }
    fun editSentence(index: Int, text: String) = edit { s -> s.copy(overview = s.overview.mapIndexedNotNull { i, it -> if (i != index) it else if (text.isBlank()) null else it.copy(text = text.trim()) }) }

    /** The actions that are not tasks yet; a day named in the meeting ("by Friday") counts from the day of the meeting. */
    fun drafts(m: Meeting): List<ActionDraft> = m.summary?.items.orEmpty().mapIndexedNotNull { i, a ->
        if (a.kind != LineKind.Action || a.taskId != null) return@mapIndexedNotNull null
        val due = a.whenSaid?.let { WhenParser.parse(it, Instant.ofEpochMilli(m.createdAt).atZone(ZoneId.systemDefault())) }
        ActionDraft(i, listOfNotNull(a.who, a.text).joinToString(": "), a.whenSaid, due?.at, due?.hasTime == true, !a.maybe)
    }

    /** Saves the ticked actions as tasks and remembers which became one. */
    fun addTasks(drafts: List<ActionDraft>, remind: Boolean) = go {
        val m = repo.get(id) ?: return@go; val s = m.summary ?: return@go
        val made = HashMap<Int, Long>()
        for (d in drafts.filter { it.on && it.text.isNotBlank() }) {
            val at = d.dueAt?.takeIf { remind }?.let { Repeats.alertAt(it, d.dueHasTime, ZoneId.systemDefault(), settings.allDayMinute) }?.takeIf { it > System.currentTimeMillis() }
            val r = tasks.run(Command.Add(TaskDraft(d.text.trim(), detail = m.title, dueAt = d.dueAt, dueHasTime = d.dueHasTime, remindAt = at)))
            (r as? TaskCapture.Status.Added)?.ids?.firstOrNull()?.let { made[d.index] = it }
        }
        repo.editSummary(id, s.copy(items = s.items.mapIndexed { i, it -> made[i]?.let { t -> it.copy(taskId = t) } ?: it }), byUser = false)
        added.value = made.size
    }
    /** How many tasks the last review made, for a message. */
    val added = MutableStateFlow<Int?>(null)

    // ---- Ask this meeting

    data class Answer(val question: String, val sentences: List<SummarySentence>? = null, val error: Boolean = false)
    val answers = MutableStateFlow<List<Answer>>(emptyList())
    private var asking: Job? = null
    val canAsk get() = models.quick() != null
    fun ask(question: String) {
        val q = question.trim(); if (q.isEmpty() || asking?.isActive == true) return
        answers.value += Answer(q)
        asking = viewModelScope.launch {
            val a = try { Answer(q, work.alone { processor.answer(repo.get(id)!!, q) }) } catch (e: CancellationException) { throw e } catch (e: Exception) { Answer(q, error = true) }
            answers.value = answers.value.dropLast(1) + a
        }
    }
    override fun onCleared() { if (answers.value.isNotEmpty()) work.freeSoon() }
}
