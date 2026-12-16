package app.talkto.speech

import android.content.Context
import android.os.SystemClock
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelMeasure
import app.talkto.model.Wav
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.max

/**
 * "Measure on this phone": runs a ten-second test clip through a downloaded model and records how many times faster than real time it
 * runs and how much memory the app grew by while the model was loaded. These replace the PC reference numbers on the Models page.
 * The clip is a synthesised sentence bundled in the app (it is not a model); the text is not scored, only the speed and memory.
 */
class ModelMeasuring(private val context: Context, private val store: ModelStore, private val engine: SpeechEngine) {
    private fun clip(): FloatArray = Wav.parse(context.assets.open("bench/tts-10s.wav").use { it.readBytes() }).samples

    /** Null when the model is not downloaded or is answered by a pretend engine (nothing real to measure). */
    suspend fun measure(id: String): ModelMeasure? {
        val info = ModelCatalog.find(id) ?: return null
        if (!store.isInstalled(id) || engine.isDemo(id)) return null
        val pcm = clip()
        val language = if (info.bangla && !info.english) "bn" else "en"
        engine.unload(); delay(400); System.gc()
        val before = rssKb()
        engine.transcribe(pcm, id, language)   // loads the model; not timed
        val loaded = rssKb()
        val seconds = (1..2).map {
            val t = SystemClock.elapsedRealtimeNanos()
            engine.transcribe(pcm, id, language)
            (SystemClock.elapsedRealtimeNanos() - t) / 1e9
        }
        val grown = max(loaded, rssKb()) - before
        engine.unload()
        val m = ModelMeasure(rtfx = Math.round(pcm.size / 16000.0 / seconds.average() * 100) / 100.0, peakMb = max(1, (grown / 1024).toInt()))
        store.saveMeasure(id, m)
        return m
    }

    private fun rssKb(): Long = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmRSS") }?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
}
