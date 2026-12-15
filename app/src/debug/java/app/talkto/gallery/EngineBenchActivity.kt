package app.talkto.gallery

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import app.talkto.model.Wav
import app.talkto.speech.ModelStore
import app.talkto.speech.NativeSpeechEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Debug only: times the real engine on a fixture clip inside a visible app (OriginOS freezes background test processes,
 * so the instrumented spike cannot run on the X200). Extras: model (engine id, default kitten-asr-small-enhanced),
 * clip (tts-10s | tts-60s), runs (default 2). Result: logcat tag Bench and files/bench-<model>.json.
 * Exported on purpose so adb can start it; debug builds only.
 */
class EngineBenchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val view = TextView(this).apply { setPadding(48, 96, 48, 48); textSize = 16f; text = "bench starting" }
        setContentView(view)
        val model = intent.getStringExtra("model") ?: "kitten-asr-small-enhanced"
        val clip = intent.getStringExtra("clip") ?: "tts-10s"
        val runs = intent.getIntExtra("runs", 2)
        CoroutineScope(Dispatchers.Default).launch {
            fun say(s: String) { Log.i("Bench", s); runOnUiThread { view.append("\n$s") } }
            try {
                val store = ModelStore(applicationContext)
                if (!store.isInstalled(model)) { say("MISSING pack for $model"); return@launch }
                val pcm = Wav.parse(assets.open("fixtures/$clip.wav").readBytes()).samples
                val engine = NativeSpeechEngine(applicationContext, store)
                val times = ArrayList<Long>()
                var text = ""; var tone = ""
                repeat(runs + 1) { i ->
                    val t = System.nanoTime()
                    val r = engine.transcribe(pcm, model, "en")
                    val ms = (System.nanoTime() - t) / 1_000_000
                    times += ms; text = r.text; tone = r.toString().take(300)
                    say("run $i (${if (i == 0) "cold, includes load" else "warm"}): $ms ms, hwm ${hwmKb()} kB")
                }
                val json = JSONObject().put("model", model).put("clip", clip).put("audio_s", pcm.size / 16000.0)
                    .put("cold_ms", times.first()).put("warm_ms", times.drop(1)).put("hwm_kb", hwmKb()).put("text", text).put("raw", tone)
                File(filesDir, "bench-$model-$clip.json").writeText(json.toString(2))
                say("RESULT $json")
                say("DONE")
            } catch (e: Throwable) { say("FAILED ${e::class.simpleName}: ${e.message}") }
        }
    }

    private fun hwmKb(): Long = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmHWM") }?.filter { it.isDigit() }?.toLong() ?: -1
}
