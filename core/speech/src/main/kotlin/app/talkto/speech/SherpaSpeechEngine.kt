package app.talkto.speech

import android.content.Context
import app.talkto.model.EngineException
import app.talkto.model.ModelCatalog
import app.talkto.model.TranscriptionResult
import app.talkto.model.UnsupportedLanguageException
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineDolphinModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineOmnilingualAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** What kind of network a sherpa-onnx model is, which decides how its files are wired up. */
enum class SherpaFamily { Whisper, NemoTransducer, SenseVoice, Dolphin, Omnilingual, Qwen3, NemoCtc, StreamingZipformer }

object SherpaModels {
    private val families = mapOf(
        "whisper-tiny" to SherpaFamily.Whisper, "whisper-small" to SherpaFamily.Whisper, "whisper-medium" to SherpaFamily.Whisper,
        "whisper-turbo" to SherpaFamily.Whisper, "whisper-large-v3" to SherpaFamily.Whisper,
        "parakeet-v3" to SherpaFamily.NemoTransducer, "sense-voice" to SherpaFamily.SenseVoice, "dolphin-small" to SherpaFamily.Dolphin,
        "omnilingual-300m" to SherpaFamily.Omnilingual, "omnilingual-1b" to SherpaFamily.Omnilingual, "qwen3-asr" to SherpaFamily.Qwen3,
        "indic-bn" to SherpaFamily.NemoCtc, "fastconformer-bn" to SherpaFamily.NemoCtc, "bangla-vosk" to SherpaFamily.StreamingZipformer,
    )
    fun familyOf(id: String): SherpaFamily? = families[id]
    val ids: Set<String> get() = families.keys
}

/**
 * Runs the sherpa-onnx models. Like [NativeSpeechEngine] one worker thread owns the recognizer, the model loads on first use and is dropped
 * after five idle minutes. Only one model is held at a time; a different model, or the same one for a different language, loads again.
 */
