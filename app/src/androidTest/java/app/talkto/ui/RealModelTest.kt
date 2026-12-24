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

    /** The clips one after another, a second of quiet after each. */
    private fun clips(names: List<String>) = names.map { fx.context.assets.open("fixtures/$it.wav").use { s -> s.readBytes() }.drop(Wav.HEADER_SIZE).toByteArray() + ByteArray(Wav.BYTES_PER_SECOND) }.reduce { a, b -> a + b }

    /** [pcm] at the speed of a voice, then quiet. */
    private class Clips(private val pcm: ByteArray) : PcmSource {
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

    private fun hear(model: String, lang: String, names: List<String>, engine: SpeechEngine, twice: Boolean): String = runBlocking {
        assumeTrue("$model is not downloaded here", store.isInstalled(model))
        store.choose(model, bangla = lang == "bn"); settings.language = lang
        var last = 0
        val spy = object : SpeechEngine by engine {
            override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult {
                assertEquals(model, modelId)
                return engine.transcribe(pcm, modelId, language, partial).also { if (!partial) last = pcm.size }
            }
        }
        val source = Clips(clips(names))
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

    /**
     * A recording of your own with laughs and coughs in it (live.wav in the app's external files folder), spoken into the app with and without the voice gate. What was on
     * screen while it ran is in the log; words without the gate and none with it are noise.
     */
    @Test fun a_recording_with_noises_is_written_without_them() = runBlocking {
        val file = java.io.File(fx.context.getExternalFilesDir(null), "live.wav")
        assumeTrue(file.canRead() && store.isInstalled("parakeet-v2"))
        store.choose("parakeet-v2", bangla = false); settings.language = "en"
        val engine = SherpaSpeechEngine(fx.context, store)
        for (sounds in listOf(null, app.talkto.speech.SoundTagger(fx.context))) {
            val source = Clips(file.readBytes().drop(Wav.HEADER_SIZE).toByteArray())
            val c = VoiceController(fx.context, fx.repo, dict, fx.files, engine, store, settings, sounds = sounds).also { it.sourceFactory = { source } }
            c.beginRecording()
            val seen = LinkedHashSet<String>(); val t = System.currentTimeMillis()
            while (!source.done) { c.live.value.let { (it.noteText() + " | " + it.partial).trim() }.takeIf { it != "|" && it !in seen }?.let { seen += it; Log.i("RealModel", "gate ${sounds != null} ${System.currentTimeMillis() - t} ms: ...${it.takeLast(110)}") }; delay(40) }
            val stop = System.currentTimeMillis(); c.stop()
            withTimeout(30_000) { c.state.first { it is VoiceState.Done || it is VoiceState.Failed } }
            Log.i("RealModel", "gate ${sounds != null} SAVED after ${System.currentTimeMillis() - stop} ms: ${c.lastText}")
        }
        engine.unload()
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

    /** 1.1: with the language on Auto-detect Kitten refused every recording. The words and tones of both ways are in the log, to compare. */
    @Test fun kitten_hears_with_auto_detect_as_well_as_with_english() = runBlocking {
        val id = "kitten-asr-small-enhanced"
        assumeTrue(NativeSpeechEngine.supported() && store.isInstalled(id))
        val engine = NativeSpeechEngine(fx.context, store)
        val refs = fx.context.assets.open("bench/refs.tsv").bufferedReader().readLines().map { it.split('\t') }.filter { it[0].startsWith("en-") }
        val clips = refs.map { (n, text) -> fx.context.assets.open("bench/$n").use { app.talkto.model.Wav.parse(it.readBytes()).samples } to text } +
            (fx.context.assets.open("fixtures/tts-10s.wav").use { app.talkto.model.Wav.parse(it.readBytes()).samples } to "")
        var worse = 0.0; var n = 0
        for ((raw, ref) in clips) for (cut in listOf(raw.size, 16000 * 3 / 2)) {   // the whole clip, and the first second and a half as the live look does
            val pcm = app.talkto.model.Gain.apply(raw.copyOf(minOf(cut, raw.size)))
            val en = engine.transcribe(pcm, id, "en"); val auto = engine.transcribe(pcm, id, "auto")
            Log.i("RealModel", "kitten ${pcm.size / 16} ms\n en:   ${en.enrichText}\n auto: ${auto.enrichText}")
            if (cut == raw.size && ref.isNotEmpty()) { worse += app.talkto.model.ErrorRate.wer(ref, auto.text) - app.talkto.model.ErrorRate.wer(ref, en.text); n++ }
            assertTrue("auto heard nothing where English did", en.text.isBlank() || auto.text.isNotBlank())
        }
        engine.close()
        Log.i("RealModel", "auto minus en, word errors: ${worse / n} points over $n clips")
        assertTrue("Auto-detect is ${worse / n} points worse", worse / n < 5)
    }

    /** How long loading takes, and what the first look at the words takes after it: what [SpeechEngine.prepare] can save. */
    @Test fun what_loading_early_saves() = runBlocking {
        val pcm = fx.context.assets.open("fixtures/tts-10s.wav").use { app.talkto.model.Wav.parse(it.readBytes()).samples }.copyOf(24000)
        for (id in listOf("kitten-asr-small-enhanced", "parakeet-v2", "indic-bn")) {
            if (!store.isInstalled(id)) continue
            val lang = if (id == "indic-bn") "bn" else "en"
            fun make(): SpeechEngine = if (id.startsWith("kitten")) NativeSpeechEngine(fx.context, store) else SherpaSpeechEngine(fx.context, store)
            suspend fun ms(block: suspend () -> Unit): Long { val t = System.nanoTime(); block(); return (System.nanoTime() - t) / 1_000_000 }
            val a = make(); val cold = ms { a.transcribe(pcm, id, lang, partial = true) }; val warm = ms { a.transcribe(pcm, id, lang, partial = true) }; a.unload(); Thread.sleep(800)
            val b = make(); val load = ms { b.prepare(id, lang) }; val first = ms { b.transcribe(pcm, id, lang, partial = true) }; b.unload(); Thread.sleep(500)
            Log.i("RealModel", "$id: first look without loading early $cold ms, loaded $warm ms; loading alone $load ms, first look after it $first ms")
            assertTrue("nothing saved: $first of $cold ms", first < cold)
        }
    }

    @Test fun kitten_writes_the_clip() {
        assumeTrue(NativeSpeechEngine.supported())
        val text = hear("kitten-asr-small-enhanced", "en", listOf("tts-10s"), NativeSpeechEngine(fx.context, store), twice = false)
        assertTrue(text, text.split(" ").size > 10)
    }

    /** The models of the Light set, with the language as it is for somebody who never chose one. */
    @Test fun canary_writes_the_clip_with_auto_detect() {
        val text = hear("canary-180m", "auto", listOf("tts-10s"), SherpaSpeechEngine(fx.context, store), twice = false)
        assertTrue(text, text.contains("quarterly report", true))
    }

    @Test fun fast_conformer_writes_bangla() {
        val text = hear("fastconformer-bn", "bn", listOf("bn-a", "bn-b"), SherpaSpeechEngine(fx.context, store), twice = false)
        assertTrue(text, text.count { it in '\u0980'..'\u09FF' } > 20)
    }

    @Test fun indic_conformer_writes_bangla() {
        val text = hear("indic-bn", "bn", listOf("bn-a", "bn-b"), SherpaSpeechEngine(fx.context, store), twice = false)
        assertTrue("the first word is kept: $text", text.startsWith("আমি"))
        assertTrue(text, text.count { it in '\u0980'..'\u09FF' } > 20)
    }
}
