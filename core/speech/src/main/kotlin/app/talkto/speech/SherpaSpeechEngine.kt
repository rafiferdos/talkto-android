package app.talkto.speech

import android.content.Context
import app.talkto.model.HanText
import app.talkto.model.EngineException
import app.talkto.model.Fillers
import app.talkto.model.ModelCatalog
import app.talkto.model.Stuck
import app.talkto.model.TranscriptionResult
import app.talkto.model.UnsupportedLanguageException
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineDolphinModelConfig
import com.k2fsa.sherpa.onnx.OfflineZipformerCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineWenetCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMedAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineFunAsrNanoModelConfig
import com.k2fsa.sherpa.onnx.OfflineFireRedAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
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
import com.k2fsa.sherpa.onnx.OnlineNeMoCtcModelConfig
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
enum class SherpaFamily {
    Whisper, NemoTransducer, SenseVoice, Dolphin, Omnilingual, Qwen3, NemoCtc, StreamingZipformer,
    MoonshineV1, MoonshineV2, Transducer, StreamingNemoCtc, StreamingNemoTransducer, Canary, FunAsrNano, Paraformer, ZipformerCtc, WenetCtc, MedAsr, FireRedCtc,
}

object SherpaModels {
    private val families = mapOf(
        "whisper-tiny" to SherpaFamily.Whisper, "whisper-small" to SherpaFamily.Whisper, "whisper-medium" to SherpaFamily.Whisper,
        "whisper-turbo" to SherpaFamily.Whisper, "whisper-large-v3" to SherpaFamily.Whisper,
        "parakeet-v3" to SherpaFamily.NemoTransducer, "sense-voice" to SherpaFamily.SenseVoice, "dolphin-small" to SherpaFamily.Dolphin,
        "omnilingual-300m" to SherpaFamily.Omnilingual, "omnilingual-1b" to SherpaFamily.Omnilingual, "qwen3-asr" to SherpaFamily.Qwen3,
        "indic-bn" to SherpaFamily.NemoCtc, "fastconformer-bn" to SherpaFamily.NemoCtc, "bangla-vosk" to SherpaFamily.StreamingZipformer,
        "moonshine-tiny-en-v1" to SherpaFamily.MoonshineV1, "moonshine-base-en-v1" to SherpaFamily.MoonshineV1,
        "moonshine-tiny-en" to SherpaFamily.MoonshineV2, "moonshine-tiny-ja" to SherpaFamily.MoonshineV2, "moonshine-tiny-ko" to SherpaFamily.MoonshineV2, "moonshine-base-en" to SherpaFamily.MoonshineV2, "moonshine-base-es" to SherpaFamily.MoonshineV2, "moonshine-base-zh" to SherpaFamily.MoonshineV2, "moonshine-base-ja" to SherpaFamily.MoonshineV2, "moonshine-base-ar" to SherpaFamily.MoonshineV2, "moonshine-base-uk" to SherpaFamily.MoonshineV2, "moonshine-base-vi" to SherpaFamily.MoonshineV2,
        "whisper-tiny-en" to SherpaFamily.Whisper, "whisper-base" to SherpaFamily.Whisper, "whisper-base-en" to SherpaFamily.Whisper, "whisper-small-en" to SherpaFamily.Whisper, "whisper-medium-en" to SherpaFamily.Whisper, "distil-small-en" to SherpaFamily.Whisper, "distil-medium-en" to SherpaFamily.Whisper, "distil-large-v35" to SherpaFamily.Whisper,
        "zipformer-en-20m" to SherpaFamily.StreamingZipformer, "zipformer-zh-14m" to SherpaFamily.StreamingZipformer, "zipformer-ru-small" to SherpaFamily.StreamingZipformer, "zipformer-multi8" to SherpaFamily.StreamingZipformer, "zipformer-en-kroko" to SherpaFamily.StreamingZipformer,
        "zipformer-small-en" to SherpaFamily.Transducer, "zipformer-en-punct" to SherpaFamily.Transducer, "zipformer-vi-30m" to SherpaFamily.Transducer, "xasr-zh-en" to SherpaFamily.Transducer,
        "conformer-en-small" to SherpaFamily.NemoCtc, "citrinet-en-512" to SherpaFamily.NemoCtc, "parakeet-ja" to SherpaFamily.NemoCtc,
        "fastconformer-en-live" to SherpaFamily.StreamingNemoCtc,
        "parakeet-v2" to SherpaFamily.NemoTransducer, "parakeet-unified-en" to SherpaFamily.NemoTransducer, "gigaam-ru-en" to SherpaFamily.NemoTransducer,
        "nemotron-live" to SherpaFamily.StreamingNemoTransducer,
        "canary-180m" to SherpaFamily.Canary,
        "sense-voice-2025" to SherpaFamily.SenseVoice, "sense-voice-nano" to SherpaFamily.SenseVoice,
        "funasr-nano" to SherpaFamily.FunAsrNano,
        "medasr" to SherpaFamily.MedAsr,
        "dolphin-base" to SherpaFamily.Dolphin,
        "paraformer-en" to SherpaFamily.Paraformer, "paraformer-trilingual" to SherpaFamily.Paraformer,
        "zipformer-zh-ctc" to SherpaFamily.ZipformerCtc,
        "wenet-yue" to SherpaFamily.WenetCtc,
        "fire-red-asr2" to SherpaFamily.FireRedCtc,
    )
    fun familyOf(id: String): SherpaFamily? = families[id]
    val ids: Set<String> get() = families.keys
}

