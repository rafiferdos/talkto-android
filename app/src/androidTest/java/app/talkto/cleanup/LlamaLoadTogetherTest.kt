package app.talkto.cleanup

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.CleanupModels
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Load-together check on the x86_64 emulator: sherpa's JNI and llama_jni in one process, then a GGUF answers.
 * Put the files in the app's external files dir first (`adb push <file> /sdcard/Android/data/app.talkto.debug/files/`); a missing file skips the test.
 * The OLMoE test is a separate method so a memory kill on the 3 GB emulator is seen as that method alone.
 */
@RunWith(AndroidJUnit4::class)
class LlamaLoadTogetherTest {
    private val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun qwen3_dense_answers_in_the_same_process_as_sherpa() = runBlocking {
        val qwen = CleanupModels.find("dense:qwen3-1.7b")!!
        assumeTrue("push ${qwen.file} first", File(dir, qwen.file).isFile)
        System.loadLibrary("sherpa-onnx-jni")
        val llama = LlamaCleanup(ctx) { 4 }
        assertTrue(llama.available)
        val t0 = System.nanoTime()
        val reply = withTimeout(300_000) { llama.run(qwen, File(dir, qwen.file), "Fix punctuation and capitals. Change no words.", "um so i think we should meet on tuesday at three", null, null) }
        Log.i("LoadTogether", "qwen dense reply in ${(System.nanoTime() - t0) / 1_000_000} ms: $reply")
        assertNotNull(reply)
        assertTrue(reply!!.isNotBlank())
    }

    @Test fun qwen3_dense_answers_a_constrained_json_request() = runBlocking {
        val qwen = CleanupModels.find("dense:qwen3-1.7b")!!
        assumeTrue("push ${qwen.file} first", File(dir, qwen.file).isFile)
        val llama = LlamaCleanup(ctx) { 4 }
        val t0 = System.nanoTime()
        val reply = withTimeout(300_000) { llama.run(qwen, File(dir, qwen.file), "Answer with JSON only.", "say hello as {\"greeting\": ...}", 128, "{}") }
        Log.i("LoadTogether", "qwen json reply in ${(System.nanoTime() - t0) / 1_000_000} ms: $reply")
        assertNotNull(reply)
        assertTrue(reply!!.trimStart().startsWith("{"))
    }

    @Test fun olmoe_moe_answers_or_fails_with_a_reason() = runBlocking {
        val olmoe = CleanupModels.find("moe:olmoe-1b-7b")!!
        assumeTrue("push ${olmoe.file} first", File(dir, olmoe.file).isFile)
        val llama = LlamaCleanup(ctx) { 4 }
        val t0 = System.nanoTime()
        val reply = withTimeout(600_000) { llama.run(olmoe, File(dir, olmoe.file), "Fix punctuation and capitals. Change no words.", "um so i think we should meet on tuesday at three", 64, null) }
        Log.i("LoadTogether", "olmoe reply in ${(System.nanoTime() - t0) / 1_000_000} ms: $reply")
        assertNotNull(reply)
    }
}
