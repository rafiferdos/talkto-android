package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ToneColorsTest {
    private val tones = AnnotatedTranscript.EMOTIONS + AnnotatedTranscript.DELIVERIES - "Calm"

    @Test
    fun `every tone the model reports has a colour except calm`() {
        for (t in tones) assertNotNull(ToneColors.rgb(t), t)
        assertNull(ToneColors.rgb("Calm")); assertNull(ToneColors.rgb(null)); assertNull(ToneColors.rgb("Mystery"))
    }

    @Test
    fun `every tone colour is readable on the live page ink`() {
        for (t in tones) assertTrue(ToneColors.contrast(ToneColors.rgb(t)!!, ToneColors.INK) >= 4.5, "$t ${ToneColors.contrast(ToneColors.rgb(t)!!, ToneColors.INK)}")
    }

    @Test
    fun `anger is red and laughing is yellow`() {
        val red = ToneColors.rgb("Angry")!!; val yellow = ToneColors.rgb("Laughing")!!
        assertTrue(red.r > 0.9f && red.g < 0.4f && red.b < 0.4f)
        assertTrue(yellow.r > 0.9f && yellow.g > 0.8f && yellow.b < 0.4f)
    }

    @Test
    fun `no two tones share a colour`() {
        assertEquals(tones.size, tones.map { ToneColors.rgb(it) }.distinct().size)
        assertNotEquals(ToneColors.rgb("Angry"), ToneColors.rgb("Shouting"))
    }
}
