package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class OrbDynamicsTest {
    private fun run(mode: OrbMode, level: Float, seconds: Double, reduced: Boolean = false, d: OrbDynamics = OrbDynamics()): OrbDynamics {
        var t = 0.0
        while (t < seconds) { d.step(1.0 / 60, mode, level, reduced); t += 1.0 / 60 }
        return d
    }

    @Test
    fun `rest drops a loud, half-drawn orb to calm and complete at once`() {
        val d = run(OrbMode.Listening, 0.5f, 0.4); d.pulse(1f)
        assertTrue(d.level > 0.2f && d.intro < 1f)
        d.rest()
        assertEquals(0f, d.level); assertEquals(0f, d.surge); assertEquals(0f, d.swirl); assertEquals(1f, d.intro)
    }

    @Test
    fun `the intro takes about two seconds and stops at one`() {
        val d = run(OrbMode.Idle, 0f, 1.1)
        assertTrue(d.intro in 0.4f..0.6f, "${d.intro}")
        assertEquals(1f, run(OrbMode.Idle, 0f, 3.0, d = d).intro)
    }

    @Test
    fun `voice raises the rim quickly and lets it fall slowly`() {
        val d = run(OrbMode.Listening, 0.5f, 0.15)
        assertTrue(d.level > 0.8f, "attack too slow: ${d.level}")
        val peak = d.level
        run(OrbMode.Listening, 0f, 0.15, d = d)
        assertTrue(d.level > peak * 0.4f, "release too fast: ${d.level}")
        run(OrbMode.Listening, 0f, 2.0, d = d)
        assertTrue(d.level < 0.01f)
    }

    @Test
    fun `thinking crackles steadily and swirls the dust and idle does neither`() {
        val thinking = run(OrbMode.Thinking, 0f, 3.0)
        assertTrue(thinking.level in 0.3f..0.45f)
        assertTrue(thinking.swirl > 0.95f)
        val idle = run(OrbMode.Idle, 0f, 3.0)
        assertTrue(idle.level < 0.01f && idle.swirl < 0.01f)
    }

    @Test
    fun `a pulse fades away by itself and a weaker one does not cut a stronger one`() {
        val d = OrbDynamics()
        d.pulse(1f); d.pulse(0.2f)
        assertEquals(1f, d.surge)
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertTrue(d.surge < 0.01f)
    }

    @Test
    fun `the colour eases to the detected tone and back without jumping`() {
        val d = OrbDynamics()
        d.setTone("Sad")
        d.step(1.0 / 60, OrbMode.Idle, 0f)
        assertTrue(d.tint.b > OrbTone.DEFAULT.b + 0.001f && d.tint.b < OrbTone.tint("Sad").b - 0.1f, "one frame moves it only part of the way")
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertEquals(OrbTone.tint("Sad").b, d.tint.b, 0.005f)
        d.setTone(null)
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertEquals(OrbTone.DEFAULT.r, d.tint.r, 0.005f)
    }

    @Test
    fun `the default colour can be changed and a cleared tone returns to it`() {
        val teal = Rgb(0.1f, 0.9f, 0.5f)
        val d = OrbDynamics()
        d.setDefaultTint(teal, snap = true)
        assertEquals(teal, d.tint)
        d.setTone("Angry")
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertEquals(OrbTone.tint("Angry").r, d.tint.r, 0.005f)
        d.setDefaultTint(Rgb(0f, 0f, 1f))
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertEquals(OrbTone.tint("Angry").r, d.tint.r, 0.005f)
        d.setTone("Calm")
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertEquals(1f, d.tint.b, 0.005f)
    }

    @Test
    fun `tone mix eases in for a real tone and out for calm and restart clears it`() {
        val d = OrbDynamics()
        assertEquals(0f, d.toneMix)
        d.setTone("Happy")
        d.step(1.0 / 60, OrbMode.Idle, 0f)
        assertTrue(d.toneMix in 0.001f..0.2f)
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertTrue(d.toneMix > 0.99f)
        d.setTone("Calm")
        run(OrbMode.Idle, 0f, 3.0, d = d)
        assertTrue(d.toneMix < 0.01f)
        d.setTone("Sad"); run(OrbMode.Idle, 0f, 3.0, d = d)
        d.restart()
        assertEquals(0f, d.toneMix)
    }

    @Test
    fun `unknown and calm tones use the default and real tones differ from it`() {
        assertEquals(OrbTone.DEFAULT, OrbTone.tint("Calm"))
        assertEquals(OrbTone.DEFAULT, OrbTone.tint("nonsense"))
        assertEquals(OrbTone.DEFAULT, OrbTone.tint(null))
        for (t in listOf("Happy", "Sad", "Angry", "Fearful", "Whispering")) assertNotEquals(OrbTone.DEFAULT, OrbTone.tint(t))
        assertEquals(OrbTone.tint("Angry"), OrbTone.tint("Shouting"))
    }

    @Test
    fun `reduced motion skips the intro and calms everything`() {
        val d = run(OrbMode.Listening, 1f, 1.0, reduced = true)
        assertEquals(1f, d.intro)
        assertTrue(d.level <= 0.31f)
        d.pulse(1f); d.step(1.0 / 60, OrbMode.Thinking, 0f, true)
        assertEquals(0f, d.surge)
        assertEquals(0f, d.swirl)
    }

    @Test
    fun `a stalled frame cannot make it jump`() {
        val d = OrbDynamics()
        d.step(30.0, OrbMode.Listening, 1f)
        assertTrue(d.intro < 0.2f)
    }

    @Test
    fun `a NaN level or time step is read as zero and cannot stick`() {
        val d = OrbDynamics()
        d.step(Double.NaN, OrbMode.Listening, Float.NaN)
        d.step(1.0 / 60, OrbMode.Listening, Float.NaN)
        listOf(d.level, d.intro, d.surge, d.swirl, d.toneMix, d.tint.r).forEach { assertTrue(it.isFinite(), "$it") }
        run(OrbMode.Listening, 0.5f, 0.2, d = d)
        assertTrue(d.level > 0.5f)
    }

    @Test
    fun `restart plays the intro again`() {
        val d = run(OrbMode.Idle, 0f, 3.0)
        d.restart()
        assertEquals(0f, d.intro)
    }

    @Test
    fun `the hot core is nearly white but keeps the hue`() {
        val h = OrbTone.hot(Rgb(1f, 0.3f, 0.3f))
        assertTrue(h.r >= 0.99f && h.g > 0.7f && h.b > 0.7f)
        assertTrue(h.r > h.g)
    }
}