/**
 * Runs the sherpa-onnx models. Like [NativeSpeechEngine] one worker thread owns the recognizer, the model loads on first use and is dropped
 * after some idle minutes. Only one model is held at a time; a different model, or the same one for a different language, loads again.
 */
class SherpaSpeechEngine(private val context: Context, private val store: ModelStore, private val threads: () -> Int = { NativeSpeechEngine.performanceCores() }, private val provider: (String) -> String = store::providerFor) : SpeechEngine {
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
            val result = if (family in SherpaFiles.streaming) decodeOnline(pcm, seconds) else decodeOffline(pcm, seconds, family)
            // the GPU survived a load and a decode: put back what was stored before the crash marker
            pendingMark?.let { (id, before) -> store.setGpuCheck(id, before); pendingMark = null }
            result
        } catch (e: EngineException) {
            throw e
        } catch (e: UnsatisfiedLinkError) {
            throw EngineException("The speech engine could not be loaded on this phone.", e)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw EngineException("The speech engine failed: ${e.message}", e)
        } finally {
            restIdle()
        }
    }

    override suspend fun prepare(modelId: String, language: String?) {
        withContext(dispatcher) {
            idle?.cancel()
            try { SherpaModels.familyOf(modelId)?.let { load(modelId, it, language ?: "en") } } catch (_: Exception) { } catch (_: UnsatisfiedLinkError) { } finally { restIdle() }
        }
    }

    private fun restIdle() { idle = scope.launch { delay(NativeSpeechEngine.idleMs(store.hardware())); unloadNow() } }

    private fun decodeOffline(pcm: FloatArray, seconds: Double, family: SherpaFamily): TranscriptionResult {
        val rec = offline!!
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(pcm, 16000)
            rec.decode(stream)
            val r = rec.getResult(stream)
            val text = Stuck.cut(HanText.join(r.text.trim()).let { if (family == SherpaFamily.Whisper) Fillers.unlabel(it) else it })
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
            val text = Stuck.cut(HanText.join(rec.getResult(stream).text.trim()))
            return TranscriptionResult(text, text, null, emptyList(), seconds)
        } finally { stream.release() }
    }

    /** The model whose GPU start has not yet been survived, with the check result to restore once it has. */
    private var pendingMark: Pair<String, String?>? = null

    private fun load(modelId: String, family: SherpaFamily, language: String) {
        val lang = languageFor(modelId, family, language)
        val provider = provider(modelId)
        val key = "$modelId/$lang/$provider"
        if (loaded == key) return
        unloadNow()
        val dir = store.packDir(modelId)?.takeIf { store.isInstalled(modelId) } ?: throw EngineException("This speech model is not downloaded yet.")
        if (provider != "cpu") {
            // A driver that kills the process during the start or the first decode leaves this mark, so the GPU is not tried again.
            pendingMark = modelId to store.gpuCheck(modelId)
            store.setGpuCheck(modelId, ModelStore.GPU_CRASHED)
        }
        val files = SherpaFiles.of(family, store.filesOf(modelId)).mapValues { File(dir, it.value).absolutePath }
        if (family in SherpaFiles.streaming) online = OnlineRecognizer(null, onlineConfig(family, files, provider))
        else offline = OfflineRecognizer(null, offlineConfig(family, files, lang, provider))
        loaded = key
    }

    private fun feat() = FeatureConfig(sampleRate = 16000, featureDim = 80)

    private fun onlineConfig(family: SherpaFamily, f: Map<String, String>, provider: String): OnlineRecognizerConfig {
        val m = OnlineModelConfig(tokens = f.getValue("tokens"), numThreads = threads(), provider = provider)
        if (family == SherpaFamily.StreamingNemoCtc) m.neMoCtc = OnlineNeMoCtcModelConfig(model = f.getValue("model"))
        // the model's own metadata says which zipformer (or NeMo) it is
        else m.transducer = OnlineTransducerModelConfig(encoder = f.getValue("encoder"), decoder = f.getValue("decoder"), joiner = f.getValue("joiner"))
        return OnlineRecognizerConfig(featConfig = feat(), modelConfig = m, enableEndpoint = false)
    }

    private fun offlineConfig(family: SherpaFamily, f: Map<String, String>, lang: String, provider: String): OfflineRecognizerConfig {
        fun v(role: String) = f.getValue(role)
        fun dirOf(role: String) = File(v(role)).parent!!
        val m = OfflineModelConfig(tokens = f["tokens"] ?: "", numThreads = threads(), provider = provider)
        when (family) {
            // tailPaddings -1 is what makes Whisper return words (not an empty text) for Bengali in sherpa-onnx's own reports; English keeps the default.
            SherpaFamily.Whisper -> m.whisper = OfflineWhisperModelConfig(encoder = v("encoder"), decoder = v("decoder"), language = lang, tailPaddings = if (lang == "en") 1000 else -1)
            SherpaFamily.NemoTransducer -> { m.transducer = OfflineTransducerModelConfig(v("encoder"), v("decoder"), v("joiner")); m.modelType = "nemo_transducer" }
            SherpaFamily.Transducer -> m.transducer = OfflineTransducerModelConfig(v("encoder"), v("decoder"), v("joiner"))
            SherpaFamily.SenseVoice -> m.senseVoice = OfflineSenseVoiceModelConfig(model = v("model"), language = lang)
            SherpaFamily.Dolphin -> m.dolphin = OfflineDolphinModelConfig(model = v("model"))
            SherpaFamily.Omnilingual -> m.omnilingual = OfflineOmnilingualAsrCtcModelConfig(model = v("model"))
            SherpaFamily.Qwen3 -> m.qwen3Asr = OfflineQwen3AsrModelConfig(convFrontend = v("frontend"), encoder = v("encoder"), decoder = v("decoder"), tokenizer = dirOf("vocab"))
            SherpaFamily.NemoCtc -> m.nemo = OfflineNemoEncDecCtcModelConfig(model = v("model"))
            SherpaFamily.MoonshineV1 -> m.moonshine = OfflineMoonshineModelConfig(preprocessor = v("preprocessor"), encoder = v("encoder"), uncachedDecoder = v("uncached"), cachedDecoder = v("cached"))
            SherpaFamily.MoonshineV2 -> m.moonshine = OfflineMoonshineModelConfig(encoder = v("encoder"), mergedDecoder = v("merged"))
            SherpaFamily.Canary -> m.canary = OfflineCanaryModelConfig(encoder = v("encoder"), decoder = v("decoder"), srcLang = lang, tgtLang = lang)
            SherpaFamily.FunAsrNano -> m.funasrNano = OfflineFunAsrNanoModelConfig(encoderAdaptor = v("adaptor"), llm = v("llm"), embedding = v("embedding"), tokenizer = dirOf("vocab"))
            SherpaFamily.Paraformer -> m.paraformer = OfflineParaformerModelConfig(model = v("model"))
            SherpaFamily.ZipformerCtc -> m.zipformerCtc = OfflineZipformerCtcModelConfig(model = v("model"))
            SherpaFamily.WenetCtc -> m.wenetCtc = OfflineWenetCtcModelConfig(model = v("model"))
            SherpaFamily.MedAsr -> m.medasr = OfflineMedAsrCtcModelConfig(model = v("model"))
            SherpaFamily.FireRedCtc -> m.fireRedAsrCtc = OfflineFireRedAsrCtcModelConfig(model = v("model"))
            SherpaFamily.StreamingZipformer, SherpaFamily.StreamingNemoCtc, SherpaFamily.StreamingNemoTransducer -> error("streaming models use onlineConfig")
        }
        return OfflineRecognizerConfig(featConfig = feat(), modelConfig = m)
    }

    override fun unload() { scope.launch { unloadNow() } }

    /** Frees the model and the thread; for an engine made for one check. */
    suspend fun close() { withContext(dispatcher) { idle?.cancel(); unloadNow() }; dispatcher.close() }

    private fun unloadNow() { runCatching { offline?.release() }; runCatching { online?.release() }; offline = null; online = null; loaded = null }

    companion object {
        /** The language code a model is told: a one-language model its own, else the user's choice where the model has a language knob, "" (detect) for "auto". */
        internal fun languageFor(modelId: String, family: SherpaFamily, language: String): String {
            val info = ModelCatalog.find(modelId)
            val only = info?.takeIf { it.languageCount == 1 }?.langs
            return when (family) {
                SherpaFamily.Whisper, SherpaFamily.SenseVoice -> only ?: if (language == "auto") "" else language
                SherpaFamily.Canary -> language.takeIf { it in setOf("en", "es", "de", "fr") } ?: "en"
                else -> ""
            }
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
        return Fillers.drop(route(modelId).transcribe(pcm, modelId, language, partial), ModelCatalog.find(modelId)?.takeIf { it.languageCount == 1 }?.langs ?: language)
    }
    override suspend fun prepare(modelId: String, language: String?) { if (language != "bn" || ModelCatalog.find(modelId)?.runner == "sherpa") route(modelId).prepare(modelId, language) }
    override fun isDemo(modelId: String) = engineFor(modelId).isDemo(modelId)
    override fun unload() { kitten.unload(); sherpa.unload() }
}
