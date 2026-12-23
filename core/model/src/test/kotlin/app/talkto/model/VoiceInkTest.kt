package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VoiceInkTest {
    private fun VoiceInk.say(vararg spans: Pair<Float, Int>) { for ((level, steps) in spans) repeat(steps) { feed(level) } }

    @Test fun `words apart become strokes and silence none`() {
        val ink = VoiceInk()
        ink.say(0.001f to 30); assertTrue(ink.list().isEmpty())
        ink.say(0.3f to 8, 0.001f to 5, 0.4f to 10, 0.001f to 5)
        assertEquals(2, ink.list().size); assertTrue(ink.list().all { it.closed })
        assertEquals(30 * VoiceInk.STEP_MS, ink.list()[0].startMs)
    }

    @Test fun `the first sound is a stroke at once`() {
        val ink = VoiceInk()
        assertTrue(ink.feed(0.2f)); assertFalse(ink.list().single().closed)
    }

    @Test fun `flowing speech is cut where the voice dips and long sounds are cut too`() {
        val ink = VoiceInk()
        ink.say(0.4f to 8, 0.1f to 1, 0.4f to 9, 0.1f to 1, 0.4f to 8)
        assertEquals(3, ink.list().size)
        val hum = VoiceInk().also { it.say(0.4f to 60) }
        assertTrue(hum.list().size in 3..4, "${hum.list().size}")
    }

    @Test fun `a click is no word, a quiet voice in a quiet room is one`() {
        val ink = VoiceInk(); ink.say(0.001f to 60, 0.3f to 1, 0.001f to 6); assertTrue(ink.list().isEmpty())
        ink.say(0.02f to 8, 0.001f to 5); assertEquals(1, ink.list().size)
    }

    @Test fun `a noisy room alone writes nothing for long`() {
        val ink = VoiceInk(); ink.say(0.03f to 900); val before = ink.list().lastOrNull()?.id ?: -1
        ink.say(0.03f to 300); assertEquals(before, ink.list().lastOrNull()?.id ?: -1, "a steady hum stops being ink")
        ink.say(0.3f to 8, 0.03f to 5); assertTrue(ink.list().last().id > before, "a voice over it is ink")
    }

    @Test fun `strokes go when their words are there, and never pile up`() {
        val ink = VoiceInk(); ink.say(0.3f to 8, 0.001f to 5, 0.3f to 8, 0.001f to 5)
        assertFalse(ink.heard(50)); assertTrue(ink.heard(400)); assertEquals(1, ink.list().size)
        repeat(100) { ink.say(0.3f to 8, 0.001f to 5) }; assertTrue(ink.list().size <= 41)
    }
}
