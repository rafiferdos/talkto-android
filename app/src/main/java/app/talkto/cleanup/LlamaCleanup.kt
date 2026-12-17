package app.talkto.cleanup

import android.content.Context
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupStyles
import app.talkto.speech.NativeSpeechEngine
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

private val LOADED = runCatching { System.loadLibrary("llama_jni") }.isSuccess

/**
 * Cleanup with llama.cpp on CPU, for GGUF models (the mixture-of-experts ones and a dense comparison). One model is loaded at a time, mmapped,
 * and stays warm for two minutes. A load that dies inside the process leaves a per-model marker, so that model is not tried again until the app's data is cleared.
 * shortcut: no Vulkan and no screen to clear the marker; upgrade when the GPU build lands.
 */
class LlamaCleanup(private val context: Context, private val threads: () -> Int) : LocalCleanup {
    override val available: Boolean = LOADED

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var handle = 0L
    private var loaded: String? = null
    private var idle: Job? = null
    private val prefs = context.getSharedPreferences("llama", Context.MODE_PRIVATE)
    private val grammar: String by lazy { context.assets.open("cleanup/json.gbnf").bufferedReader().use { it.readText() } }

    override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? = mutex.withLock {
        check(available) { "llama.cpp is not in this build" }
        idle?.cancel()
        try {
            withContext(Dispatchers.Default) {
                val h = ensureLoaded(modelFile)
                val limit = outputBudget ?: (text.length / 2 + 96).coerceIn(128, 2048)
                val message = CleanupStyles.userMessage(prompt, text)
                // Any JSON is constrained here; the task reader checks the operations itself. A grammar the engine refuses retries without one.
                if (jsonSchema == null) nativeRun(h, prompt, message, limit, "")
                else nativeRun(h, prompt, message, limit, grammar) ?: nativeRun(h, prompt, message, limit, "")
            }
        } finally {
            idle = scope.launch { delay(IDLE_MS); mutex.withLock { unloadNow() } }
        }
    }

    private fun ensureLoaded(file: File): Long {
        val key = file.absolutePath
        if (handle != 0L && loaded == key) return handle
        unloadNow()
        val marker = "crashed_" + file.name
        check(!prefs.getBoolean(marker, false)) { "this model stopped the app before and is not tried again" }
        prefs.edit().putBoolean(marker, true).commit()
        val h = nativeLoad(key, threads(), N_CTX)
        prefs.edit().putBoolean(marker, false).commit()
        check(h != 0L) { "the model file did not load" }
        handle = h
        loaded = key
        return h
    }

    private fun unloadNow() {
        if (handle != 0L) nativeFree(handle)
        handle = 0L
        loaded = null
    }

    private external fun nativeLoad(path: String, threads: Int, nCtx: Int): Long
    private external fun nativeRun(handle: Long, system: String, user: String, maxTokens: Int, grammar: String): String?
    private external fun nativeFree(handle: Long)

    private companion object {
        const val N_CTX = 4096
        const val IDLE_MS = 2 * 60 * 1000L
    }
}

/** Sends each model to the runner it was built for. */
class RoutingLocalCleanup(val lite: LiteRtCleanup, private val llama: LlamaCleanup) : LocalCleanup {
    override val available: Boolean get() = lite.available

    override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String? =
        if (model.runner == "llama") llama.run(model, modelFile, prompt, text, outputBudget, jsonSchema)
        else lite.run(model, modelFile, prompt, text, outputBudget, jsonSchema)
}
