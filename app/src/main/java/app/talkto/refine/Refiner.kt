package app.talkto.refine

import app.talkto.cleanup.CleanupService
import app.talkto.data.DictationRepository
import app.talkto.model.AutoProfile
import app.talkto.model.AutoProfiles
import app.talkto.model.CleanupResult
import app.talkto.model.CleanupStyles
import app.talkto.model.RefineAction
import app.talkto.model.RefineActions
import app.talkto.model.RefineStyle
import app.talkto.model.AudioLevel
import app.talkto.model.FileStore
import app.talkto.model.Gain
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelInfo
import app.talkto.model.Wav
import app.talkto.model.WordList
import app.talkto.model.hear
import app.talkto.speech.MicDevices
import app.talkto.speech.MicSource
import app.talkto.speech.ModelStore
import app.talkto.speech.PcmSource
import app.talkto.speech.Recorder
import app.talkto.speech.SpeechEngine
import app.talkto.ui.settings.SettingsRepository
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The words heard in a recording, as the speech model wrote them. */
data class Heard(val text: String, val enrich: String, val raw: String)

/**
 * The Refine button: does again, from the saved recording, what the live dictation did once. Hearing it again with a bigger model, tidying
 * the text in a chosen style, and writing a title. Nothing is saved here; the caller applies what the person accepts.
 */
@Singleton
class Refiner @Inject constructor(
    private val engine: SpeechEngine,
    private val store: ModelStore,
    private val files: FileStore,
    private val dictations: DictationRepository,
    val cleanup: CleanupService,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
    private val sounds: app.talkto.speech.SoundTagger? = null,
) {
    /** The microphone for dictating an instruction; tests swap in a pretend one. */
    var micSource: () -> PcmSource = { MicSource(MicDevices.find(context, settings.micDeviceId), settings.micBoost) }
    private var recorder: Recorder? = null

    /** Downloaded speech models this build can run. */
    fun models(): List<ModelInfo> = ModelCatalog.all.filter { ModelCatalog.isSupported(it) && store.isInstalled(it.id) }

    /** The downloaded models that can hear the language setting (what "Try another model" offers). */
    fun modelsForLanguage(): List<ModelInfo> = models().filter { it.hears(settings.language) }

    /** The model to suggest: the best one that fits free memory (the Quality profile), or the one in use. */
    fun suggestedModel(): String =
        AutoProfiles.pick(AutoProfile.Quality, store.hardware(), settings.language, models().map { it.id }.toSet()) ?: store.active(settings.language).ifEmpty { models().firstOrNull()?.id.orEmpty() }

    /** The language setting: what a recording is heard in unless the note says otherwise. */
    val language: String get() = settings.language

    suspend fun hearAgain(audioPath: String, modelId: String, language: String? = null): Result<Heard> = runCatching {
        val wav = withContext(Dispatchers.IO) { Wav.parse(files.resolve(audioPath).readBytes()) }
        require(wav.sampleRate == Wav.SAMPLE_RATE) { "The recording is not 16 kHz." }
        val res = engine.transcribe(Gain.apply(wav.samples), modelId, language ?: settings.language)
        val words = dictations.words()
        val text = WordList.apply(res.text, words).replace(Regex("""\s+"""), " ").trim()
        check(text.isNotEmpty()) { "Nothing was heard in the recording." }
        Heard(text, WordList.apply(res.enrichText, words), res.text)
    }

    /** The user's presets, in their order. */
    var styles: List<RefineStyle>
        get() = settings.refineStyles
        set(v) { settings.refineStyles = v }

    /** Runs a quick action over [text]. Tasks has no text result and is handled by the caller. */
    suspend fun run(action: RefineAction, text: String): CleanupResult {
        val prompt = RefineActions.prompt(action, text, CleanupStyles.Context(vocabulary(), settings.language)) ?: return CleanupResult(text, null)
        return cleanup.custom(prompt, text, outputBudget = RefineActions.budget(action, text))
    }

    /** Does what [instruction] says to [text]: the free prompt, or a preset's instruction. */
    suspend fun custom(instruction: String, text: String): CleanupResult =
        if (instruction.isBlank()) CleanupResult(text, null) else cleanup.custom(RefineActions.custom(instruction), text, outputBudget = RefineActions.budget(null, text))

    private suspend fun vocabulary() = dictations.words().map { it.replace }.filter { it.isNotBlank() }

    /** Starts listening for a spoken instruction. False when it is already listening or the microphone cannot open. */
    fun startDictation(): Boolean {
        if (recorder != null || app.talkto.meeting.MeetingMic.busy || app.talkto.speech.Microphone.busy) return false   // the sheet says the microphone is not available
        val r = Recorder(onLevel = {}, source = micSource())
        return runCatching { r.start() }.isSuccess.also { if (it) recorder = r }
    }

    val dictating: Boolean get() = recorder != null

    /** Stops listening and returns what was said, written as the speech model heard it (no tone marks, nothing is saved). */
    suspend fun finishDictation(): Result<String> = runCatching {
        val pcm = (recorder ?: error("Not listening.")).also { recorder = null }.stop()
        check(Wav.durationMs(pcm.size) >= 300) { "That was too short." }
        check(AudioLevel.peak(pcm) >= Gain.NOISE_PEAK) { "Nothing was heard." }
        val pick = store.resolve(settings.language)
        // the demo engine (emulator) needs no model; anywhere else nothing chosen, a deleted pick or a language no downloaded model hears is an error
        val model = pick.id.ifEmpty { if (engine.isDemo("")) "" else error(if ((pick as? app.talkto.speech.ModelStore.Pick.None)?.reason == app.talkto.speech.ModelStore.Pick.Reason.Language) "No downloaded speech model hears this language." else "No speech model is chosen. Pick one on the Models page.") }
        val gate = sounds?.takeUnless { engine.isDemo(model) }?.gate()
        val heard = checkNotNull(gate.hear(pcm) { engine.transcribe(it, model, settings.language) }) { "Nothing was heard." }
        val text = WordList.apply(heard.text, dictations.words()).replace(Regex("""\s+"""), " ").trim()
        check(text.isNotEmpty()) { "Nothing was heard." }
        text
    }

    /** Drops a recording in progress. */
    fun cancelDictation() { recorder?.stop(); recorder = null }

    /** "Make tasks" is offered (0.7 P8): the sheet and the editor's menu hand the note's text to the task extractor and open the Tasks page. */
    val makeTasksReady: Boolean get() = MAKE_TASKS_READY

    suspend fun title(text: String): String = cleanup.title(text)

    companion object { const val MAKE_TASKS_READY = true }
}
