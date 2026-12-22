package app.talkto.ui

import app.talkto.ime.KeyboardDictation
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.model.TranscriptionResult
import app.talkto.model.Wav
import app.talkto.speech.ModelStore
import app.talkto.speech.NativeSpeechEngine
import app.talkto.speech.PcmSource
import app.talkto.speech.SherpaSpeechEngine
import app.talkto.speech.SpeechEngine
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Recorded speech through the whole recording path and a real model, on a phone that has the model downloaded; skipped anywhere else. Results: logcat tag RealModel. */
@RunWith(AndroidJUnit4::class)
class RealModelTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private val store = ModelStore(fx.context)
    private val settings = SettingsRepository(fx.context)
    private val selected = store.selected
    private val profile = store.autoProfile
    private val language = settings.language

    @After fun putBack() { store.selected = selected; store.autoProfile = profile; settings.language = language; fx.close() }

    /** The clips one after another at the speed of a voice, a second of quiet after each, then quiet. */
    private inner class Clips(names: List<String>) : PcmSource {
        private val pcm = names.map { fx.context.assets.open("fixtures/$it.wav").use { s -> s.readBytes() }.drop(Wav.HEADER_SIZE).toByteArray() + ByteArray(Wav.BYTES_PER_SECOND) }.reduce { a, b -> a + b }
        @Volatile private var at = 0
        val done get() = at >= pcm.size
        override fun start() { at = 0 }
        override fun read(buf: ByteArray): Int {
            Thread.sleep(buf.size * 1000L / Wav.BYTES_PER_SECOND)
            val n = minOf(buf.size, pcm.size - at).coerceAtLeast(0)
            buf.fill(0); pcm.copyInto(buf, 0, at, at + n); at += n
            return buf.size
        }
        override fun stop() = Unit
    }

    private fun hear(model: String, lang: String, clips: List<String>, engine: SpeechEngine, twice: Boolean): String = runBlocking {
        assumeTrue("$model is not downloaded here", store.isInstalled(model))
        store.autoProfile = "manual"; store.selected = model; settings.language = lang
        var last = 0
        val spy = object : SpeechEngine by engine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
                assertEquals(model, modelId)
                return engine.transcribe(pcm, modelId, language, partial).also { if (!partial) last = pcm.size }
            }
        }
        val source = Clips(clips)
        val c = VoiceController(fx.context, fx.repo, dict, fx.files, spy, store, settings).also { it.sourceFactory = { source } }
        c.beginRecording()
        withTimeout(60_000) { while (!source.done) delay(50) }
        withTimeout(30_000) { c.pendingCount.first { it == 0 } }
        val live = c.live.value
        val t = System.currentTimeMillis()
        c.stop()
        val end = withTimeout(30_000) { c.state.first { it is VoiceState.Done || it is VoiceState.Failed } }
        val wait = System.currentTimeMillis() - t
        assertTrue("$end", end is VoiceState.Done)
        val r = dict.search(null).single()
        Log.i("RealModel", "$model ${r.durationMs} ms clip, wait after Stop $wait ms, recorded ${r.latencyMs} ms, last hearing ${last / 16} ms\n live: ${live.segments.joinToString(" | ") { it.raw }}\n saved: ${r.text}\n tones: ${r.enrichText}")
        assertEquals(model, r.model)
        assertTrue("a time is kept", r.latencyMs > 0)
        if (twice) assertTrue("the whole clip was heard again (last hearing ${last / 16} ms of ${r.durationMs})", live.segments.size > 1 && last / 16 >= r.durationMs - 100)
        engine.unload()
        r.text
    }

    @Test fun parakeet_hears_the_whole_clip_again_after_stop() {
        val text = hear("parakeet-v2", "en", listOf("tts-10s", "tts-10s"), SherpaSpeechEngine(fx.context, store), twice = true)
        assertTrue(text, text.split(" ").size > 20)
    }

    @Test fun the_keyboard_writes_with_the_real_model_too() = runBlocking {
        assumeTrue(store.isInstalled("parakeet-v2"))
        val pcm = fx.context.assets.open("fixtures/tts-10s.wav").use { it.readBytes() }.drop(Wav.HEADER_SIZE).toByteArray()
        val engine = SherpaSpeechEngine(fx.context, store)
        val r = KeyboardDictation(engine, dict, fx.files).run(pcm, "parakeet-v2", "en", hidden = false, target = null)
        engine.unload()
        Log.i("RealModel", "keyboard $r, ${dict.search(null).single().latencyMs} ms")
        assertTrue("$r", r is KeyboardDictation.Result.Typed && r.text.contains("quarterly report"))
        assertEquals("parakeet-v2", dict.search(null).single().model)
    }

    @Test fun kitten_writes_the_clip() {
        assumeTrue(NativeSpeechEngine.supported())
        val text = hear("kitten-asr-small-enhanced", "en", listOf("tts-10s"), NativeSpeechEngine(fx.context, store), twice = false)
        assertTrue(text, text.split(" ").size > 10)
    }

    @Test fun indic_conformer_writes_bangla() {
        val text = hear("indic-bn", "bn", listOf("bn-a", "bn-b"), SherpaSpeechEngine(fx.context, store), twice = false)
        assertTrue("the first word is kept: $text", text.startsWith("আমি"))
        assertTrue(text, text.count { it in '\u0980'..'\u09FF' } > 20)
    }
}
