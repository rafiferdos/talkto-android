package app.talkto.voice

import app.talkto.model.FinalPass
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.talkto.data.DictationRepository
import app.talkto.data.NoteRepository
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.AudioLevel
import app.talkto.model.DictationRecord
import app.talkto.model.EditedHead
import app.talkto.model.EngineException
import app.talkto.model.Gain
import app.talkto.model.FileStore
import app.talkto.model.LiveSegment
import app.talkto.model.LiveTranscript
import app.talkto.model.Segmenter
import app.talkto.model.ToneAnchor
import app.talkto.model.TranscriptionResult
import app.talkto.model.Span
import app.talkto.model.Titles
import app.talkto.model.Note
import app.talkto.model.ModelCatalog
import app.talkto.model.RichHtml
import app.talkto.model.UnsupportedLanguageException
import app.talkto.model.VoiceGate
import app.talkto.model.hear
import app.talkto.model.Wav
import app.talkto.model.WordList
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.MicSource
import app.talkto.speech.PcmSource
import app.talkto.speech.ModelStore
import app.talkto.speech.Recorder
import app.talkto.speech.SpeechEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

sealed interface VoiceState {
    data object Idle : VoiceState
    /** No microphone level in here: it changes 20 times a second and is read by the animations alone ([VoiceController.micLevel]). */
    data class Recording(val seconds: Int, val paused: Boolean = false) : VoiceState
    data object Transcribing : VoiceState
    /**
     * [cleanupNote] is set when AI cleanup was on but did not apply: the note then holds the raw words.
     * A dictation made outside the app is kept only in the history: [noteId] is 0 and [dictationId] says which one.
     */
    data class Done(val noteId: Long, val tone: String?, val appended: Boolean = false, val cleanupNote: String? = null, val dictationId: Long = 0, val origin: Origin = Origin.App) : VoiceState
    /** [audioPath] is the recording when it was saved before the engine failed (so another model can hear it); [noteId] the note it was meant for. */
    data class Failed(val kind: Failure, val audioPath: String? = null, val noteId: Long? = null, val dictationId: Long = 0) : VoiceState
    data object NoModel : VoiceState
}

enum class Failure { Meeting, Busy, TooShort, Silent, Empty, Microphone, Engine, Language }

