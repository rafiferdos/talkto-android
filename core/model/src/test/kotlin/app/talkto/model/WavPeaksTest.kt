package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class WavPeaksTest {
    private fun wav(samples: ShortArray): File = File.createTempFile("peaks", ".wav").apply {
        deleteOnExit()
        val pcm = ByteArray(samples.size * 2) { i -> (samples[i / 2].toInt() shr (8 * (i % 2))).toByte() }
        writeBytes(Wav.toWavBytes(pcm))
    }

    @Test
    fun `a quiet half then a loud half`() {
        val c = WavPeaks.read(wav(ShortArray(3 * 16000) { i -> (if (i < 24000) 1000 else -16000).toShort() }), 10)!!
        assertEquals(3, c.seconds); assertEquals(10, c.bars.size)
        assertTrue(c.bars.take(4).all { it in 0.2f..0.3f }, c.bars.toString()); assertTrue(c.bars.takeLast(4).all { it > 0.99f })
    }

    @Test
    fun `a clip too short to look into has no outline`() = assertNull(WavPeaks.read(wav(ShortArray(100)), 20))
}
