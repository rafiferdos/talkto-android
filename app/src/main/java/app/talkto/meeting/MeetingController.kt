package app.talkto.meeting

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.talkto.data.MeetingRepository
import app.talkto.model.FileStore
import app.talkto.model.Meeting
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.speech.DemoSource
import app.talkto.speech.DiskRecorder
import app.talkto.speech.MicDevices
import app.talkto.speech.MicSource
import app.talkto.speech.PcmSource
import app.talkto.speech.SpeechEngine
import app.talkto.speech.WavDisk
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** True while the notetaker has the microphone: dictation, the keyboard and the tile then say so instead of starting. */
object MeetingMic { @Volatile var busy = false; internal set }

sealed interface MeetingRecording {
    data object Idle : MeetingRecording
    /** [silenced]: Android gives talkto silence, because the call app has the microphone to itself. */
    data class On(val id: Long, val seconds: Int, val paused: Boolean = false, val silenced: Boolean = false, val app: String? = null, val origin: String = "room") : MeetingRecording
}

/** What went wrong or was worth saying, once. */
enum class MeetingNotice { Microphone, TooShort, Full, Limit, Dictating }

/** Records a meeting to disk. Lives beside [VoiceController], which only dictates: hours of sound, no live words, and the reading starts after the end. */
@Singleton
class MeetingController @Inject constructor(
    @ApplicationContext private val context: Context, private val repo: MeetingRepository, private val files: FileStore, private val engine: SpeechEngine,
    private val settings: SettingsRepository, private val voice: Lazy<VoiceController>, private val work: Lazy<MeetingWork>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<MeetingRecording>(MeetingRecording.Idle)
    val state: StateFlow<MeetingRecording> = _state
    val notice = MutableStateFlow<MeetingNotice?>(null)
    /** The meeting that just ended, for a screen or the orb to offer opening it. */
    val ended = MutableStateFlow<Long?>(null)
    @Volatile private var level = 0f
    /** Read while drawing, never as state. */
    val micLevel: () -> Float = { level }
    private var recorder: DiskRecorder? = null
    private var ticker: Job? = null
    /** A recording that is just starting must not look like one that was cut off. */
    private val door = Mutex()
    /** Tests and the emulator have no microphone worth recording. */
    internal var sourceFactory: () -> PcmSource = { if (engine.isDemo("")) DemoSource() else MicSource(MicDevices.find(context, settings.micDeviceId), settings.micBoost) }

    /** What the next recording is about; read by [begin]. */
    data class Plan(val origin: String = "room", val app: String? = null, val title: String = "", val language: String)
    @Volatile private var plan: Plan? = null

    /** Called while a window of talkto is visible, so the microphone service may start. False when dictation is using the microphone. */
    fun requestStart(p: Plan): Boolean {
        if (_state.value is MeetingRecording.On) return true
        val v = voice.get().state.value
        if (v is VoiceState.Recording || v is VoiceState.Transcribing || app.talkto.speech.Microphone.busy) { notice.value = MeetingNotice.Dictating; return false }
        plan = p; MeetingMic.busy = true
        return try { ContextCompat.startForegroundService(context, Intent(context, MeetingService::class.java).setAction(MeetingService.ACTION_RECORD)); true }
        catch (e: Exception) { failed(); false }
    }

    internal fun failed() { MeetingMic.busy = false; plan = null; notice.value = MeetingNotice.Microphone; _state.value = MeetingRecording.Idle }

    /** Called by the service once it is in the foreground. */
    internal suspend fun begin(): Boolean {
        val p = plan ?: return false
        plan = null; MeetingMic.busy = true; ended.value = null
        val uid = UUID.randomUUID().toString()
        val path = "meetings/$uid.wav"
        val now = System.currentTimeMillis()
        val r = DiskRecorder(files.file(path), sourceFactory()) { level = it }
        val id = door.withLock {
            val id = repo.create(Meeting(uid = uid, title = p.title, createdAt = now, origin = p.origin, app = p.app, language = p.language, audioPath = path))
            try { r.start() } catch (e: Exception) { repo.delete(id); failed(); return false }
            recorder = r
            _state.value = MeetingRecording.On(id, 0, app = p.app, origin = p.origin)
            id
        }
        scope.launch { work.get().pauseForRecording() }   // the heavy models leave the memory; the recording does not wait for that
        ticker = scope.launch {
            var quiet = 0
            while (true) {
                delay(250)
                r.ended?.let { e -> notice.value = if (e == DiskRecorder.Ended.Full) MeetingNotice.Full else MeetingNotice.Limit; stop(); return@launch }
                quiet = if (r.silenced) quiet + 1 else 0
                _state.value = MeetingRecording.On(id, (r.ms / 1000).toInt(), r.paused, quiet >= 8, p.app, p.origin)   // two seconds: a call app may take it for a moment
            }
        }
        return true
    }

    fun togglePause() { recorder?.let { it.paused = !it.paused; level = 0f; (_state.value as? MeetingRecording.On)?.let { s -> _state.value = s.copy(paused = recorder?.paused == true) } } }

    /** Remembers this moment, with a typed note when there is one. */
    fun mark(note: String? = null) { val s = _state.value as? MeetingRecording.On ?: return; val at = recorder?.ms ?: return; scope.launch { repo.addMark(s.id, at, note) } }

    /** Ends the recording and hands it to the queue. */
    fun stop() { scope.launch { end(keep = true) } }
    /** Throws the recording away. */
    fun discard() { scope.launch { end(keep = false) } }

    private suspend fun end(keep: Boolean) {
        val r = synchronized(this) { recorder.also { recorder = null } } ?: return
        val s = _state.value as? MeetingRecording.On ?: return
        val me = ticker; ticker = null
        val ms = r.stop(); level = 0f
        if (keep && ms >= MIN_MS) {
            repo.setAudio(s.id, repo.get(s.id)?.audioPath, ms)
            repo.setProgress(s.id, MeetingStatus.Waiting, MeetingStep.Speakers)
            ended.value = s.id
        } else { delete(s.id); if (keep) notice.value = MeetingNotice.TooShort }
        MeetingMic.busy = false
        _state.value = MeetingRecording.Idle
        work.get().recordingOver(s.id.takeIf { keep && ms >= MIN_MS })
        me?.cancel()
    }

    /** Deletes a meeting with its recording. */
    suspend fun delete(id: Long) {
        val m = repo.get(id) ?: return
        repo.delete(id)
        wipe(m)
    }

    /** Removes every form of [m]'s recording: as recorded, made smaller, unpacked for work, and half-written ones. The queue calls it again for a meeting that was deleted while it was read. */
    internal fun wipe(m: Meeting) { val own = stems(m); recordings().filter { f -> own.any { f.name.startsWith("$it.") } }.forEach { it.delete() } }
    private fun stems(m: Meeting) = listOfNotNull(m.uid, m.audioPath?.substringAfterLast('/')?.substringBefore('.')).filter { it.isNotEmpty() }
    private fun recordings() = files.resolve("meetings").listFiles().orEmpty()

    /** At the start of the app: recordings that never got their end are repaired and read like any other. */
    suspend fun recover() = door.withLock {
        val now = (_state.value as? MeetingRecording.On)?.id
        for (m in repo.cutOff()) {
            if (m.id == now) continue
            val f = m.audioPath?.let { files.resolve(it) }
            val ms = if (f?.isFile == true) runCatching { WavDisk.repair(f) }.getOrDefault(0) else 0
            if (ms < MIN_MS) delete(m.id) else { repo.setAudio(m.id, m.audioPath, ms); repo.setProgress(m.id, MeetingStatus.Waiting, MeetingStep.Speakers) }
        }
        // sound that belongs to no meeting any more: talkto was stopped between deleting a meeting and its last file
        val known = repo.list().flatMap(::stems)
        recordings().filter { f -> known.none { f.name.startsWith("$it.") } }.forEach { it.delete() }
    }

    companion object { const val MIN_MS = 3_000L }
}