/** Where a dictation was started. Inside the app it makes a note; from the bubble, the keyboard or the tile it goes to the history only. */
enum class Origin(val key: String) { App("app"), Bubble("bubble"), Keyboard("keyboard"), Tile("tile"), BubbleNote("app"), Tasks("tasks"), LiveType("livetype") }   // BubbleNote: recorded in the bubble but kept as a note, so its history row is a plain app dictation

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
    private val cleanup: app.talkto.cleanup.CleanupService? = null,
    private val sounds: app.talkto.speech.SoundTagger? = null,
) {
    /** The words of the last saved note as they were stored (after the word list and AI cleanup): what the overlay copies. */
    @Volatile var lastText: String = ""
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state
    private val _live = MutableStateFlow(LiveTranscript())
    /** The sentences heard so far in the current recording, with the words of the one being spoken. */
    val live: StateFlow<LiveTranscript> = _live
    /** [strokes] stand for what was said and is not read yet ([VoiceInk]); [version] tells two moments with the same strokes apart. */
    data class Ink(val strokes: List<app.talkto.model.InkStroke> = emptyList(), val version: Int = 0)
    private val _ink = MutableStateFlow(Ink())
    /** Your voice as pen strokes, on screen from the first sound until the words for it come. */
    val ink: StateFlow<Ink> = _ink
    @Volatile private var pen = app.talkto.model.VoiceInk()
    private fun showInk() = _ink.update { Ink(pen.list(), it.version + 1) }
    private fun inkHeard(byte: Int) { if (pen.heard(Wav.durationMs(byte).toLong())) showInk() }
    @Volatile private var recorder: Recorder? = null
    @Volatile private var level = 0f
    /** The microphone level right now, 0..1 (0 when not recording or paused). Read it while drawing, never as state. */
    val micLevel: () -> Float = { if ((_state.value as? VoiceState.Recording)?.paused == false) level else 0f }
    private var ticker: Job? = null
    private var worker: Job? = null
    private var events = Channel<Event>(Channel.UNLIMITED)
    private var segmenter = Segmenter()
    private val lock = Any()
    @Volatile private var liveFailed = false
    /** Keeps laughs, coughs and other noise of the current recording from the speech model. None for the demo voice (and in tests that bring none). */
    @Volatile private var gate: VoiceGate? = null
    private fun newGate() = sounds?.takeUnless { engine.isDemo(modelNow()) }?.gate()
    /** How much speech this phone has heard in this recording and how long it took: says whether hearing it all again is quick. */
    @Volatile private var heardMs = 0L
    @Volatile private var spentMs = 0L
    private val _appendTo = MutableStateFlow<Long?>(null)
    /** The note this recording adds to, from the start until its words are saved: the editor of that note is read-only meanwhile. */
    val appendingTo: StateFlow<Long?> = _appendTo
    /** Set when the recording continues an existing note: the words are added to it instead of making a new note. */
    internal var appendTo: Long?
        get() = _appendTo.value
        set(v) { _appendTo.value = v }
    /** Who asked for the next (or current) recording; read when it is saved. */
    private val _origin = MutableStateFlow(Origin.App)
    /** Who started the current (or last) recording: the Tasks page owns its recordings, so the live page, the recording card and the saved message stay out of it. */
    val originFlow: StateFlow<Origin> = _origin
    internal var origin: Origin
        get() = _origin.value
        set(v) { _origin.value = v }
    private val partialQueued = AtomicBoolean(false)
    /** Sentences closed but not yet transcribed: while any wait, the live preview is skipped so the final text is never delayed by it. */
    private val finalsPending = MutableStateFlow(0)
    @Volatile private var generation = 0
    /** Sentences closed or being repaired and not yet heard: the live page keeps its edit pencil disabled until this is 0. */
    val pendingCount: StateFlow<Int> = finalsPending
    /** The microphone; with the demo engine (no speech model, no microphone to rely on) a pretend voice, so the live page can be seen. Tests replace it. */
    internal var sourceFactory: () -> PcmSource = { if (engine.isDemo(store.active(settings?.language ?: "en"))) DemoSource() else MicSource(settings?.let { app.talkto.speech.MicDevices.find(context, it.micDeviceId) }, settings?.micBoost ?: true) }

    /** The speech model this recording uses, fixed when it starts so the live previews and the final text come from one model (Auto may change its mind between recordings). */
    @Volatile private var model = ""
    /** The language, fixed with the model: changing it in Settings mid-recording must not change how the rest is heard. */
    @Volatile private var language = ""
    private fun langSetting() = settings?.language ?: "en"
    /** The speech model of the recording in progress (or the one the next would use). */
    fun activeModel() = modelNow()
    private fun modelNow() = model.ifBlank { store.active(langSetting()) }
    private fun langNow() = language.ifBlank { langSetting() }
    /** The model the next recording would use, or the reason it cannot start (null when it can). */
    private fun cannotStart(): VoiceState? = whyNot(store.resolve(langSetting()), engine, store)

    /** Which model is listening, shown as a chip on every recording surface: [wanted] is set when it stands in for the user's pick, [demo] when nothing real is listening. */
    data class ModelNote(val used: String, val wanted: String? = null, val language: String = "en", val demo: Boolean = false, /** "English only", when the language setting is Auto-detect and the model knows just one. */ val only: String? = null, /** The model could not hear the last piece; the recording goes on and is kept. */ val failing: Boolean = false)
    private val _modelNote = MutableStateFlow<ModelNote?>(null)
    val modelNote: StateFlow<ModelNote?> = _modelNote
    private fun noteFor(pick: ModelStore.Pick, lang: String): ModelNote = when {
        engine.isDemo(pick.id) -> ModelNote("Demo", demo = true, language = lang)
        pick is ModelStore.Pick.Fallback -> ModelNote(ModelCatalog.find(pick.id)?.name ?: pick.id, ModelCatalog.find(pick.wanted)?.name ?: pick.wanted, lang)
        else -> ModelCatalog.find(pick.id).let { m -> ModelNote(m?.name ?: pick.id, language = lang, only = m?.takeIf { lang == "auto" && it.languageCount == 1 }?.languages?.trimEnd('.')) }
    }
    /** The recording is over (saved, failed or thrown away): the next one picks its model again. */
    private fun forgetModel() { model = ""; language = ""; _modelNote.value = null }

    /** A model that fails says so while you speak, not only after Stop. */
    private fun heard(ok: Boolean) = _modelNote.update { it?.copy(failing = !ok) }

    private sealed interface Event {
        data class Final(val span: Span) : Event
        data object Partial : Event
        data class Finish(val done: CompletableDeferred<Unit>) : Event
    }

    /** Called from the UI (the activity is visible, so the service may start). False if it cannot, with the reason in [state]. */
    fun requestStart(appendTo: Long? = null, origin: Origin = Origin.App): Boolean {
        if (_state.value is VoiceState.Recording || _state.value is VoiceState.Transcribing) return false
        cannotStart()?.let { _state.value = it; return false }
        this.appendTo = appendTo; this.origin = origin; startedHere = false
        ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
        return true
    }

    /** True while the last recording is the bubble's own ([startHere]): it then shows the recording notification itself. */
    var startedHere = false
        private set

    /**
     * For the bubble service, which holds its own microphone foreground service (promoted while talkto was on screen): records in this
     * process without starting [RecordingService]. False if it cannot, with the reason in [state].
     */
    fun startHere(appendTo: Long? = null, origin: Origin = Origin.Bubble): Boolean {
        if (_state.value is VoiceState.Recording || _state.value is VoiceState.Transcribing) return false
        cannotStart()?.let { _state.value = it; return false }
        this.appendTo = appendTo; this.origin = origin; startedHere = true
        beginRecording()
        return _state.value is VoiceState.Recording
    }

    /** The system refused the microphone service: report it instead of crashing. */
    /** For the window's tests: a result the demo voice cannot produce by itself. */
    internal fun show(s: VoiceState, pending: Int = 0) { finalsPending.value = pending; _state.value = s }

    internal fun failMicrophone() { appendTo = null; forgetModel(); _state.value = VoiceState.Failed(Failure.Microphone) }

    /** Takes back what a recording just made (the overlay's Undo): a note goes to the trash, a history-only dictation is deleted with its audio. */
    suspend fun undo(done: VoiceState.Done) {
        if (done.noteId != 0L) notes.trash(done.noteId)
        else if (done.dictationId != 0L) deleteDictation(done.dictationId)
        acknowledge()
    }

    /** Deletes a history dictation and its recording, unless a note still uses that file. */
    suspend fun deleteDictation(id: Long) {
        val d = dictations.get(id) ?: return
        dictations.delete(id)
        d.audioPath?.let { dropAudioIfUnused(it) }
    }

    private suspend fun dropAudioIfUnused(path: String) { if (notes.unreferenced(listOf(path)).isNotEmpty()) runCatching { files.file(path).delete() } }

    /** "Save as note": a note from a history dictation, with its tone marks and a copy of its recording. Returns the note's id. */
    suspend fun saveAsNote(dictationId: Long): Long? {
        val d = dictations.get(dictationId) ?: return null
        val enrich = d.enrichText ?: d.rawText
        // a dictation from a backup has words and no sound: the note is made without it
        val noteAudio = d.audioPath?.let { src -> files.resolve(src).takeIf { it.isFile } }?.let { src -> files.voiceNoteAudioPath(d.text.take(30)).also { src.copyTo(files.file(it), overwrite = true) } }
        return notes.upsert(Note.blank().copy(body = d.text, enrichText = d.enrichText, tone = AnnotatedTranscript.parse(enrich).dominantTone, audioPath = noteAudio, sourceDictationId = d.id)).id
    }

    /**
     * Gets the model into memory before the first word: a finger is on the orb, the voice keyboard opened, or the recording just began. Only while there is
     * room beside whatever is loaded (a meeting's summary model); without room the first look at the words loads it, as soon as that one has gone.
     */
    fun warm() { scope.launch { val lang = langSetting(); warm(store.resolve(lang).id, lang) } }
    private suspend fun warm(id: String, lang: String) {
        val m = ModelCatalog.find(id) ?: return
        if (!engine.isDemo(id) && store.isInstalled(id) && app.talkto.model.AutoProfiles.memoryMb(m, store.measures()) <= store.hardware().availMb) engine.prepare(id, lang)
    }

    /** Called by the service once it is in the foreground. */
    internal fun beginRecording() {
        if (recorder != null) return   // two quick starts (the tile and the orb, a double tap) are one recording
        events = Channel(Channel.UNLIMITED); segmenter = if (origin == Origin.LiveType) Segmenter.fast() else Segmenter(); liveFailed = false; heardMs = 0; spentMs = 0; partialQueued.set(false); generation++; finalsPending.value = 0; language = langSetting(); val pick = store.resolve(language); model = pick.id; _modelNote.value = noteFor(pick, language)
        _live.value = LiveTranscript(); pen = app.talkto.model.VoiceInk(); showInk()
        val r = Recorder({ level = it }, ::onChunk, sourceFactory())
        try { r.start() } catch (e: Exception) { failMicrophone(); return }
        recorder = r
        val g = newGate(); gate = g
        _state.value = VoiceState.Recording(0)
        val id = model; val lang = language
        scope.launch { warm(id, lang) }
        worker = scope.launch { for (e in events) handle(r, g, e) }
        ticker = scope.launch {
            var n = 0
            while (true) {
                _state.value = VoiceState.Recording(r.seconds.toInt(), r.paused)
                if (r.limitReached) { stop(); break }
                if (++n % (if (_live.value.isEmpty && _live.value.partial.isEmpty()) FIRST_EVERY else PARTIAL_EVERY) == 0 && !r.paused && finalsPending.value == 0 && partialQueued.compareAndSet(false, true)) events.trySend(Event.Partial)
                delay(50)
            }
        }
    }

    /** Recorder thread: cut the running audio into sentences and queue each finished one for its final transcription. */
    private fun onChunk(chunk: ByteArray) {
        if (pen.feed(level)) showInk()
        val spans = synchronized(lock) { segmenter.feed(chunk) }
        for (sp in spans) { finalsPending.update { it + 1 }; events.trySend(Event.Final(sp)) }
    }

    private suspend fun handle(r: Recorder, gate: VoiceGate?, e: Event) {
        when (e) {
            is Event.Final -> { val g = generation; try { commit(r, gate, e.span) } finally { if (g == generation) finalsPending.update { it - 1 } } }   // a discarded recording's late sentence must not count against the next one
            Event.Partial -> {
                partialQueued.set(false)
                val open = synchronized(lock) { segmenter.openSpan() } ?: return
                if (open.end - open.start < MIN_PARTIAL_BYTES) return
                val text = runCatching { gate.hear(open.start, open.end, r.size, r::slice, look = true) { engine.transcribe(it, modelNow(), langNow(), partial = true) } }.onSuccess { heard(true) }.onFailure { if (it !is kotlinx.coroutines.CancellationException) heard(false) }.getOrElse { return }?.text?.trim()
                if (text == null) { inkHeard(open.end - UNSURE_BYTES); return }   // a laugh or a cough so far: its ink goes while you still make it
                // Only show it if that sentence is still the one being spoken.
                if (!text.isNullOrEmpty() && synchronized(lock) { segmenter.openSpan()?.start } == open.start) { _live.update { it.copy(partial = text) }; inkHeard(open.end) }
            }
            is Event.Finish -> e.done.complete(Unit)
        }
    }

    private suspend fun commit(r: Recorder, gate: VoiceGate?, span: Span) {
        val pcm = r.slice(span.start, span.end)
        if (Wav.durationMs(pcm.size) < MIN_SENTENCE_MS || AudioLevel.peak(pcm) < Gain.NOISE_PEAK) { _live.update { it.copy(partial = "") }; inkHeard(span.end); return }
        try {
            val started = android.os.SystemClock.elapsedRealtime()
            val res = gate.hear(span.start, span.end, r.size, r::slice) { engine.transcribe(it, modelNow(), langNow()) }
            heard(true); inkHeard(span.end)
            if (res == null) { _live.update { it.copy(partial = "") }; return }   // nobody spoke
            heardMs += Wav.durationMs(pcm.size); spentMs += android.os.SystemClock.elapsedRealtime() - started
            val words = dictations.words()
            val text = WordList.apply(res.text, words).replace(Regex("""\s+"""), " ").trim()
            if (text.isEmpty()) { _live.update { it.copy(partial = "") }; return }
            val seg = LiveSegment.of(text, WordList.apply(res.enrichText, words), res.text, res.tags)
            _live.update { it + seg }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            heard(false)
            liveFailed = true   // the whole clip is transcribed again when recording stops, so nothing said is lost
        }
    }

    fun pause() {
        val r = recorder ?: return
        r.paused = true
        synchronized(lock) { segmenter.finish() }?.let { finalsPending.update { n -> n + 1 }; events.trySend(Event.Final(it)) }
    }

    fun resume() { recorder?.paused = false }

    /**
     * Asks to edit the finished text while paused. False unless the recording is paused and every closed sentence has been heard.
     * A sentence that failed while speaking would be missing from the text the user is about to make final, so it is heard once more first
     * (only the audio after the current head); when that fails too the edit is refused and the sentence stays in the recording for the end.
     */
    suspend fun beginEdit(): Boolean {
        val r = recorder ?: return false
        if (!r.paused || finalsPending.value != 0) return false
        if (!liveFailed) return true
        finalsPending.update { it + 1 }
        try {
            val head = _live.value.head
            val from = (head?.sampleEnd?.toInt() ?: 0).coerceIn(0, r.size)
            val heard = hear(r.slice(from, r.size))
            val words = dictations.words()
            val text = heard?.let { WordList.apply(it.text, words).replace(Regex("""\s+"""), " ").trim() }.orEmpty()
            _live.update { t ->
                val keep = t.segments.take(head?.coversSegments ?: 0)
                t.copy(segments = if (heard == null || text.isEmpty()) keep else keep + LiveSegment.of(text, WordList.apply(heard.enrichText, words), heard.text, heard.tags), partial = "")
            }
            liveFailed = false
            return true
        } catch (e: Exception) {
            return false
        } finally {
            finalsPending.update { it - 1 }
        }
    }

    /**
     * The user's edit of the finished text, final from now on: later speech goes after it, no re-hearing ever replaces it. Only while paused and
     * nothing is pending. Tags are carried onto the new words ([ToneAnchor]) and written as one string. Called on every change, so an edit
     * survives the page closing or the recording being stopped from elsewhere.
     */
    fun editHead(text: String): Boolean {
        val r = recorder ?: return false
        if (!r.paused || finalsPending.value != 0) return false
        val end = r.size.toLong()
        _live.update { t ->
            if (text == t.noteText()) t.copy(partial = "")
            else t.copy(head = EditedHead(text, AnnotatedTranscript.serialize(ToneAnchor.anchor(t.noteEnrich(), text), text), t.segments.size, end), partial = "")
        }
        return true
    }

    /** The engine's answer for [pcm], or null when it holds no speech worth hearing (too short or too quiet). */
    private suspend fun hear(pcm: ByteArray): TranscriptionResult? =
        if (Wav.durationMs(pcm.size) < MIN_SENTENCE_MS || AudioLevel.peak(pcm) < Gain.NOISE_PEAK) null
        else newGate().hear(pcm) { engine.transcribe(it, modelNow(), langNow()) }

    /** Stops without keeping anything: no note, no history, no audio. */
    fun discard() {
        val r = recorder ?: return
        recorder = null; ticker?.cancel(); worker?.cancel(); events.close(); appendTo = null
        scope.launch { r.stop(); _live.value = LiveTranscript(); _ink.value = Ink(); forgetModel(); _state.value = VoiceState.Idle }
    }

    fun stop() {
        val r = recorder ?: return
        recorder = null; ticker?.cancel()
        val target = appendTo; val from = origin   // read once: the result is saved for these, whatever starts next
        scope.launch {
            val pcm = r.stop()
            _state.value = VoiceState.Transcribing
            // The recording is on disk before the engine hears it: if the engine fails, nothing said is lost and another model can try.
            val audio = if (precheck(pcm) == null) runCatching { files.dictationAudioPath().also { files.file(it).writeBytes(Wav.toWavBytes(pcm)) } }.getOrNull() else null
            synchronized(lock) { segmenter.finish() }?.let { finalsPending.update { n -> n + 1 }; events.trySend(Event.Final(it)) }
            val done = CompletableDeferred<Unit>()
            events.trySend(Event.Finish(done)); done.await(); events.close()
            val result = try {
                // no filter and no model is always right about a whisper: a recording without words stays in History, where it can be heard again
                finishLive(pcm, audio, target, from).let { if (it is VoiceState.Failed && it.kind == Failure.Empty) kept(Failure.Empty, NO_WORDS, pcm, audio, target, from) else it }
            } catch (e: Exception) { failed(e, pcm, audio, target, from) }
            forgetModel(); _ink.value = Ink(); gate = null
            appendTo = null   // after the note is saved and before the result is shown: nothing can start in between, so a quick restart keeps its own target
            _state.value = result
        }
    }

    /**
     * The engine failed: the recording stays as a history row (status "failed", empty text) so it can be heard again from History even when the
     * screen that would offer a retry is not in front (the bubble, the keyboard).
     */
    private suspend fun failed(e: Exception, pcm: ByteArray, audio: String?, target: Long?, from: Origin) =
        kept(if (e is UnsupportedLanguageException) Failure.Language else Failure.Engine, e.message ?: "The speech model failed.", pcm, audio, target, from)

    private suspend fun kept(kind: Failure, why: String, pcm: ByteArray, audio: String?, target: Long?, from: Origin): VoiceState {
        val id = if (audio == null) 0L else runCatching {
            dictations.insert(DictationRecord(0, Instant.now(), Wav.durationMs(pcm.size).toLong(), "", "", emptyList(), modelNow(), audio, 0, "failed", why, null, from.key))
        }.getOrDefault(0L)
        return VoiceState.Failed(kind, audio, target, id)
    }

    /** Hears a recording that failed in the engine, or had no words, again with [modelId] and saves it the way a normal one is saved. Asked for by hand, so all of it is heard. */
    suspend fun retryWith(audioPath: String, modelId: String, noteId: Long? = null, failedDictationId: Long = 0): VoiceState {
        _state.value = VoiceState.Transcribing
        model = modelId
        // a recording made for the Tasks page is heard again for the Tasks page, not turned into a note
        val from = if (failedDictationId != 0L && dictations.get(failedDictationId)?.origin == Origin.Tasks.key) Origin.Tasks else Origin.App
        val result = try { process(Wav.pcmOf(files.resolve(audioPath).readBytes()), audioPath, noteId, from, null).let { if (it is VoiceState.Done && failedDictationId != 0L) dictations.delete(failedDictationId); if (it is VoiceState.Failed) it.copy(audioPath = audioPath, noteId = noteId, dictationId = failedDictationId) else it } }
        catch (e: Exception) { VoiceState.Failed(if (e is UnsupportedLanguageException) Failure.Language else Failure.Engine, audioPath, noteId, failedDictationId) }
        forgetModel()
        _state.value = result
        return result
    }

    fun acknowledge() { if (_state.value !is VoiceState.Recording && _state.value !is VoiceState.Transcribing) _state.value = VoiceState.Idle }

    private fun precheck(pcm: ByteArray): VoiceState? {
        if (Wav.durationMs(pcm.size) < 300) return VoiceState.Failed(Failure.TooShort)
        if (AudioLevel.peak(pcm) < Gain.NOISE_PEAK) return VoiceState.Failed(Failure.Silent)
        return null
    }

    /** Saves the sentences gathered live; if any of them failed, or none came out, transcribes the whole clip instead. */
    private suspend fun finishLive(pcm: ByteArray, audio: String?, target: Long?, from: Origin): VoiceState {
        precheck(pcm)?.let { return it }
        val t = _live.value
        val head = t.head
        if (head != null) return finishEdited(pcm, audio, target, from, t, head)
        if (liveFailed || t.isEmpty) return process(pcm, audio, target, from, gate)
        // Live type already typed the sentences into another app: changing them now would leave two versions.
        if (from != Origin.LiveType && FinalPass.worthIt(langNow(), ModelCatalog.find(modelNow())?.tones == true, Wav.durationMs(pcm.size), t.segments.size, heardMs, spentMs)) {
            val started = System.currentTimeMillis()
            val whole = try { gate.hear(pcm) { engine.transcribe(it, modelNow(), langNow()) } } catch (e: Exception) { null }   // the live text is complete, so a failure here costs nothing
            if (whole != null && FinalPass.believe(t.noteText(), whole.text)) return saveHeard(pcm, whole, started, audio, target, from)
        }
        return persist(pcm, t.segments.joinToString(" ") { it.raw }, t.noteText(), t.noteEnrich(), t.segments.flatMap { it.tags }.distinct(), System.currentTimeMillis() - spentMs, audio, target, from)   // the time the model worked on these words while you spoke
    }

    /**
     * A recording whose finished text was edited while paused: the head is final. The words spoken after it are the sentences heard live, or,
     * when one of them failed, one hearing of the audio after the head (never the audio before it). If even that fails the head is still saved,
     * with the recording, and the note says the later words were not heard.
     */
    private suspend fun finishEdited(pcm: ByteArray, audio: String?, target: Long?, from: Origin, t: LiveTranscript, head: EditedHead): VoiceState {
        var raw = t.later.joinToString(" ") { it.raw }; var tail = t.later.joinToString(" ") { it.text }; var tailEnrich = t.later.joinToString(" ") { it.enrich }
        var tags = t.segments.flatMap { it.tags }.distinct()
        var lost: String? = null
        if (liveFailed) {
            try {
                val heard = hear(pcm.copyOfRange(head.sampleEnd.toInt().coerceIn(0, pcm.size), pcm.size))
                val words = dictations.words()
                tail = heard?.let { WordList.apply(it.text, words).replace(Regex("""\s+"""), " ").trim() }.orEmpty()
                tailEnrich = if (tail.isEmpty()) "" else WordList.apply(heard!!.enrichText, words)
                raw = heard?.text.orEmpty(); tags = (tags + (heard?.tags ?: emptyList())).distinct()
            } catch (e: Exception) { tail = ""; tailEnrich = ""; raw = ""; lost = LOST_TAIL }
        }
        if (head.text.isBlank() && tail.isBlank()) return VoiceState.Failed(Failure.Empty)
        return persist(pcm, t.segments.take(head.coversSegments).joinToString(" ") { it.raw }.let { h -> listOf(h, raw).filter { it.isNotBlank() }.joinToString(" ") }, tail, tailEnrich, tags, System.currentTimeMillis() - spentMs, audio, target, from, head, lost)
    }

    internal suspend fun process(pcm: ByteArray, audio: String? = null, target: Long? = appendTo, from: Origin = origin, gate: VoiceGate? = newGate()): VoiceState {
        precheck(pcm)?.let { return it }
        val started = System.currentTimeMillis()
        val heard = gate.hear(pcm) { engine.transcribe(it, modelNow(), langNow()) } ?: return VoiceState.Failed(Failure.Empty)
        return saveHeard(pcm, heard, started, audio, target, from)
    }

    private suspend fun saveHeard(pcm: ByteArray, result: TranscriptionResult, started: Long, audio: String?, target: Long?, from: Origin): VoiceState {
        val words = dictations.words()
        val text = WordList.apply(result.text, words).replace(Regex("""\s+"""), " ").trim()
        if (text.isEmpty()) return VoiceState.Failed(Failure.Empty)
        return persist(pcm, result.text, text, WordList.apply(result.enrichText, words), result.tags, started, audio, target, from)
    }

    /**
     * [spoken] and [enrich] are the words heard (all of them, or only those after [head], the user's edit, which is kept as it is and never cleaned).
     * [lostNote] says the words after the head could not be heard.
     */
    private suspend fun persist(pcm: ByteArray, rawText: String, spoken: String, enrich: String, tags: List<String>, started: Long, savedAudio: String?, target: Long?, from: Origin, head: EditedHead? = null, lostNote: String? = null): VoiceState {
        val ms = Wav.durationMs(pcm.size)
        // Optional AI cleanup: any failure keeps the words as they were said, and says so.
        val vocabulary = dictations.words().map { it.replace }.filter { it.isNotBlank() }
        val cleaned = spoken.takeIf { it.isNotBlank() && from != Origin.Tasks && from != Origin.LiveType }?.let { s -> cleanup?.takeIf { it.enabled }?.clean(s, app.talkto.model.AppKind.Document, voiceNote = true, vocabulary = vocabulary) }
        val tail = cleaned?.takeIf { it.error == null }?.text ?: spoken
        val text = head?.then(tail) ?: tail
        val cleanupNote = cleaned?.error ?: lostNote
        lastText = text
        val audio = savedAudio ?: files.dictationAudioPath().also { files.file(it).writeBytes(Wav.toWavBytes(pcm)) }
        val enrich = listOf(head?.enrich.orEmpty(), enrich).filter { it.isNotBlank() }.joinToString(" ")
        val tone = AnnotatedTranscript.parse(enrich).dominantTone
        // A cleaned-up or edited text can merge, split or change sentences: the note's mood is the tone of the words it actually holds.
        val noteTone = if (head == null && text == spoken) tone else app.talkto.model.ToneAnchor.dominant(app.talkto.model.ToneAnchor.anchor(enrich, text))
        val dictId = dictations.insert(
            DictationRecord(0, Instant.now(), ms.toLong(), rawText, text, tags, modelNow(), audio, System.currentTimeMillis() - started, "ok", null, enrich, from.key),
        )
        val existing = target?.let { notes.get(it) }
        // From the bubble, the keyboard or the tile the words go to the history only (and the clipboard); only the app makes notes.
        if (existing == null && from != Origin.App && from != Origin.BubbleNote) return VoiceState.Done(0, tone, cleanupNote = cleanupNote, dictationId = dictId, origin = from)
        val noteAudio = files.voiceNoteAudioPath(text.take(30))
        val info = ModelCatalog.find(modelNow())
        if (existing != null) {
            // The note's recording grows by the new clip, in a new file, so "Hear again" covers the whole note; the old file goes once nothing uses it.
            files.file(noteAudio).writeBytes(existing.audioPath?.let { old -> runCatching { Wav.concat(files.resolve(old).readBytes(), pcm) }.getOrNull() } ?: Wav.toWavBytes(pcm))
            val merged = appendedTo(existing, text, enrich).copy(
                audioPath = noteAudio, language = existing.language ?: langNow(),
                model = if (existing.model == null || info?.tones == true) modelNow() else existing.model,
            )
            notes.upsert(merged)
            existing.audioPath?.let { dropAudioIfUnused(it) }
            return VoiceState.Done(existing.id, merged.tone, appended = true, cleanupNote = cleanupNote)
        }
        files.file(noteAudio).writeBytes(Wav.toWavBytes(pcm))
        val quick = if (settings?.autoTitle != false) Titles.heuristic(text) else ""
        val note = notes.upsert(Note.blank().copy(title = quick, body = text, enrichText = enrich, tone = noteTone, audioPath = noteAudio, sourceDictationId = dictId, model = modelNow(), language = langNow()))
        // A model, when one is set up, may write a better title a moment later; it only replaces the quick one if the user has not touched it.
        if (quick.isNotEmpty() && cleanup?.aiReady == true && settings?.cleanupOn == true) scope.launch {
            val better = cleanup.aiTitle(text) ?: return@launch
            notes.get(note.id)?.takeIf { it.title == quick }?.let { notes.upsert(it.copy(title = better)) }
        }
        return VoiceState.Done(note.id, tone, cleanupNote = cleanupNote)
    }

    /** The desktop's rule for dictating into a note: a list gets a new item, text gets the words on a new line. */
    private fun appendedTo(n: Note, text: String, enrich: String): Note {
        val enriched = listOfNotNull(n.enrichText?.takeIf { it.isNotBlank() }, enrich).joinToString("\n")
        val tone = AnnotatedTranscript.parse(enriched).dominantTone
        val anchored = app.talkto.model.ToneAnchor.dominant(app.talkto.model.ToneAnchor.anchor(enriched, (n.body.trimEnd() + "\n" + text).trimStart()))
        return if (n.kind == app.talkto.model.NoteKind.List) n.copy(items = n.items + app.talkto.model.NoteItem(0, text, false), enrichText = enriched, tone = tone)
        // body and body_html move together: the editor loads the HTML first, so words added to the plain body alone would stay hidden and then be written over
        else n.copy(body = (n.body.trimEnd() + "\n" + text).trimStart(), bodyHtml = n.bodyHtml?.let { RichHtml.appendPlain(it, text) }, enrichText = enriched, tone = anchored)
    }

    companion object {
        /** Why a recording with [pick] cannot start, or null when it can. The keyboard asks the same question. */
        fun whyNot(pick: ModelStore.Pick, engine: SpeechEngine, store: ModelStore): VoiceState? = when {
            app.talkto.meeting.MeetingMic.busy -> VoiceState.Failed(Failure.Meeting)
            app.talkto.speech.Microphone.busy -> VoiceState.Failed(Failure.Busy)
            pick is ModelStore.Pick.None && pick.reason == ModelStore.Pick.Reason.Language -> VoiceState.Failed(Failure.Language)
            engine.isDemo(pick.id) -> null                       // the demo engine (emulator) needs no model, so none being chosen is fine there
            pick is ModelStore.Pick.None || !store.isInstalled(pick.id) -> VoiceState.NoModel         // nothing chosen, or the chosen one was deleted: the Models page opens
            else -> null
        }
        private const val FIRST_EVERY = 5            // until there are words, a look as soon as there is enough sound for one
        private const val PARTIAL_EVERY = 16            // x 50 ms: a look at the open sentence every 0.8 s
        private const val MIN_PARTIAL_BYTES = Wav.BYTES_PER_SECOND * 6 / 10
        private const val MIN_SENTENCE_MS = 250
        private const val UNSURE_BYTES = Wav.BYTES_PER_SECOND * 3 / 4   // of the newest sound the gate has not heard enough yet
        internal const val NO_WORDS = "No words were heard. If you did speak, hear it again with another model."
        private const val LOST_TAIL = "The words after your edit could not be heard. The recording is kept."
    }
}
