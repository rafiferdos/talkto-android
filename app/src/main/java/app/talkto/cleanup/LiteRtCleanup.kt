package app.talkto.cleanup

import android.content.Context
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupStyles
import app.talkto.speech.NativeSpeechEngine
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Cleanup on the phone with LiteRT-LM: the model file is loaded once, on the GPU when the phone allows it and the CPU otherwise, and stays warm for
 * two minutes after the last use. A GPU start that crashes the whole process (some vendor OpenCL drivers do) leaves a marker, so the next start
 * goes straight to the CPU and the GPU is not tried again until the user switches it on again.
 */
class LiteRtCleanup(private val context: Context, private val useGpu: () -> Boolean) : LocalCleanup {
    override val available: Boolean = true

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engine: Engine? = null
    private var loaded: String? = null
    private var idle: Job? = null
    private val prefs = context.getSharedPreferences("litert", Context.MODE_PRIVATE)

    /** Which backend the loaded model runs on ("GPU" or "CPU"), for the Settings screen; null when nothing is loaded. */
    @Volatile var backendName: String? = null
        private set

    override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? = mutex.withLock {
        idle?.cancel()
        try {
            withContext(Dispatchers.Default) {
                val e = ensureLoaded(modelFile)
                // About two output tokens per word is generous for a cleanup; the cap stops a model that rambles.
                val limit = outputBudget ?: (text.length / 2 + 96).coerceIn(128, 2048)
                // With a schema the engine constrains its answer to it; if this engine or model cannot, the same call is made without.
                fun ask(constrained: Boolean): String {
                    val conversation = e.createConversation(ConversationConfig(
                        systemInstruction = Contents.of(prompt),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1),
                        thinkingConfig = ThinkingConfig(enableThinking = false),
                        maxOutputToken = limit,
                        enableResponseFormat = constrained,
                    ))
                    try {
                        val message = CleanupStyles.userMessage(prompt, text)
                        return (if (constrained) conversation.sendMessage(message, responseFormat = ResponseFormat.json(jsonSchema!!)) else conversation.sendMessage(message)).toString()
                    } finally { conversation.close() }
                }
                if (jsonSchema == null) ask(false) else runCatching { ask(true) }.getOrNull()?.takeIf { it.isNotBlank() } ?: ask(false)
            }
        } finally {
            idle = scope.launch { delay(IDLE_MS); mutex.withLock { unloadNow() } }
        }
    }

    /** One question for a meeting: no cleanup wrapping, a fixed 4096-token window, and an exception (never a quiet null) when it fails. */
    suspend fun ask(modelFile: File, prompt: String, text: String, limit: Int): String = mutex.withLock {
        idle?.cancel()
        try {
            withContext(Dispatchers.Default) {
                ensureLoaded(modelFile, MEETING_TOKENS).createConversation(ConversationConfig(
                    systemInstruction = Contents.of(prompt), samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    thinkingConfig = ThinkingConfig(enableThinking = false), maxOutputToken = limit,
                )).use { c ->
                    synchronized(asking) { asking[0] = c }
                    val answer = runCatching { c.sendMessage(text).toString() }
                    val stopped = synchronized(asking) { val s = asking[0] == null; asking[0] = null; s }
                    if (stopped) throw app.talkto.meeting.AskStopped()
                    answer.getOrThrow()
                }
            }
        } finally {
            idle = scope.launch { delay(IDLE_MS); mutex.withLock { unloadNow() } }
        }
    }

    /** The meeting question being answered; null again once it was stopped. */
    private val asking = arrayOfNulls<com.google.ai.edge.litertlm.Conversation>(1)
    /** Stops the answer to a meeting question now: [ask] throws [AskStopped]. */
    fun stopAsking() { synchronized(asking) { asking[0]?.let { runCatching { it.cancelProcess() } }; asking[0] = null } }

    /** Gives the memory back now, before a speech model loads. */
    suspend fun unload() = mutex.withLock { idle?.cancel(); unloadNow() }

    private fun ensureLoaded(file: File, tokens: Int? = null): Engine {
        val path = file.absolutePath
        val key = if (tokens == null) path else "$path#$tokens"
        engine?.let { if (loaded == key) return it }
        unloadNow()
        val cache = context.cacheDir.path
        if (useGpu() && !prefs.getBoolean(CRASHED, false)) {
            prefs.edit().putBoolean(CRASHED, true).commit()   // cleared below; if the process dies inside the GPU start it stays set
            val gpu = runCatching { Engine(EngineConfig(modelPath = path, backend = Backend.GPU(), maxNumTokens = tokens, cacheDir = cache)).also { it.initialize() } }
            prefs.edit().putBoolean(CRASHED, false).commit()
            gpu.getOrNull()?.let { engine = it; loaded = key; backendName = "GPU"; return it }
        }
        val cpu = Engine(EngineConfig(modelPath = path, backend = Backend.CPU(threadCount = NativeSpeechEngine.performanceCores()), maxNumTokens = tokens, cacheDir = cache))
        cpu.initialize()
        engine = cpu; loaded = key; backendName = "CPU"
        return cpu
    }

    private fun unloadNow() { runCatching { engine?.close() }; engine = null; loaded = null; backendName = null }

    /** Forgets that a GPU start once crashed (the user switched the GPU switch on again). */
    fun retryGpu() { prefs.edit().putBoolean(CRASHED, false).apply() }

    val gpuBlocked: Boolean get() = prefs.getBoolean(CRASHED, false)

    private companion object {
        const val IDLE_MS = 2 * 60 * 1000L
        const val MEETING_TOKENS = 4096
        const val CRASHED = "gpu_start_crashed"
    }
}
