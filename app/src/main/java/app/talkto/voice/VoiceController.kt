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
import app.talkto.model.Gain
import app.talkto.model.FileStore
import app.talkto.model.LiveSegment
import app.talkto.model.LiveTranscript
import app.talkto.model.Segmenter
import app.talkto.model.Span
import app.talkto.model.Titles
import app.talkto.model.Note
import app.talkto.model.ModelCatalog
import app.talkto.model.RichHtml
import app.talkto.model.UnsupportedLanguageException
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
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

sealed interface VoiceState {
    data object Idle : VoiceState
    data class Recording(val seconds: Int, val level: Float, val paused: Boolean = false) : VoiceState
    data object Transcribing : VoiceState
    /**
     * [cleanupNote] is set when AI cleanup was on but did not apply: the note then holds the raw words.
     * A dictation made outside the app is kept only in the history: [noteId] is 0 and [dictationId] says which one.
     */
    data class Done(val noteId: Long, val tone: String?, val appended: Boolean = false, val cleanupNote: String? = null, val dictationId: Long = 0) : VoiceState
    /** [audioPath] is the recording when it was saved before the engine failed (so another model can hear it); [noteId] the note it was meant for. */
    data class Failed(val kind: Failure, val audioPath: String? = null, val noteId: Long? = null, val dictationId: Long = 0) : VoiceState
    data object NoModel : VoiceState
}

enum class Failure { TooShort, Silent, Empty, Microphone, Engine, Language }

