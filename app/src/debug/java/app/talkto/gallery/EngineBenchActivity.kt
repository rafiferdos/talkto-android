package app.talkto.gallery

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import app.talkto.model.Wav
import app.talkto.model.hear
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
 * clip (tts-10s | tts-60s), runs (default 2), measure (also run the app's Benchmark and its GPU self-check). Result: logcat tag Bench and files/bench-<model>.json.
 * Exported on purpose so adb can start it; debug builds only.
 */
class EngineBenchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val view = TextView(this).apply { setPadding(48, 96, 48, 48); textSize = 16f; text = "bench starting" }
        setContentView(view)
        val cleanupId = intent.getStringExtra("cleanup")
        if (cleanupId != null) { benchCleanup(view, cleanupId, intent.getStringExtra("tb64")?.let { String(android.util.Base64.decode(it, android.util.Base64.DEFAULT), Charsets.UTF_8) } ?: intent.getStringExtra("text"), intent.getStringExtra("lang") ?: "en", intent.getBooleanExtra("gpu", true)); return }
        intent.getStringExtra("noise")?.let { benchNoise(view, it, intent.getStringExtra("model"), intent.getStringExtra("lang") ?: "en"); return }
        val model = intent.getStringExtra("model") ?: "kitten-asr-small-enhanced"
        val clip = intent.getStringExtra("clip") ?: "tts-10s"
        val runs = intent.getIntExtra("runs", 2)
        CoroutineScope(Dispatchers.Default).launch {
            fun say(s: String) { Log.i("Bench", s); runOnUiThread { view.append("\n$s") } }
            try {
                val store = ModelStore(applicationContext)
                if (!store.isInstalled(model)) {
                    say("downloading $model")
                    var last = -1
                    store.download(model).collect { p -> val pct = if (p.total > 0) (p.done * 100 / p.total).toInt() else 0; if (pct / 10 != last / 10) { last = pct; say("  $pct % ${p.file}") } }
                }
                val pcm = Wav.parse(assets.open("fixtures/$clip.wav").readBytes()).samples
                val engine: app.talkto.speech.SpeechEngine =
                    if (app.talkto.model.ModelCatalog.find(model)?.runner == "sherpa") app.talkto.speech.SherpaSpeechEngine(applicationContext, store) else NativeSpeechEngine(applicationContext, store)
                val language = intent.getStringExtra("lang") ?: "en"
                val times = ArrayList<Long>()
                var text = ""; var tone = ""
                repeat(runs + 1) { i ->
                    val t = System.nanoTime()
                    val r = engine.transcribe(pcm, model, language)
                    val ms = (System.nanoTime() - t) / 1_000_000
                    times += ms; text = r.text; tone = r.toString().take(300)
                    say("run $i (${if (i == 0) "cold, includes load" else "warm"}): $ms ms, hwm ${hwmKb()} kB")
                }
                val json = JSONObject().put("model", model).put("clip", clip).put("audio_s", pcm.size / 16000.0)
                    .put("cold_ms", times.first()).put("warm_ms", times.drop(1)).put("hwm_kb", hwmKb()).put("text", text).put("raw", tone)
                File(filesDir, "bench-$model-$clip.json").writeText(json.toString(2))
                say("RESULT $json")
                if (intent.getBooleanExtra("measure", false)) {
                    val m = app.talkto.speech.ModelMeasuring(applicationContext, store, engine).measure(model)
                    say("MEASURE $m gpu=${store.gpuCheck(model)} provider=${store.providerFor(model)}")
                }
                say("DONE")
            } catch (e: Throwable) { say("FAILED ${e::class.simpleName}: ${e.message}") }
        }
    }

    /** Debug: runs a cleanup model (LiteRT-LM) over a sentence: extras cleanup (id such as qwen3:0.6b), text, lang, gpu. Result in logcat tag Bench. */
    private fun benchCleanup(view: TextView, id: String, text: String?, lang: String, gpu: Boolean) {
        CoroutineScope(Dispatchers.Default).launch {
            fun say(s: String) { Log.i("Bench", s); runOnUiThread { view.append("\n$s") } }
            try {
                val m = app.talkto.model.CleanupModels.find(id) ?: run { say("FAILED unknown cleanup model $id"); return@launch }
                val store = ModelStore(applicationContext)
                val pack = app.talkto.speech.CleanupPacks.idOf(m)
                if (!store.isInstalled(pack)) {
                    say("downloading $id")
                    var last = -1
                    store.download(pack).collect { p -> val pct = if (p.total > 0) (p.done * 100 / p.total).toInt() else 0; if (pct / 10 != last / 10) { last = pct; say("  $pct %") } }
                }
                val file = File(store.packDir(pack)!!, m.file)
                val engine = app.talkto.cleanup.LiteRtCleanup(applicationContext) { gpu }
                val sample = text ?: "um so i think we should uh meet on tuesday at three and bring the the budget numbers"
                val prompt = app.talkto.model.CleanupStyles.prompt(app.talkto.model.CleanupStyle.Polish, "", app.talkto.model.CleanupStyles.Context(listOf("Sarah Ahmed", "Dhaka"), lang, null))
                repeat(3) { i ->
                    val t = System.nanoTime()
                    val reply = engine.run(m, file, prompt, sample)
                    val ms = (System.nanoTime() - t) / 1_000_000
                    say("run $i on ${engine.backendName}: $ms ms, hwm ${hwmKb()} kB")
                    say("  in : $sample")
                    say("  out: ${reply?.let { app.talkto.model.CleanupGuard.tidy(it) }}")
                }
                say("DONE")
            } catch (e: Throwable) { say("FAILED ${e::class.simpleName}: ${e.message}") }
        }
    }

    /**
     * Debug: every WAV in the app's external files folder [dir] through the voice gate, and with [model] also through that model, as it is and behind the gate.
     * One line per file in <dir>.json there: the highest score, and what was written. See docs/results/noise-eval.md.
     */
    private fun benchNoise(view: TextView, dir: String, model: String?, lang: String) {
        CoroutineScope(Dispatchers.Default).launch {
            fun say(s: String) { Log.i("Bench", s); runOnUiThread { view.append("\n$s") } }
            try {
                val store = ModelStore(applicationContext); val sounds = app.talkto.speech.SoundTagger(applicationContext)
                val engine = app.talkto.speech.RoutingSpeechEngine(NativeSpeechEngine(applicationContext, store), app.talkto.speech.SherpaSpeechEngine(applicationContext, store))
                val out = JSONObject(); var ms = 0L; var audio = 0L
                val files = File(getExternalFilesDir(null), dir).listFiles { f -> f.extension == "wav" }!!.sorted()
                sounds.gate().best(ByteArray(64000) { (it % 7).toByte() })   // loads the recogniser
                for ((n, f) in files.withIndex()) {
                    val pcm = f.readBytes().let { it.copyOfRange(Wav.HEADER_SIZE, it.size - it.size % 2) }
                    val gate = sounds.gate(); val t = System.nanoTime()
                    val best = gate.best(pcm)
                    ms += (System.nanoTime() - t) / 1_000_000; audio += Wav.durationMs(pcm.size)
                    val row = JSONObject().put("best", best.toDouble())
                    if (model != null) {
                        suspend fun hear(g: app.talkto.model.VoiceGate?) = g.hear(pcm) { engine.transcribe(it, model, lang) }?.text.orEmpty()
                        row.put("plain", hear(null)).put("gated", hear(gate))
                    }
                    out.put(f.name, row)
                    if (n % 25 == 0) say("$n of ${files.size}")
                }
                File(getExternalFilesDir(null), "$dir.json").writeText(out.toString(1))
                say("NOISE ${files.size} files, ${audio / 1000} s of sound judged in $ms ms")
                say("DONE")
            } catch (e: Throwable) { say("FAILED ${e::class.simpleName}: ${e.message}") }
        }
    }

    private fun hwmKb(): Long = File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmHWM") }?.filter { it.isDigit() }?.toLong() ?: -1
}
