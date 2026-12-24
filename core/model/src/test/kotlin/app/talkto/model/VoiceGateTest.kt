package app.talkto.model

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random

class VoiceGateTest {
    private val speech: ByteArray = File("../speech/src/androidTest/assets/fixtures/tts-10s.wav").readBytes().let { it.copyOfRange(44, it.size) }

    /** What the published Silero v6 answered for the same file (onnxruntime, every 16th answer). */
    @Test fun the_detector_answers_like_the_published_one() {
        val pcm = Wav.floats(speech); val detector = SpeechDetector()
        val answers = List(pcm.size / SpeechDetector.STEP) { detector.next(pcm, it * SpeechDetector.STEP) }
        listOf(0.0238f, 0.9896f, 0.993f, 0.9939f, 0.9963f, 0.9939f, 0.9956f, 0.9874f, 0.9955f, 0.9953f, 0.0907f, 0.9846f, 0.9945f, 0.9905f, 0.9839f, 0.996f, 0.9962f, 0.9936f, 0.0251f, 0.0127f)
            .forEachIndexed { i, v -> assertEquals(v, answers[i * 16], .004f, "answer ${i * 16}") }
    }

    /** What the real recogniser answered for a second of this speech and for a cough. [asked] says how many samples it was given each time. */
    private val answers = javaClass.getResourceAsStream("/voice/ced-answers.bin")!!.use { ByteBuffer.wrap(it.readBytes()).order(ByteOrder.LITTLE_ENDIAN) }.let { b -> List(2) { FloatArray(527) { b.getFloat() } } }
    private val asked = ArrayList<Int>()
    private fun hears(isSpeech: (FloatArray) -> Boolean) = { pcm: FloatArray -> asked += pcm.size; answers[if (isSpeech(pcm)) 0 else 1] }

    private fun VoiceGate.cleaned(pcm: ByteArray) = clean(0, pcm.size, pcm.size) { a, b -> pcm.copyOfRange(a, b) }
    private fun noise(seconds: Double, peak: Int) = Random(7).let { r -> ByteBuffer.allocate((seconds * 16000).toInt() * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> while (b.hasRemaining()) b.putShort(r.nextInt(-peak, peak + 1).toShort()) }.array() }

    @Test fun speech_reaches_the_model_untouched_and_a_noise_never_does() {
        assertArrayEquals(speech, VoiceGate(sounds = hears { true }).cleaned(speech)!!.pcm)
        assertNull(VoiceGate(sounds = hears { false }).cleaned(noise(2.0, 9000)))
        assertTrue(VoiceGate(sounds = { null }).cleaned(noise(2.0, 9000))!!.sure, "a phone without the recogniser hears everything, as before")
    }

    /** Between a voice and a noise: a whisper is a sentence there, a laugh becomes a word or two. */
    @Test fun when_unsure_a_sentence_is_believed_and_a_word_is_not() {
        fun between(t: Float) = VoiceGate { FloatArray(527) { i -> answers[0][i].pow(t) * answers[1][i].pow(1 - t) } }
        val pcm = noise(2.0, 9000)
        val t = (1..99).map { it / 100f }.first { between(it).best(pcm) in -2.5f..-1.5f }
        assertFalse(between(t).cleaned(pcm)!!.sure)
        assertNull(between(t).clean(0, pcm.size, pcm.size, look = true) { a, b -> pcm.copyOfRange(a, b) }, "nothing unsure is shown while it is being said")
        fun heard(gate: VoiceGate?, text: String): String? { var r: Result<TranscriptionResult?>? = null; suspend { gate.hear(pcm) { TranscriptionResult(text, text, null, emptyList(), 2.0) } }.startCoroutine(Continuation(EmptyCoroutineContext) { r = it }); return r!!.getOrThrow()?.text }
        assertEquals("I will call you", heard(between(t), "I will call you"))
        for (s in listOf("Thank you.", "ha ha ha ha", "", "你好")) assertNull(heard(between(t), s), s)
        assertEquals("我明天下午去", heard(between(t), "我明天下午去"))
        assertEquals("Thank you.", heard(null, "Thank you."))
    }

    @Test fun a_noise_after_a_sentence_is_lowered_to_the_room_and_the_words_are_not_touched() {
        val pcm = speech.copyOf(3 * 32000) + noise(2.0, 9000) + noise(2.0, 20)
        val loud = { p: FloatArray -> p.count { abs(it) > .05f } }
        val gate = VoiceGate(sounds = hears { p -> (1 until p.size).count { p[it] > 0 != p[it - 1] > 0 } < p.size / 3 })   // hiss changes its sign far more often than a voice
        val out = gate.cleaned(pcm)!!.pcm
        assertEquals(pcm.size, out.size)
        assertArrayEquals(pcm.copyOf(80000), out.copyOf(80000))
        assertTrue(loud(Wav.floats(out.copyOfRange(4 * 32000, 9 * 16000))) < loud(Wav.floats(pcm.copyOfRange(4 * 32000, 9 * 16000))) / 20, "the noise is hushed")
    }

    /** While somebody speaks the same second is asked for again and again: the slow part must run once, and the answer must be that of the whole clip. */
    @Test fun a_growing_recording_is_judged_once_and_like_the_whole() {
        val live = VoiceGate(sounds = hears { true }); val audio = { a: Int, b: Int -> speech.copyOfRange(a, b) }
        for (end in 16000..speech.size step 16000) live.clean(0, end, end, look = true, audio)
        val asks = asked.size
        live.clean(0, speech.size - 40000, speech.size, audio = audio)
        assertEquals(asks, asked.size, "nothing is asked twice")
        assertTrue(asks < speech.size / 8192 + 4 * (speech.size / 16000), "$asks")
        assertEquals(VoiceGate(sounds = hears { true }).best(speech), live.best(speech), 1e-4f)
    }
}