/** Where a dictation was started. Inside the app it makes a note; from the bubble, the keyboard or the tile it goes to the history only. */
enum class Origin(val key: String) { App("app"), Bubble("bubble"), Keyboard("keyboard"), Tile("tile"), BubbleNote("app") }   // BubbleNote: recorded in the bubble but kept as a note, so its history row is a plain app dictation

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
    @Volatile private var recorder: Recorder? = null
    @Volatile private var level = 0f
    private var ticker: Job? = null
    private var worker: Job? = null
    private var events = Channel<Event>(Channel.UNLIMITED)
    private var segmenter = Segmenter()
    private val lock = Any()
    @Volatile private var liveFailed = false
    private val _appendTo = MutableStateFlow<Long?>(null)
    /** The note this recording adds to, from the start until its words are saved: the editor of that note is read-only meanwhile. */
    val appendingTo: StateFlow<Long?> = _appendTo
    /** Set when the recording continues an existing note: the words are added to it instead of making a new note. */
    internal var appendTo: Long?
        get() = _appendTo.value
        set(v) { _appendTo.value = v }
    /** Who asked for the next (or current) recording; read when it is saved. */
    @Volatile internal var origin: Origin = Origin.App
    private val partialQueued = AtomicBoolean(false)
    /** Sentences closed but not yet transcribed: while any wait, the live preview is skipped so the final text is never delayed by it. */
    private val finalsPending = java.util.concurrent.atomic.AtomicInteger(0)
    /** The demo engine needs no model; the real one needs the selected pack. */
    private fun needsModel(model: String) = !engine.isDemo(model)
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
    private fun cannotStart(): VoiceState? {
        val m = store.active(langSetting())
        return when {
            m.isEmpty() -> VoiceState.Failed(Failure.Language)
            needsModel(m) && !store.isInstalled(m) -> VoiceState.NoModel
            else -> null
        }
    }

    private sealed interface Event {
        data class Final(val span: Span) : Event
        data object Partial : Event
        data class Finish(val done: CompletableDeferred<Unit>) : Event
    }

    /** Called from the UI (the activity is visible, so the service may start). False if it cannot, with the reason in [state]. */
    fun requestStart(appendTo: Long? = null, origin: Origin = Origin.App): Boolean {
        if (_state.value is VoiceState.Recording || _state.value is VoiceState.Transcribing) return false
        cannotStart()?.let { _state.value = it; return false }
        this.appendTo = appendTo; this.origin = origin
        ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
        return true
    }

    /**
     * For the bubble service, which holds its own microphone foreground service (promoted while talkto was on screen): records in this
     * process without starting [RecordingService]. False if it cannot, with the reason in [state].
     */
    fun startHere(appendTo: Long? = null, origin: Origin = Origin.Bubble): Boolean {
        if (_state.value is VoiceState.Recording || _state.value is VoiceState.Transcribing) return false
        cannotStart()?.let { _state.value = it; return false }
        this.appendTo = appendTo; this.origin = origin
        beginRecording()
        return _state.value is VoiceState.Recording
    }

    /** The system refused the microphone service: report it instead of crashing. */
    internal fun failMicrophone() { _state.value = VoiceState.Failed(Failure.Microphone) }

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
        val noteAudio = d.audioPath?.let { src -> files.voiceNoteAudioPath(d.text.take(30)).also { files.file(it).writeBytes(files.resolve(src).readBytes()) } }
        return notes.upsert(Note.blank().copy(body = d.text, enrichText = d.enrichText, tone = AnnotatedTranscript.parse(enrich).dominantTone, audioPath = noteAudio, sourceDictationId = d.id)).id
    }

    /** Called by the service once it is in the foreground. */
    internal fun beginRecording() {
        events = Channel(Channel.UNLIMITED); segmenter = Segmenter(); liveFailed = false; partialQueued.set(false); finalsPending.set(0); language = langSetting(); model = store.active(language)
        _live.value = LiveTranscript()
        val r = Recorder({ level = it }, ::onChunk, sourceFactory())
        try { r.start() } catch (e: Exception) { _state.value = VoiceState.Failed(Failure.Microphone); return }
        recorder = r
        _state.value = VoiceState.Recording(0, 0f)
        worker = scope.launch { for (e in events) handle(r, e) }
        ticker = scope.launch {
            var n = 0
            while (true) {
                _state.value = VoiceState.Recording(r.seconds.toInt(), level, r.paused)
                if (r.limitReached) { stop(); break }
                if (++n % PARTIAL_EVERY == 0 && !r.paused && finalsPending.get() == 0 && partialQueued.compareAndSet(false, true)) events.trySend(Event.Partial)
                delay(50)
            }
        }
    }

    /** Recorder thread: cut the running audio into sentences and queue each finished one for its final transcription. */
    private fun onChunk(chunk: ByteArray) {
        val spans = synchronized(lock) { segmenter.feed(chunk) }
        for (sp in spans) { finalsPending.incrementAndGet(); events.trySend(Event.Final(sp)) }
    }

    private suspend fun handle(r: Recorder, e: Event) {
        when (e) {
            is Event.Final -> try { commit(r, e.span) } finally { finalsPending.decrementAndGet() }
            Event.Partial -> {
                partialQueued.set(false)
                val open = synchronized(lock) { segmenter.openSpan() } ?: return
                if (open.end - open.start < MIN_PARTIAL_BYTES) return
                val text = runCatching { engine.transcribe(toFloats(r.slice(open.start, open.end)), modelNow(), langNow(), partial = true).text }.getOrNull()?.trim()
                // Only show it if that sentence is still the one being spoken.
                if (!text.isNullOrEmpty() && synchronized(lock) { segmenter.openSpan()?.start } == open.start) _live.value = _live.value.copy(partial = text)
            }
            is Event.Finish -> e.done.complete(Unit)
        }
    }

    private suspend fun commit(r: Recorder, span: Span) {
        val pcm = r.slice(span.start, span.end)
        if (Wav.durationMs(pcm.size) < MIN_SENTENCE_MS || AudioLevel.peak(pcm) < Gain.NOISE_PEAK) { _live.value = _live.value.copy(partial = ""); return }
        try {
            val res = engine.transcribe(toFloats(pcm), modelNow(), langNow())
            val words = dictations.words()
            val text = WordList.apply(res.text, words).replace(Regex("""\s+"""), " ").trim()
            if (text.isEmpty()) { _live.value = _live.value.copy(partial = ""); return }
            _live.value = _live.value + LiveSegment.of(text, WordList.apply(res.enrichText, words), res.text, res.tags)
        } catch (e: Exception) {
            liveFailed = true   // the whole clip is transcribed again when recording stops, so nothing said is lost
        }
    }

    fun pause() {
        val r = recorder ?: return
        r.paused = true
        synchronized(lock) { segmenter.finish() }?.let { finalsPending.incrementAndGet(); events.trySend(Event.Final(it)) }
    }

    fun resume() { recorder?.paused = false }

    /** Stops without keeping anything: no note, no history, no audio. */
    fun discard() {
        val r = recorder ?: return
        recorder = null; ticker?.cancel(); worker?.cancel(); events.close(); appendTo = null
        scope.launch { r.stop(); _live.value = LiveTranscript(); _state.value = VoiceState.Idle }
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
            synchronized(lock) { segmenter.finish() }?.let { finalsPending.incrementAndGet(); events.trySend(Event.Final(it)) }
            val done = CompletableDeferred<Unit>()
            events.trySend(Event.Finish(done)); done.await(); events.close()
            val result = try { finishLive(pcm, audio, target, from) } catch (e: Exception) { failed(e, pcm, audio, target, from) }
            appendTo = null   // after the note is saved and before the result is shown: nothing can start in between, so a quick restart keeps its own target
            _state.value = result
        }
    }

    /**
     * The engine failed: the recording stays as a history row (status "failed", empty text) so it can be heard again from History even when the
     * screen that would offer a retry is not in front (the bubble, the keyboard).
     */
    private suspend fun failed(e: Exception, pcm: ByteArray, audio: String?, target: Long?, from: Origin): VoiceState {
        val id = if (audio == null) 0L else runCatching {
            dictations.insert(DictationRecord(0, Instant.now(), Wav.durationMs(pcm.size).toLong(), "", "", emptyList(), modelNow(), audio, 0, "failed", e.message ?: "The speech model failed.", null, from.key))
        }.getOrDefault(0L)
        return VoiceState.Failed(if (e is UnsupportedLanguageException) Failure.Language else Failure.Engine, audio, target, id)
    }

    /** Hears a recording that failed in the engine again with [modelId] and saves it the way a normal one is saved. */
    suspend fun retryWith(audioPath: String, modelId: String, noteId: Long? = null, failedDictationId: Long = 0): VoiceState {
        _state.value = VoiceState.Transcribing
        model = modelId
        val pcm = Wav.pcmOf(files.resolve(audioPath).readBytes())
        val result = try { process(pcm, audioPath, noteId, Origin.App).also { if (it is VoiceState.Done && failedDictationId != 0L) dictations.delete(failedDictationId) } }
        catch (e: Exception) { VoiceState.Failed(if (e is UnsupportedLanguageException) Failure.Language else Failure.Engine, audioPath, noteId, failedDictationId) }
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
        if (liveFailed || t.isEmpty) return process(pcm, audio, target, from)
        return persist(pcm, t.segments.joinToString(" ") { it.raw }, t.noteText(), t.noteEnrich(), t.segments.flatMap { it.tags }.distinct(), System.currentTimeMillis(), audio, target, from)
    }

    internal suspend fun process(pcm: ByteArray, audio: String? = null, target: Long? = appendTo, from: Origin = origin): VoiceState {
        precheck(pcm)?.let { return it }
        val started = System.currentTimeMillis()
        val result = engine.transcribe(toFloats(pcm), modelNow(), langNow())
        val words = dictations.words()
        val text = WordList.apply(result.text, words).replace(Regex("""\s+"""), " ").trim()
        if (text.isEmpty()) return VoiceState.Failed(Failure.Empty)
        return persist(pcm, result.text, text, WordList.apply(result.enrichText, words), result.tags, started, audio, target, from)
    }

    private suspend fun persist(pcm: ByteArray, rawText: String, spoken: String, enrich: String, tags: List<String>, started: Long, savedAudio: String?, target: Long?, from: Origin): VoiceState {
        val ms = Wav.durationMs(pcm.size)
        // Optional AI cleanup: any failure keeps the words as they were said, and says so.
        val vocabulary = dictations.words().map { it.replace }.filter { it.isNotBlank() }
        val cleaned = cleanup?.takeIf { it.enabled }?.clean(spoken, app.talkto.model.AppKind.Document, voiceNote = true, vocabulary = vocabulary)
        val text = cleaned?.takeIf { it.error == null }?.text ?: spoken
        val cleanupNote = cleaned?.error
        lastText = text
        val audio = savedAudio ?: files.dictationAudioPath().also { files.file(it).writeBytes(Wav.toWavBytes(pcm)) }
        val tone = AnnotatedTranscript.parse(enrich).dominantTone
        // A cleaned-up text can merge or split sentences: the note's mood is the tone of the words it actually holds.
        val noteTone = if (text == spoken) tone else app.talkto.model.ToneAnchor.dominant(app.talkto.model.ToneAnchor.anchor(enrich, text))
        val dictId = dictations.insert(
            DictationRecord(0, Instant.now(), ms.toLong(), rawText, text, tags, modelNow(), audio, System.currentTimeMillis() - started, "ok", null, enrich, from.key),
        )
        val existing = target?.let { notes.get(it) }
        // From the bubble, the keyboard or the tile the words go to the history only (and the clipboard); only the app makes notes.
        if (existing == null && from != Origin.App && from != Origin.BubbleNote) return VoiceState.Done(0, tone, cleanupNote = cleanupNote, dictationId = dictId)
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

    /** The samples as floats, with a quiet voice brought up first (see [Gain]): the saved recording itself is not changed. */
    private fun toFloats(pcm: ByteArray): FloatArray =
        Gain.apply(FloatArray(pcm.size / 2).also { f -> val b = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN); for (i in f.indices) f[i] = b.getShort(i * 2) / 32768f })

    private companion object {
        const val PARTIAL_EVERY = 16            // x 50 ms: a look at the open sentence every 0.8 s
        const val MIN_PARTIAL_BYTES = Wav.BYTES_PER_SECOND * 6 / 10
        const val MIN_SENTENCE_MS = 250
    }
}
