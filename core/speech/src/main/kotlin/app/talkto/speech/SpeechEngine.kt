package app.talkto.speech

import android.content.Context
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.EngineException
import app.talkto.model.TranscriptionParser
import app.talkto.model.TranscriptionResult
import com.kittenml.multimodal.Engine
import com.kittenml.multimodal.Model
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.delay as kdelay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

interface SpeechEngine {
    /**
     * Transcribes mono 16 kHz audio with the named engine model. Blocks a worker, never the caller's thread.
     * [partial] marks a look at a sentence still being spoken (the live page); the answer is discarded or replaced later.
     */
    suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean = false): TranscriptionResult
    fun unload()

    /** Loads the model so that the first words do not wait for it. Fails silently: [transcribe] says what is wrong. */
    suspend fun prepare(modelId: String, language: String?) = Unit

    /** True when [modelId] is answered by a pretend engine (no model, no microphone needed): the emulator and tests. */
    fun isDemo(modelId: String): Boolean = false
}

/**
 * The real engine over JNI. One worker thread owns the engine (calls cannot be cancelled and closing during a call is unsafe);
 * the model loads on first use (or earlier, [prepare]) and is dropped after some idle minutes ([idleMs]) or when the system trims memory.
 */
class NativeSpeechEngine(private val context: Context, private val store: ModelStore, private val provider: (String) -> String = store::providerFor) : SpeechEngine {
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "talkto-speech") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var engine: Engine? = null
    private var model: Model? = null
    private var loaded: String? = null
    private var idle: Job? = null
    /** The model whose GPU start has not yet been survived, with the check result to restore once it has. */
    private var pendingMark: Pair<String, String?>? = null

    override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult = withContext(dispatcher) {
        idle?.cancel()
        try {
            val m = ensureLoaded(modelId)
            val seconds = pcm.size / 16000.0
            // Kitten takes 60 s per call; longer clips are chunked by the engine.
            val control = if (seconds > 55) """{"max_chunk_sec":30}""" else null
            val json = m.transcribe(pcm, 16000, languageFor(language), null, Model.Timestamps.DEFAULT, control)
            pendingMark?.let { (id, before) -> store.setGpuCheck(id, before); pendingMark = null }   // the GPU survived a load and a decode
            TranscriptionParser.parse(json, seconds)
        } catch (e: UnsatisfiedLinkError) {
            throw EngineException("The speech engine could not be loaded on this phone.", e)
        } catch (e: com.kittenml.multimodal.MultimodalException) {
            throw EngineException("The speech engine failed: ${e.message}", e)
        } finally {
            restIdle()
        }
    }

    override suspend fun prepare(modelId: String, language: String?) { withContext(dispatcher) { idle?.cancel(); try { ensureLoaded(modelId) } catch (_: Exception) { } catch (_: UnsatisfiedLinkError) { } finally { restIdle() } } }

    private fun restIdle() { idle = scope.launch { kdelay(idleMs(store.hardware())); unloadNow() } }

    private fun ensureLoaded(modelId: String): Model {
        val wanted = provider(modelId) != "cpu"
        if (model != null && loaded == "$modelId/$wanted") return model!!
        unloadNow()
        val pack = store.packDir(modelId)?.takeIf { store.isInstalled(modelId) } ?: throw EngineException("This speech model is not downloaded yet.")
        val lanes = File(context.filesDir, "lanes.json")   // without the registry file every load fails with "no active backend"
        context.assets.open("multimodal/lanes.json").use { i -> lanes.outputStream().use { o -> i.copyTo(o) } }
        val gpu = wanted && loadVulkan()
        if (gpu) {
            // A driver that kills the process leaves this mark, so the GPU is not tried again. Only when the GPU is really about to be used.
            pendingMark = modelId to store.gpuCheck(modelId)
            store.setGpuCheck(modelId, ModelStore.GPU_CRASHED)
        }
        if (!gpu) synchronized(Companion) { if (library == null) library = "cpu" }   // Engine loads the plain libkasr now, for good
        // the patched JNI reads the cpuset "vulkan" as: use the Vulkan device
        val e = Engine(0, if (gpu) "vulkan" else null, lanes.absolutePath)
        val m = try { e.load(modelId, pack.absolutePath, "default", """{"runtime":"native","threads":${performanceCores()}}""") } catch (t: Throwable) { runCatching { e.close() }; throw t }
        engine = e; model = m; loaded = "$modelId/$wanted"
        return m
    }

    override fun unload() { scope.launch { unloadNow() } }

    /** Frees the model and the thread; for an engine made for one check. */
    suspend fun close() { withContext(dispatcher) { idle?.cancel(); unloadNow() }; dispatcher.close() }

    private fun unloadNow() { runCatching { engine?.close() }; engine = null; model = null; loaded = null }

    companion object {
        /** How long an unused model stays in memory: half an hour while the phone has 3 GB to spare beside it, else five minutes. */
        internal fun idleMs(hw: app.talkto.model.HardwareProfile): Long = (if (hw.availMb >= 3_000) 30 else 5) * 60_000L

        /** The engine knows no "auto" and answers an error; an empty language is how it is asked to find the language itself. */
        internal fun languageFor(language: String?): String = when (language) { null -> "en"; "auto" -> ""; else -> language }

        /** Which libkasr this process holds: "cpu" or "vulkan"; a process can only ever have one. */
        private var library: String? = null

        /** True once this process runs the Vulkan build (which also runs on the CPU). */
        val vulkanLoaded: Boolean get() = library == "vulkan"

        /** libkasr_vk has the SONAME libkasr.so: loaded first, libmultimodal links to it. False when the plain one is already in. */
        fun loadVulkan(): Boolean = synchronized(Companion) {
            if (library == null && android.os.Build.VERSION.SDK_INT >= 29 && supported() && runCatching { System.loadLibrary("kasr_vk") }.isSuccess) library = "vulkan"
            library == "vulkan"
        }

        /** ggml here is built for ARMv8.2 dot-product and FP16; without them the library would die with SIGILL, so it is never loaded. */
        fun supported(): Boolean {
            if (android.os.Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") return false
            val f = runCatching { File("/proc/cpuinfo").readLines().firstOrNull { it.startsWith("Features") } }.getOrNull() ?: return false
            return "asimddp" in f && "asimdhp" in f
        }

        /** CPUs whose capacity is at least half the largest (the engine CLI's rule): the fast cores, not the whole chip. */
        fun performanceCores(): Int {
            val n = Runtime.getRuntime().availableProcessors()
            val caps = (0 until n).mapNotNull { runCatching { File("/sys/devices/system/cpu/cpu$it/cpu_capacity").readText().trim().toInt() }.getOrNull() }
            return if (caps.isEmpty()) maxOf(1, n / 2) else caps.count { it * 2 >= caps.max() }
        }
    }
}

