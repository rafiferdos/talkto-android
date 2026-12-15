package app.talkto.voice

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.talkto.data.DictationRepository
import app.talkto.data.NoteRepository
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.AudioLevel
import app.talkto.model.DictationRecord
import app.talkto.model.EngineException
import app.talkto.model.FileStore
import app.talkto.model.Note
import app.talkto.model.Wav
import app.talkto.model.WordList
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.speech.Recorder
import app.talkto.speech.SpeechEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

sealed interface VoiceState {
    data object Idle : VoiceState
    data class Recording(val seconds: Int, val level: Float) : VoiceState
    data object Transcribing : VoiceState
    data class Done(val noteId: Long, val tone: String?) : VoiceState
    data class Failed(val kind: Failure) : VoiceState
    data object NoModel : VoiceState
}

enum class Failure { TooShort, Silent, Empty, Microphone, Engine }

/**
 * Records a voice note and turns it into a note: record (foreground service keeps it alive with the screen off), stop, transcribe,
 * apply the word list, save the history row and audio, create the note. Pipeline rules from the desktop: under 300 ms is ignored,
 * silence is reported, and once the engine returned text it is saved even if a later step fails.
 */
@Singleton
class VoiceController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notes: NoteRepository,
    private val dictations: DictationRepository,
    private val files: FileStore,
    private val engine: SpeechEngine,
    private val store: ModelStore,
    private val settings: app.talkto.ui.settings.SettingsRepository? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state
    @Volatile private var recorder: Recorder? = null
    @Volatile private var level = 0f
    private var ticker: Job? = null
    /** The demo engine needs no model; the real one needs the selected pack. */
    private val needsModel get() = engine !is FakeSpeechEngine

    /** Called from the UI (the activity is visible, so the service may start). False if it cannot, with the reason in [state]. */
    fun requestStart(): Boolean {
        if (_state.value is VoiceState.Recording || _state.value is VoiceState.Transcribing) return false
        if (needsModel && !store.isInstalled(store.selected)) { _state.value = VoiceState.NoModel; return false }
        ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
        return true
    }

    /** Called by the service once it is in the foreground. */
    internal fun beginRecording() {
        val r = Recorder { level = it }
        try { r.start() } catch (e: Exception) { _state.value = VoiceState.Failed(Failure.Microphone); return }
        recorder = r
        ticker = scope.launch {
            while (true) {
                _state.value = VoiceState.Recording(r.seconds.toInt(), level)
                if (r.limitReached) { stop(); break }
                delay(50)
            }
        }
    }

    fun stop() {
        val r = recorder ?: return
        recorder = null; ticker?.cancel()
        scope.launch {
            val pcm = r.stop()
            _state.value = VoiceState.Transcribing
            _state.value = try { process(pcm) } catch (e: EngineException) { VoiceState.Failed(Failure.Engine) } catch (e: Exception) { VoiceState.Failed(Failure.Engine) }
        }
    }

    fun acknowledge() { if (_state.value !is VoiceState.Recording && _state.value !is VoiceState.Transcribing) _state.value = VoiceState.Idle }

    internal suspend fun process(pcm: ByteArray): VoiceState {
        val ms = Wav.durationMs(pcm.size)
        if (ms < 300) return VoiceState.Failed(Failure.TooShort)
        if (AudioLevel.peak(pcm) < 0.01f) return VoiceState.Failed(Failure.Silent)
        val floats = FloatArray(pcm.size / 2).also { f -> val b = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN); for (i in f.indices) f[i] = b.getShort(i * 2) / 32768f }
        val started = System.currentTimeMillis()
        val result = engine.transcribe(floats, store.selected, settings?.language ?: "en")
        val words = dictations.words()
        val text = WordList.apply(result.text, words).trim()
        if (text.isEmpty()) return VoiceState.Failed(Failure.Empty)
        val enrich = WordList.apply(result.enrichText, words)
        val audio = files.dictationAudioPath().also { files.file(it).writeBytes(Wav.toWavBytes(pcm)) }
        val tone = AnnotatedTranscript.parse(enrich).dominantTone
        val dictId = dictations.insert(
            DictationRecord(0, Instant.now(), ms.toLong(), result.text, text, result.tags, store.selected, audio, System.currentTimeMillis() - started, "ok", null),
        )
        val noteAudio = files.voiceNoteAudioPath(text.take(30)).also { files.file(it).writeBytes(files.resolve(audio).readBytes()) }
        val note = notes.upsert(Note.blank().copy(body = text, enrichText = enrich, tone = tone, audioPath = noteAudio, sourceDictationId = dictId))
        return VoiceState.Done(note.id, tone)
    }
}
