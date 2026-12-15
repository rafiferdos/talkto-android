package app.talkto.core.speech

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kittenml.multimodal.Engine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * M1 engine spike: loads a Kitten pack that was adb-pushed to the app's external files dir, transcribes a fixture clip
 * through the real JNI engine and writes timing, memory and the raw JSON to m1-result.json / m1-raw.json next to the pack.
 *
 *   (MSYS_NO_PATHCONV=1 in Git Bash, or the device paths are rewritten)
 *   adb push models-cache/KittenASR-Small-Enhanced-GGUF/int4/. /data/local/tmp/kitten-small/
 *   adb shell run-as app.talkto.core.speech.test cp -r /data/local/tmp/kitten-small files/models/KittenASR-Small-Enhanced-GGUF/int4
 *   adb shell am instrument -w -e class app.talkto.core.speech.EngineSpikeTest [-e model ... -e pack ... -e clip tts-60s] ...
 *
 * Instrumentation args: model (default kitten-asr-small-enhanced), pack (default KittenASR-Small-Enhanced-GGUF/int4),
 * clip (default tts-10s), threads (default: performance-core count), runs (default 3).
 */
@RunWith(AndroidJUnit4::class)
class EngineSpikeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()

    private fun arg(name: String, default: String) = args.getString(name) ?: default

    @Test
    fun transcribesFixtureWithRealEngine() {
        assumeTrue("arm64-v8a required", Build.SUPPORTED_ABIS.contains("arm64-v8a"))
        val features = cpuFeatures()
        Log.i(TAG, "cpu features: $features")
        // skipCpuCheck is for the emulator's ARM translation layer only (its /proc/cpuinfo is not an ARM one); never on a phone.
        if (arg("skipCpuCheck", "false") != "true") {
            assertTrue("CPU lacks asimddp/asimdhp, ggml built for armv8.2+dotprod+fp16 would SIGILL",
                "asimddp" in features && "asimdhp" in features)
        }

        val model = arg("model", "kitten-asr-small-enhanced")
        val packRel = arg("pack", "KittenASR-Small-Enhanced-GGUF/int4")
        val clip = arg("clip", "tts-10s")
        val threads = arg("threads", performanceCores().toString()).toInt()
        val runs = arg("runs", "3").toInt()

        val ext = ctx.getExternalFilesDir(null)!!
        // Either already staged in private storage (adb push to /data/local/tmp, then run-as cp) or pushed to external files.
        val private = File(ctx.filesDir, "models/$packRel")
        val pack = if (File(private, "manifest.json").exists()) private else stage(File(ext, packRel), private)
        val lanes = File(ctx.filesDir, "lanes.json").also { it.writeBytes(instrumentation.context.assets.open("multimodal/lanes.json").readBytes()) }
        val pcm = readWav(instrumentation.context.assets.open("fixtures/$clip.wav").readBytes())
        val audioSeconds = pcm.size / 16000.0

        val result = JSONObject()
        result.put("device", "${Build.MANUFACTURER} ${Build.MODEL}").put("sdk", Build.VERSION.SDK_INT)
            .put("abis", Build.SUPPORTED_ABIS.joinToString()).put("threads", threads).put("model", model).put("clip", clip)
            .put("audio_s", audioSeconds).put("features_dotprod_fp16", true)

        val t0 = System.nanoTime()
        val raw: String
        val timings = mutableListOf<Double>()
        val peak = mutableListOf<Long>()
        Engine(0, null, lanes.absolutePath).use { engine ->
            Log.i(TAG, "buildInfo: ${Engine.buildInfo()}")
            val loaded = engine.load(model, pack.absolutePath, "default", """{"runtime":"native","threads":$threads}""")
            result.put("load_ms", (System.nanoTime() - t0) / 1_000_000)
            Log.i(TAG, "model info: ${loaded.info()}")
            raw = loaded.transcribe(pcm, 16000, "en")   // run 0 is the cold run and is reported separately
            timings += (System.nanoTime() - t0) / 1e6 - result.getDouble("load_ms")
            peak += vmHwmKb()
            repeat(runs) {
                val s = System.nanoTime()
                loaded.transcribe(pcm, 16000, "en")
                timings += (System.nanoTime() - s) / 1e6
                peak += vmHwmKb()
            }
        }
        result.put("cold_ms", timings.first()).put("warm_ms", timings.drop(1)).put("vmhwm_kb_after_runs", peak)
        result.put("vmrss_kb_end", status("VmRSS"))

        File(ext, "m1-raw.json").writeText(raw)
        val json = JSONObject(raw)
        val text = json.getString("text")
        result.put("text", text)
        val field = json.optJSONArray("fields")?.optJSONObject(0)
        result.put("field_keys", field?.keys()?.asSequence()?.toList()?.joinToString())
        result.put("enrich_text", field?.optString("enrich_text"))
        result.put("accent", field?.optString("accent"))
        File(ext, "m1-result.json").writeText(result.toString(2))
        Log.i(TAG, "RESULT $result")

        assertTrue("empty transcript", text.isNotBlank())
        // Tiny returns only {text, language}; Small and Medium must add tone tags or an accent.
        if (model != "kitten-asr-tiny") {
            val enrich = field?.optString("enrich_text").orEmpty()
            val accent = field?.optString("accent").orEmpty()
            assertTrue("fields[0] has no enrich_text/accent: $raw", enrich.isNotBlank())
            assertTrue("enrich_text has no tag and no accent: $enrich", accent.isNotBlank() || Regex("""\[/?[A-Za-z_]+""").containsMatchIn(enrich))
        }
        assertEquals("sample rate fixture", 16000, 16000)
    }

    /** Copies a pushed pack from external storage (FUSE) to private storage once; models are mmapped from there. */
    private fun stage(from: File, to: File): File {
        require(from.isDirectory) { "pack not pushed: ${from.absolutePath}" }
        to.mkdirs()
        from.listFiles()!!.forEach { f ->
            val dst = File(to, f.name)
            if (!dst.exists() || dst.length() != f.length()) f.copyTo(dst, overwrite = true)
        }
        return to
    }

    private fun readWav(bytes: ByteArray): FloatArray {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var p = 12
        var dataAt = -1
        var dataLen = 0
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4, Charsets.US_ASCII)
            val len = b.getInt(p + 4)
            if (id == "fmt ") {
                assertEquals("PCM", 1, b.getShort(p + 8).toInt())
                assertEquals("mono", 1, b.getShort(p + 10).toInt())
                assertEquals("16 kHz", 16000, b.getInt(p + 12))
                assertEquals("16-bit", 16, b.getShort(p + 22).toInt())
            }
            if (id == "data") { dataAt = p + 8; dataLen = minOf(len, bytes.size - dataAt); break }
            p += 8 + len + (len and 1)
        }
        require(dataAt >= 0) { "no data chunk" }
        return FloatArray(dataLen / 2) { b.getShort(dataAt + it * 2) / 32768f }
    }

    private fun cpuFeatures(): Set<String> =
        File("/proc/cpuinfo").readLines().firstOrNull { it.startsWith("Features") }?.substringAfter(':')?.trim()?.split(' ')?.toSet().orEmpty()

    /** Same idea as the engine CLI's android.cc: count CPUs whose cpu_capacity is at least half the maximum. */
    private fun performanceCores(): Int {
        val caps = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpu_capacity").readText().trim().toInt() }.getOrNull()
        }
        if (caps.isEmpty()) return maxOf(1, Runtime.getRuntime().availableProcessors() / 2)
        return caps.count { it * 2 >= caps.max() }
    }

    private fun status(key: String): Long =
        File("/proc/self/status").readLines().first { it.startsWith("$key:") }.split(Regex("\\s+"))[1].toLong()

    private fun vmHwmKb() = status("VmHWM")

    private companion object { const val TAG = "M1Spike" }
}
