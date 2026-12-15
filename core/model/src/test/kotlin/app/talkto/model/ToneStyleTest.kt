package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ToneStyleTest {
    private val tones = AnnotatedTranscript.EMOTIONS + AnnotatedTranscript.DELIVERIES - "Calm"

    @Test
    fun `every tone the model reports has a look except calm`() {
        for (t in tones) assertNotNull(ToneStyle.of(t), t)
        assertNull(ToneStyle.of("Calm")); assertNull(ToneStyle.of(null)); assertNull(ToneStyle.of("Mystery"))
        assertEquals(tones, ToneStyle.tones)
    }

    @Test
    fun `text on every sentence background reaches 4_5 to 1`() {
        for (t in tones) { val l = ToneStyle.of(t)!!; assertTrue(ToneColors.contrast(l.bg, l.fg) >= 4.5, "$t ${ToneColors.contrast(l.bg, l.fg)}") }
    }

    @Test
    fun `anger is red with an angry face and laughing is yellow`() {
        val red = ToneStyle.of("Angry")!!; val yellow = ToneStyle.of("Laughing")!!
        assertEquals("😠", red.emoji); assertTrue(red.bg.r > 0.8f && red.bg.g < 0.3f && red.bg.b < 0.3f)
        assertEquals("😂", yellow.emoji); assertTrue(yellow.bg.r > 0.95f && yellow.bg.g > 0.8f && yellow.bg.b < 0.4f)
    }

    @Test
    fun `no two tones share a background or an emoji`() {
        assertEquals(tones.size, tones.map { ToneStyle.of(it)!!.bg }.distinct().size)
        assertEquals(tones.size, tones.map { ToneStyle.of(it)!!.emoji }.distinct().size)
    }
}