class SherpaSpeechEngine(private val context: Context, private val store: ModelStore, private val threads: () -> Int = { NativeSpeechEngine.performanceCores() }) : SpeechEngine {
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "talkto-sherpa") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var offline: OfflineRecognizer? = null
    private var online: OnlineRecognizer? = null
    private var loaded: String? = null
    private var idle: Job? = null

    override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult = withContext(dispatcher) {
        idle?.cancel()
        try {
            val family = SherpaModels.familyOf(modelId) ?: throw EngineException("$modelId is not a sherpa-onnx model.")
            load(modelId, family, language ?: "en")
            val seconds = pcm.size / 16000.0
            when (family) {
                SherpaFamily.StreamingZipformer -> decodeOnline(pcm, seconds)
                else -> decodeOffline(pcm, seconds, family)
            }
        } catch (e: EngineException) {
            throw e
        } catch (e: UnsatisfiedLinkError) {
            throw EngineException("The speech engine could not be loaded on this phone.", e)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw EngineException("The speech engine failed: ${e.message}", e)
        } finally {
            idle = scope.launch { delay(IDLE_MS); unloadNow() }
        }
    }

    private fun decodeOffline(pcm: FloatArray, seconds: Double, family: SherpaFamily): TranscriptionResult {
        val rec = offline!!
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(pcm, 16000)
            rec.decode(stream)
            val r = rec.getResult(stream)
            val text = r.text.trim()
            // SenseVoice is the one model here that also names the mood ("<|HAPPY|>"): it becomes the same [Tag] text Kitten writes.
            val tone = if (family == SherpaFamily.SenseVoice) senseVoiceTone(r.emotion) else null
            val enrich = if (tone != null && text.isNotEmpty()) "[$tone]$text[/$tone]" else text
            return TranscriptionResult(text, enrich, null, listOfNotNull(tone), seconds)
        } finally { stream.release() }
    }

    private fun decodeOnline(pcm: FloatArray, seconds: Double): TranscriptionResult {
        val rec = online!!
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(pcm, 16000)
            stream.acceptWaveform(FloatArray(8000), 16000)   // half a second of silence lets the last words out of the streaming model
            stream.inputFinished()
            while (rec.isReady(stream)) rec.decode(stream)
            val text = rec.getResult(stream).text.trim()
            return TranscriptionResult(text, text, null, emptyList(), seconds)
        } finally { stream.release() }
    }

    private fun load(modelId: String, family: SherpaFamily, language: String) {
        val key = "$modelId/${languageFor(family, language)}"
        if (loaded == key) return
        unloadNow()
        val dir = store.packDir(modelId)?.takeIf { store.isInstalled(modelId) } ?: throw EngineException("This speech model is not downloaded yet.")
        if (family == SherpaFamily.StreamingZipformer) online = OnlineRecognizer(null, onlineConfig(dir))
        else offline = OfflineRecognizer(null, offlineConfig(dir, family, language))
        loaded = key
    }

    private fun feat() = FeatureConfig(sampleRate = 16000, featureDim = 80)

    private fun onlineConfig(dir: File) = OnlineRecognizerConfig(
        featConfig = feat(),
        modelConfig = OnlineModelConfig(
            transducer = OnlineTransducerModelConfig(encoder = path(dir, "encoder.onnx"), decoder = path(dir, "decoder.onnx"), joiner = path(dir, "joiner.onnx")),
            tokens = path(dir, "tokens.txt"), numThreads = threads(), modelType = "zipformer2",
        ),
        enableEndpoint = false,
    )

    private fun offlineConfig(dir: File, family: SherpaFamily, language: String): OfflineRecognizerConfig {
        val lang = languageFor(family, language)
        val m = when (family) {
            SherpaFamily.Whisper -> {
                val prefix = dir.listFiles { f -> f.name.endsWith("-encoder.int8.onnx") }?.firstOrNull()?.name?.removeSuffix("-encoder.int8.onnx") ?: throw EngineException("The Whisper files are missing.")
                OfflineModelConfig(
                    // tailPaddings -1 is what makes Whisper return words (not an empty text) for Bengali in sherpa-onnx's own reports; English keeps the default.
                    whisper = OfflineWhisperModelConfig(encoder = path(dir, "$prefix-encoder.int8.onnx"), decoder = path(dir, "$prefix-decoder.int8.onnx"), language = lang, tailPaddings = if (lang == "en") 1000 else -1),
                    tokens = path(dir, "$prefix-tokens.txt"),
                )
            }
            SherpaFamily.NemoTransducer -> OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(encoder = path(dir, "encoder.int8.onnx"), decoder = path(dir, "decoder.int8.onnx"), joiner = path(dir, "joiner.int8.onnx")),
                tokens = path(dir, "tokens.txt"), modelType = "nemo_transducer",
            )
            SherpaFamily.SenseVoice -> OfflineModelConfig(senseVoice = OfflineSenseVoiceModelConfig(model = path(dir, "model.int8.onnx"), language = lang), tokens = path(dir, "tokens.txt"))
            SherpaFamily.Dolphin -> OfflineModelConfig(dolphin = OfflineDolphinModelConfig(model = path(dir, "model.int8.onnx")), tokens = path(dir, "tokens.txt"))
            SherpaFamily.Omnilingual -> OfflineModelConfig(omnilingual = OfflineOmnilingualAsrCtcModelConfig(model = path(dir, "model.int8.onnx")), tokens = path(dir, "tokens.txt"))
            SherpaFamily.Qwen3 -> OfflineModelConfig(
                qwen3Asr = OfflineQwen3AsrModelConfig(convFrontend = path(dir, "conv_frontend.onnx"), encoder = path(dir, "encoder.int8.onnx"), decoder = path(dir, "decoder.int8.onnx"), tokenizer = path(dir, "tokenizer")),
                tokens = "",
            )
            SherpaFamily.NemoCtc -> OfflineModelConfig(nemo = OfflineNemoEncDecCtcModelConfig(model = path(dir, if (File(dir, "bn/model.int8.onnx").isFile) "bn/model.int8.onnx" else "model.int8.onnx")), tokens = path(dir, "tokens.txt"))   // IndicConformer keeps its model in bn/
            SherpaFamily.StreamingZipformer -> error("streaming models use onlineConfig")
        }
        m.numThreads = threads()
        return OfflineRecognizerConfig(featConfig = feat(), modelConfig = m)
    }

    override fun unload() { scope.launch { unloadNow() } }

    private fun unloadNow() { runCatching { offline?.release() }; runCatching { online?.release() }; offline = null; online = null; loaded = null }

    companion object {
        private const val IDLE_MS = 5 * 60 * 1000L

        private fun path(dir: File, name: String) = File(dir, name).absolutePath

        /** The language code a model is told: the user's choice when the model has a language knob, "" (detect) for "auto". */
        internal fun languageFor(family: SherpaFamily, language: String): String = when (family) {
            SherpaFamily.Whisper, SherpaFamily.SenseVoice -> if (language == "auto") "" else language
            else -> ""
        }

        /** SenseVoice's emotion tag ("<|HAPPY|>") as one of the tone names the app shows; neutral and anything unknown is no tone. */
        internal fun senseVoiceTone(emotion: String): String? = when (emotion.trim().removePrefix("<|").removeSuffix("|>").uppercase()) {
            "HAPPY" -> "Happy"; "SAD" -> "Sad"; "ANGRY" -> "Angry"; "FEARFUL" -> "Fearful"; "DISGUSTED" -> "Disgusted"; "SURPRISED" -> "Surprised"
            else -> null
        }
    }
}

/**
 * Sends each recording to the engine that runs its model: Kitten models to [kitten] (the native engine, or the demo engine on a phone that cannot
 * run it), everything else to [sherpa]. The demo question is answered per model too, so a sherpa model is always real, even in the emulator.
 */
class RoutingSpeechEngine(private val kitten: SpeechEngine, private val sherpa: SpeechEngine) : SpeechEngine {
    private fun engineFor(modelId: String) = if (ModelCatalog.find(modelId)?.runner == "sherpa") sherpa else kitten
    @Volatile private var last: SpeechEngine? = null

    /** The engine for [modelId]; when it is not the one used last, the other is unloaded so two big models never stay in memory together. */
    private fun route(modelId: String): SpeechEngine {
        val e = engineFor(modelId)
        last?.takeIf { it !== e }?.unload()
        last = e
        return e
    }

    override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
        // Kitten has no Bangla: say so, instead of quietly hearing English.
        if (language == "bn" && ModelCatalog.find(modelId)?.runner != "sherpa") throw UnsupportedLanguageException(modelId, language)
        return route(modelId).transcribe(pcm, modelId, language, partial)
    }
    override fun isDemo(modelId: String) = engineFor(modelId).isDemo(modelId)
    override fun unload() { kitten.unload(); sherpa.unload() }
}