class OrbLookTest {
    @Test
    fun `every look is found by id and a removed or unknown one gives the default`() {
        for (s in OrbStyles.all) assertSame(s, OrbStyles.of(s.id))
        for (gone in listOf(null, "strands", "orbits", "morph", "hologram")) assertEquals(OrbStyles.DEFAULT, OrbStyles.of(gone).id)
        assertEquals(OrbStyles.all.size, OrbStyles.all.map { it.id }.toSet().size)
    }

    @Test
    fun `palettes are found by id and unknown ones fall back to the first`() {
        for (p in OrbLook.palettes) assertSame(p, OrbLook.paletteOf(p.id))
        assertSame(OrbLook.palettes[0], OrbLook.paletteOf("nope"))
        assertSame(OrbLook.palettes[0], OrbLook.paletteOf(null))
        assertEquals(OrbLook.palettes.size, OrbLook.palettes.map { it.id }.toSet().size)
    }

    @Test
    fun `sizes are in order and unknown means medium`() {
        assertTrue(OrbLook.sizeDip("small") < OrbLook.sizeDip("medium") && OrbLook.sizeDip("medium") < OrbLook.sizeDip("large"))
        assertEquals(OrbLook.sizeDip("medium"), OrbLook.sizeDip("huge"))
        assertEquals(OrbLook.sizeDip("medium"), OrbLook.sizeDip(null))
    }

    @Test
    fun `speed and glow are clamped and garbage becomes one`() {
        assertEquals(0.5f, OrbLook.speedOf(0.0)); assertEquals(2f, OrbLook.speedOf(99.0)); assertEquals(1.3f, OrbLook.speedOf(1.3), 0.001f)
        assertEquals(1f, OrbLook.speedOf(Double.NaN)); assertEquals(1f, OrbLook.speedOf(Double.POSITIVE_INFINITY))
        assertEquals(0f, OrbLook.glowOf(-3.0)); assertEquals(2f, OrbLook.glowOf(10.0)); assertEquals(0.4f, OrbLook.glowOf(0.4), 0.001f)
        assertEquals(1f, OrbLook.glowOf(Double.NaN))
    }

    @Test
    fun `a palette loop starts on its first colour, hits each one and comes back without a jump`() {
        val p = OrbLook.paletteOf("siri")
        assertEquals(p.a, p.sample(0f))
        assertEquals(p.b.r, p.sample(1f / 3).r, 0.001f)
        assertEquals(p.c.g, p.sample(2f / 3).g, 0.001f)
        assertEquals(p.a, p.sample(1f))
        assertEquals(p.sample(0.25f), p.sample(1.25f))
        assertEquals(p.sample(0.9f).b, p.sample(-0.1f).b, 0.001f)
        val near = p.sample(0.4999f); val far = p.sample(0.5001f)
        assertTrue(abs(near.r - far.r) < 0.01f && abs(near.b - far.b) < 0.01f)
    }

    @Test
    fun `a tiny negative position is the start of the loop and a NaN one does not poison the colour`() {
        val p = OrbLook.paletteOf("siri")
        assertEquals(p.a, p.sample(-1e-9f))
        assertEquals(p.a, p.sample(Float.NaN))
    }

    @Test
    fun `the fake voice is repeatable, quiet and has pauses`() {
        var max = 0f; var silent = 0; var n = 0
        var t = 0.0
        while (t < 20) {
            val v = FakeVoice.level(t)
            assertEquals(v, FakeVoice.level(t))
            max = maxOf(max, v); if (v < 0.005f) silent++; n++
            t += 0.01
        }
        assertTrue(max in 0.15f..0.36f, "$max")
        assertTrue(silent > n / 5, "a speaker pauses between syllables")
    }
}