/**
 * For the emulator and tests: no model, no native code. Without a [script] it returns one fixed annotated sentence after a
 * short pause. With a script (annotated sentences) each final call returns the next sentence; a partial call returns the first
 * words of the sentence that comes next, so the live page can be shown and tested without a speech model.
 */
class FakeSpeechEngine(
    private val text: String = "Please remind me to send the report to Sarah.",
    private val script: List<String>? = null,
    private val pauseMs: Long = 400,
) : SpeechEngine {
    private var next = 0

    override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
        delay(pauseMs)
        if (script.isNullOrEmpty()) {
            val enrich = "Please remind me to send the report to [Pause_medium] [Calm]Sarah.[/Calm] [Accent='american-english']"
            return TranscriptionParser.parse("""{"text":"$text","segments":[{"enrich_text":"$enrich"}]}""", pcm.size / 16000.0)
        }
        val enrich = script[next % script.size]
        if (!partial) next++
        val parsed = AnnotatedTranscript.parse(enrich)
        val plain = parsed.plainText()
        val tags = parsed.tokens.flatMap { listOfNotNull(it.emotion, it.delivery) }.distinct()
        val seconds = pcm.size / 16000.0
        return if (partial) TranscriptionResult(plain.split(' ').take(3).joinToString(" "), plain, null, emptyList(), seconds)
        else TranscriptionResult(plain, enrich, parsed.accent, tags, seconds)
    }

    override fun unload() = Unit

    override fun isDemo(modelId: String) = true

    companion object {
        /** What the demo engine "hears", one sentence per spoken phrase, with the tones Kitten would mark. */
        val DEMO_SCRIPT = listOf(
            "Okay so I just got the news [Pause_medium] [Excitement]we actually won the contract![/Excitement]",
            "[Angry]But the delivery date is completely wrong and nobody told me[/Angry]",
            "[Laughing]honestly that is just completely hilarious[/Laughing] [Pause_medium] I could not believe it",
            "[Sad]I really thought we had more time[/Sad]",
            "[Calm]Anyway, let us fix it tomorrow morning and move on.[/Calm]",
        )
    }
}
