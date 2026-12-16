package app.talkto.model

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class WaveformTest {
    private fun loud() = FloatArray(Waveform.POINT_COUNT) { 1f }

    @Test
    fun `both ends sit on the centre line`() {
        val y = FloatArray(Waveform.POINT_COUNT)
        Waveform.fill(loud(), 1.3, 1f, y)
        assertEquals(0f, y[0], 1e-4f)
        assertEquals(0f, y.last(), 1e-4f)
    }

    @Test
    fun `offsets stay within minus one and one`() {
        for (phase in listOf(0.0, 2.0, 100.0)) {
            val y = FloatArray(Waveform.POINT_COUNT)
            Waveform.fill(loud(), phase, 1f, y)
            y.forEach { assertTrue(it in -1f..1f) }
            assertTrue(y.any { abs(it) > 0.5f }, "a loud signal really draws a tall line")
        }
    }

    @Test
    fun `zero amplitude is a flat line`() {
        val y = FloatArray(Waveform.POINT_COUNT)
        Waveform.fill(loud(), 0.7, 0f, y)
        y.forEach { assertEquals(0f, it, 0f) }   // delta form: -0.0 is a flat line too
    }

    @Test
    fun `silence keeps a faint ripple and louder is taller`() {
        val quiet = FloatArray(Waveform.POINT_COUNT); val loud = FloatArray(Waveform.POINT_COUNT)
        Waveform.fill(FloatArray(Waveform.POINT_COUNT), 1.0, 1f, quiet)
        Waveform.fill(loud(), 1.0, 1f, loud)
        assertTrue(quiet.any { it != 0f })
        assertTrue(loud.maxOf { abs(it) } > quiet.maxOf { abs(it) })
    }

    @Test
    fun `mismatched lengths are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { Waveform.fill(FloatArray(3), 0.0, 1f, FloatArray(Waveform.POINT_COUNT)) }
    }
}

class WavTest {
    @Test
    fun `header is a valid 16k mono pcm16 riff`() {
        val h = Wav.header(32000, 16000)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44, h.size)
        assertEquals("RIFF", String(h, 0, 4, Charsets.US_ASCII))
        assertEquals(36 + 32000, b.getInt(4))
        assertEquals("WAVEfmt ", String(h, 8, 8, Charsets.US_ASCII))
        assertEquals(1, b.getShort(20).toInt())      // PCM
        assertEquals(1, b.getShort(22).toInt())      // mono
        assertEquals(16000, b.getInt(24))
        assertEquals(32000, b.getInt(28))            // byte rate
        assertEquals(2, b.getShort(32).toInt())      // block align
        assertEquals(16, b.getShort(34).toInt())
        assertEquals("data", String(h, 36, 4, Charsets.US_ASCII))
        assertEquals(32000, b.getInt(40))
    }

    @Test
    fun `toWavBytes and duration agree`() {
        val pcm = ByteArray(16000 * 2 * 3)   // 3 s
        val bytes = Wav.toWavBytes(pcm)
        assertEquals(44 + pcm.size, bytes.size)
        assertEquals(3000, Wav.durationMs(pcm.size))
        assertEquals(Wav.HEADER_SIZE, bytes.size - pcm.size)
        assertEquals(Wav.SAMPLE_RATE * 2, Wav.BYTES_PER_SECOND)
        assertArrayEquals(Wav.header(pcm.size), bytes.copyOf(44))
    }

    @Test
    fun `parse reads back what was written and converts to float`() {
        val pcm = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putShort(0).putShort(16384).putShort(-32768).array()
        val parsed = Wav.parse(Wav.toWavBytes(pcm))
        assertEquals(16000, parsed.sampleRate)
        assertArrayEquals(floatArrayOf(0f, 0.5f, -1f), parsed.samples, 1e-6f)
    }

    @Test
    fun `parse rejects what the engine cannot take`() {
        assertThrows(IllegalArgumentException::class.java) { Wav.parse(ByteArray(10)) }
        val stereo = Wav.header(4, 16000).also { it[22] = 2 }
        assertThrows(IllegalArgumentException::class.java) { Wav.parse(stereo + ByteArray(4)) }
    }

    /** header(4) is RIFF, WAVE, fmt (16 bytes) up to offset 36, then data. This inserts one more chunk before data. */
    private fun withChunkBeforeData(id: String, size: Int, body: ByteArray = ByteArray(0)): ByteArray {
        val h = Wav.header(4)
        val extra = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put(id.toByteArray(Charsets.US_ASCII)).putInt(size).array()
        return h.copyOf(36) + extra + body + h.copyOfRange(36, 44) + ByteArray(4)
    }

    @Test
    fun `a chunk size with the high bit set cannot hang the parser`() {
        val bad = withChunkBeforeData("LIST", 0xFFFFFFF0.toInt())
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(2)) {
            assertThrows(IllegalArgumentException::class.java) { Wav.parse(bad) }
        }
    }

    @Test
    fun `an ordinary extra chunk is skipped and a streamed data size reads to the end`() {
        val withList = withChunkBeforeData("LIST", 4, byteArrayOf(1, 2, 3, 4))
        assertEquals(2, Wav.parse(withList).samples.size)
        val streamed = Wav.header(0).also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1) } + ByteArray(6)
        assertEquals(3, Wav.parse(streamed).samples.size)   // data size 0xFFFFFFFF: everything after the header
    }

    @Test
    fun `a truncated header is an invalid file, not a buffer error`() {
        assertThrows(IllegalArgumentException::class.java) { Wav.parse(Wav.header(4).copyOf(30)) }
    }

    @Test
    fun `peak level is normalised 0 to 1`() {
        assertEquals(0f, AudioLevel.peak(ByteArray(8)))
        assertTrue(AudioLevel.peak(byteArrayOf(0xFF.toByte(), 0x7F, 0, 0)) in 0.99f..1f)
        val neg = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(-16384).array()
        assertTrue(AudioLevel.peak(neg) in 0.49f..0.51f)
        assertEquals(0f, AudioLevel.peak(ByteArray(0)))
    }

    @Test
    fun `rms is the average power, so one click cannot fake loudness`() {
        val b = ByteBuffer.allocate(2000).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 1000) b.putShort(if (i == 500) 30000 else 100)
        assertTrue(AudioLevel.rms(b.array()) < 0.05f)   // the click alone has a peak of 0.92
        assertEquals(0f, AudioLevel.rms(ByteArray(0)))
        val c = ByteBuffer.allocate(2000).order(ByteOrder.LITTLE_ENDIAN).also { for (i in 0 until 1000) it.putShort(16384) }
        assertEquals(0.5f, AudioLevel.rms(c.array()), 0.001f)
    }
}

class GainTest {
    @Test
    fun `a quiet voice is brought up to near full scale`() {
        val quiet = FloatArray(16000) { 0.04f * kotlin.math.sin(it * 0.1f) }
        val out = Gain.apply(quiet)
        assertTrue(out.maxOf { kotlin.math.abs(it) } in 0.75f..1f)
    }

    @Test
    fun `a loud voice is left alone, and noise is not boosted`() {
        val loud = FloatArray(16000) { 0.9f * kotlin.math.sin(it * 0.1f) }
        assertTrue(Gain.apply(loud) === loud)
        val hiss = FloatArray(16000) { 0.001f * kotlin.math.sin(it * 0.1f) }
        assertTrue(Gain.apply(hiss) === hiss)
    }

    @Test
    fun `the boost is capped and a single click does not stop it`() {
        val v = FloatArray(16000) { 0.02f * kotlin.math.sin(it * 0.1f) }.also { it[100] = 0.9f }
        assertEquals(Gain.MAX_GAIN, Gain.of(v), 0.01f)
        assertEquals(1f, Gain.of(FloatArray(0)))
    }
}

class ModelCatalogTest {
    @Test
    fun `the catalog lists each model once and only the enhanced Kitten ones and SenseVoice sense tone`() {
        assertEquals(ModelCatalog.all.size, ModelCatalog.all.map { it.id }.toSet().size)
        assertEquals(setOf("kitten-asr-small-enhanced", "kitten-asr-medium-enhanced", "sense-voice"), ModelCatalog.all.filter { it.tones }.map { it.id }.toSet())
    }

    @Test
    fun `a settings value maps to an engine model and anything unknown is small`() {
        assertEquals(EngineModels.MEDIUM, EngineModels.fromChoice("medium"))
        assertEquals(EngineModels.MEDIUM, EngineModels.fromChoice("MEDIUM"))
        assertEquals(EngineModels.TINY, EngineModels.fromChoice("kitten-asr-tiny"))
        assertEquals(EngineModels.SMALL, EngineModels.fromChoice(null))
        assertEquals(EngineModels.SMALL, EngineModels.fromChoice("whatever"))
        assertEquals("Kitten Small", EngineModels.displayName(EngineModels.SMALL))
        assertEquals("mystery", EngineModels.displayName("mystery"))
    }

    @Test
    fun `precision and response format follow the model`() {
        assertEquals("int8", ModelCatalog.precisionOf("parakeet-v3"))
        assertEquals("int4", ModelCatalog.precisionOf("nope"))
        assertEquals("json", ModelCatalog.responseFormatOf("qwen3-asr"))
        assertEquals("verbose_json", ModelCatalog.responseFormatOf(EngineModels.SMALL))
    }

    @Test
    fun `a model whose runner is not built says why not, one whose runner is built does not`() {
        val small = ModelCatalog.find(EngineModels.SMALL)!!
        assertTrue(ModelCatalog.isSupported(small))
        assertNull(ModelCatalog.unavailableReason(small))
        val parakeet = ModelCatalog.find("parakeet-v3")!!
        assertTrue(ModelCatalog.isSupported(parakeet))
        assertNull(ModelCatalog.unavailableReason(parakeet))
        assertNotNull(ModelCatalog.unavailableReason(parakeet.copy(runner = "gguf-asr")))
        assertTrue(!parakeet.phoneTested && small.phoneTested, "only Kitten has run on the real phone so far")
    }
}

class WerTest {
    @Test
    fun `identical text is zero and case and punctuation do not count`() {
        assertEquals(0.0, Wer.rate("Hello, world.", "hello world"), 1e-9)
    }

    @Test
    fun `one substitution in four words is a quarter`() {
        assertEquals(0.25, Wer.rate("the quick brown fox", "the quick brown dog"), 1e-9)
    }

    @Test
    fun `insertions and deletions count`() {
        assertEquals(0.5, Wer.rate("a b c d", "a b"), 1e-9)          // two deletions
        assertEquals(1.0, Wer.rate("a b", "a x b y"), 1e-9)          // two insertions over a two-word reference
    }

    @Test
    fun `apostrophes stay inside words and a colon splits a time`() {
        assertEquals(0.0, Wer.rate("It's 3:00 o'clock", "it's 3 00 o'clock"), 1e-9)
    }

    @Test
    fun `a curly apostrophe is the same letter and quotes around a word are not`() {
        assertEquals(0.0, Wer.rate("don't stop", "don’t stop"), 1e-9)
        assertEquals(0.0, Wer.rate("say 'hello' now", "say hello now"), 1e-9)
    }

    @Test
    fun `an empty reference is zero for an empty hypothesis and one otherwise`() {
        assertEquals(0.0, Wer.rate("", ""), 1e-9)
        assertEquals(1.0, Wer.rate("", "something"), 1e-9)
    }
}
