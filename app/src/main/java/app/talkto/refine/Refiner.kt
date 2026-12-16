package app.talkto.refine

import app.talkto.cleanup.CleanupService
import app.talkto.data.DictationRepository
import app.talkto.model.AutoProfile
import app.talkto.model.AutoProfiles
import app.talkto.model.CleanupResult
import app.talkto.model.CleanupStyle
import app.talkto.model.FileStore
import app.talkto.model.Gain
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelInfo
import app.talkto.model.Wav
import app.talkto.model.WordList
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeechEngine
import app.talkto.ui.settings.SettingsRepository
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
) {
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

    suspend fun tidy(text: String, style: CleanupStyle): CleanupResult = cleanup.refine(text, style, vocabulary = dictations.words().map { it.replace }.filter { it.isNotBlank() })

    suspend fun title(text: String): String = cleanup.title(text)
}
