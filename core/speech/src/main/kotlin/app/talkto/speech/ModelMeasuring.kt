package app.talkto.speech

import android.content.Context
import android.os.SystemClock
import app.talkto.model.ErrorRate
import app.talkto.model.Gain
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelInfo
import app.talkto.model.ModelMeasure
import app.talkto.model.Wav
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.LocalDate
import kotlin.math.max

/** A bundled benchmark clip and the words spoken in it (FLEURS test split, CC-BY-4.0, see assets/bench/LICENSE.txt). */
class BenchClip(val pcm: FloatArray, val reference: String)

/**
 * "Benchmark on this phone": runs the bundled clips through a downloaded model and records word or character error, how many times faster than real time it runs,
 * how much memory the app grew by, and which backend did it. It also runs the GPU self-check: a sherpa model uses the GPU path only after it gave the same words
 * as the CPU here.
 */
class ModelMeasuring(private val context: Context, private val store: ModelStore, private val engine: SpeechEngine) {
    private val mutex = Mutex()   // one benchmark at a time: they share the forced backend

    private fun clips(language: String): List<BenchClip> {
        val refs = context.assets.open("bench/refs.tsv").bufferedReader().readLines().map { it.split('\t') }
        return refs.filter { it[0].startsWith("$language-") }.map { (name, text) -> BenchClip(loud(Wav.parse(context.assets.open("bench/$name").use { it.readBytes() }).samples), text) }
    }

    /** The boost every recording gets before the model hears it ([Gain]). */
    private fun loud(s: FloatArray): FloatArray { val g = Gain.of(s); return FloatArray(s.size) { (s[it] * g).coerceIn(-1f, 1f) } }

    private fun languagesOf(m: ModelInfo) = listOfNotNull("en".takeIf { m.english }, "bn".takeIf { m.bangla })

    /** Null when the model is not downloaded or is answered by a pretend engine (nothing real to measure). */
    suspend fun measure(id: String): ModelMeasure? = mutex.withLock {
        val info = ModelCatalog.find(id) ?: return null
        if (!store.isInstalled(id) || engine.isDemo(id)) return null
        if (store.gpuCheck(id).let { it == null || it == ModelStore.GPU_WORDS || it == ModelStore.GPU_SLOWER }) checkGpuLocked(info)
        try {
            val languages = languagesOf(info).ifEmpty { listOf("en") }
            engine.unload(); delay(400); System.gc()
            val before = rssKb()
            var seconds = 0.0; var audio = 0.0; var peak = 0L
            var wer: Double? = null; var cer: Double? = null
            for (language in languages) {
                val clips = clips(language)
                engine.transcribe(clips[0].pcm, id, language)   // loads the model; not timed
                val errors = clips.map { c ->
                    val t = SystemClock.elapsedRealtimeNanos()
                    val text = engine.transcribe(c.pcm, id, language).text
                    seconds += (SystemClock.elapsedRealtimeNanos() - t) / 1e9
                    audio += c.pcm.size / 16000.0
                    if (language == "bn") ErrorRate.cer(c.reference, text) else ErrorRate.wer(c.reference, text)
                }
                peak = max(peak, rssKb() - before)
                // a model that hears neither language is still timed, but its "errors" on English would mean nothing
                if (language == "bn") cer = errors.average() else if (info.english) wer = errors.average()
            }
            val m = ModelMeasure(
                rtfx = round(audio / seconds), peakMb = max(1, (peak / 1024).toInt()), wer = wer?.let(::round), cer = cer?.let(::round),
                backend = if (info.runner == "sherpa" || NativeSpeechEngine.vulkanLoaded) store.providerFor(id) else "cpu",
                appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "", date = LocalDate.now().toString(),
            )
            store.saveMeasure(id, m)
            m
        } finally { engine.unload() }
    }

    /** Runs the check for a sherpa model that has none yet (after a download). Kitten has no GPU build. */
    suspend fun checkGpu(id: String) = mutex.withLock {
        val info = ModelCatalog.find(id) ?: return@withLock
        if (store.isInstalled(id) && store.gpuCheck(id) == null && !engine.isDemo(id)) checkGpuLocked(info)
    }

    private suspend fun checkGpuLocked(info: ModelInfo) {
        if (store.speechBackend == "cpu") return
        val kitten = info.runner != "sherpa"
        // Kitten's GPU build must be the first libkasr this process loads: when the plain one is in already, the check waits for a restart.
        if (kitten && !NativeSpeechEngine.loadVulkan()) return
        val language = languagesOf(info).firstOrNull() ?: "en"
        val clip = clips(language).first()
        // Engines of their own with the backend fixed: a dictation running meanwhile keeps the backend it was promised.
        suspend fun run(provider: String): Pair<String, Double> {
            val probe: SpeechEngine = if (kitten) NativeSpeechEngine(context, store, { provider }) else SherpaSpeechEngine(context, store, provider = { provider })
            try {
                probe.transcribe(clip.pcm, info.id, language)
                val t = SystemClock.elapsedRealtimeNanos()
                val text = probe.transcribe(clip.pcm, info.id, language).text
                return text to (SystemClock.elapsedRealtimeNanos() - t) / 1e9
            } finally { (probe as? NativeSpeechEngine)?.close(); (probe as? SherpaSpeechEngine)?.close() }
        }
        engine.unload()
        try {
            val cpu = run("cpu")
            val result = try {
                val gpu = run("nnapi")
                val differ = if (cpu.first.isBlank()) (if (gpu.first.isBlank()) 0.0 else 100.0) else ErrorRate.wer(cpu.first, gpu.first)
                if (differ > 2.0) ModelStore.GPU_WORDS else if (gpu.second > cpu.second * 1.1) ModelStore.GPU_SLOWER else ModelStore.GPU_OK
            } catch (e: CancellationException) { throw e } catch (e: Exception) { ModelStore.GPU_FAILED }
            store.setGpuCheck(info.id, result)
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            // the model does not even run on the CPU: there is nothing to compare, and the benchmark reports it
        }
    }

    private fun round(v: Double) = Math.round(v * 100) / 100.0

    private fun rssKb(): Long = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmRSS") }?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
}
