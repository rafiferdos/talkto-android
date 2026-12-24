package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.DictationRepository
import app.talkto.ime.KeyboardDictation
import app.talkto.model.TranscriptionResult
import app.talkto.model.Wav
import app.talkto.speech.ModelStore
import app.talkto.speech.PcmSource
import app.talkto.speech.SoundTagger
import app.talkto.speech.SpeechEngine
import app.talkto.voice.Failure
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/** A recording with noise in it through the whole recording path and the real sound recogniser: the speech model (a pretend one that always finds words) must never be asked about the noise. */
@RunWith(AndroidJUnit4::class)
class NoiseTest {
    private val fx = HomeFixture()
    private val dict = DictationRepository(fx.db)
    private val store = ModelStore(fx.context)
    private val sounds = SoundTagger(fx.context)
    @After fun close() = fx.close()

    /** Answers every sound with words, like a real model does. */
    private class Eager : SpeechEngine {
        val asked = java.util.concurrent.CopyOnWriteArrayList<FloatArray>()
        override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean) = TranscriptionResult("thank you", "thank you", null, emptyList(), pcm.size / 16000.0).also { asked += pcm }
        override fun unload() = Unit
    }

    private val speech = fx.context.assets.open("fixtures/tts-10s.wav").use { it.readBytes() }.let { it.copyOfRange(Wav.HEADER_SIZE, Wav.HEADER_SIZE + 3 * Wav.BYTES_PER_SECOND) }
    private val quiet = ByteArray(Wav.BYTES_PER_SECOND * 3 / 2)
    /** Three bursts, as loud as a cough. */
    private val coughs = Random(3).let { r -> ByteBuffer.allocate(2 * Wav.BYTES_PER_SECOND).order(ByteOrder.LITTLE_ENDIAN).also { b -> for (i in 0 until 32000) b.putShort((r.nextInt(-14000, 14000) * exp(-(i % 10000) / 2500.0)).toInt().toShort()) }.array() }

    /** [pcm] at three times the speed of a voice, then quiet. */
    private class Tape(private val pcm: ByteArray) : PcmSource {
        @Volatile var at = 0
        override fun start() = Unit
        override fun read(buf: ByteArray): Int { Thread.sleep(buf.size * 1000L / Wav.BYTES_PER_SECOND / 3); buf.fill(0); val n = (pcm.size - at).coerceIn(0, buf.size); pcm.copyInto(buf, 0, at, at + n); at += n; return buf.size }
        override fun stop() = Unit
    }

    private fun record(engine: Eager, pcm: ByteArray, sounds: SoundTagger? = this.sounds, during: (VoiceController) -> Unit = {}): Pair<VoiceController, VoiceState> = runBlocking {
        val tape = Tape(pcm)
        val c = VoiceController(fx.context, fx.repo, dict, fx.files, engine, store, sounds = sounds).also { it.sourceFactory = { tape } }
        c.beginRecording()
        withTimeout(60_000) { while (tape.at < pcm.size) { during(c); delay(20) }; c.pendingCount.first { it == 0 }; delay(500) }
        during(c)
        c.stop()
        c to withTimeout(30_000) { c.state.first { it is VoiceState.Done || it is VoiceState.Failed } }
    }

    @Test fun a_cough_is_never_words_not_even_while_you_speak() = runBlocking {
        val engine = Eager(); var shown = ""
        val (c, end) = record(engine, coughs + quiet) { shown += it.live.value.noteText() + it.live.value.partial }
        assertEquals("nothing was ever on screen", "", shown)
        assertEquals("the model was not asked", 0, engine.asked.size)
        assertTrue("$end", end is VoiceState.Failed && end.kind == Failure.Empty)
        // it stays in History, and hearing it again by hand asks the model whatever the filter thinks
        val row = dict.search(null).single()
        assertEquals("failed", row.status); assertNotNull(row.audioPath)
        end as VoiceState.Failed
        assertEquals(row.id, end.dictationId)
        assertTrue(c.retryWith(end.audioPath!!, "m", null, end.dictationId) is VoiceState.Done)
        assertEquals("thank you", dict.search(null).single().text)
    }

    /** Why the filter is there; also shows that these bursts are loud enough to be taken for a sentence. */
    @Test fun without_the_filter_the_same_cough_becomes_words() {
        val (c, end) = record(Eager(), coughs + quiet, sounds = null)
        assertTrue("$end", end is VoiceState.Done); assertTrue(c.lastText.contains("thank you"))
    }

    @Test fun words_before_and_after_a_cough_are_heard() {
        val engine = Eager()
        val (c, end) = record(engine, speech + quiet + coughs + quiet + speech + quiet)
        assertTrue("$end", end is VoiceState.Done)
        val text = c.lastText
        assertTrue(text, text.split("thank you").size - 1 in 2..3)   // the two stretches of speech (the clip has a pause in it), nothing for the coughs between them
        // what the model did hear had no burst in it: noise jumps from sample to sample, a voice does not
        for (pcm in engine.asked) { val jumps = (1 until pcm.size).count { abs(pcm[it] - pcm[it - 1]) > .3f }; assertTrue("$jumps of ${pcm.size}", jumps < pcm.size / 100) }
    }

    @Test fun the_keyboard_types_nothing_for_a_cough() = runBlocking {
        val engine = Eager(); val keyboard = KeyboardDictation(engine, dict, fx.files)
        assertEquals(KeyboardDictation.Result.Failed(Failure.Empty), keyboard.run(coughs, "m", "en", hidden = false, target = null, gate = sounds.gate()))
        assertEquals(0, engine.asked.size); assertEquals("failed", dict.search(null).single().status)
        assertTrue(keyboard.run(speech, "m", "en", hidden = false, target = null, gate = sounds.gate()) is KeyboardDictation.Result.Typed)
    }
}
