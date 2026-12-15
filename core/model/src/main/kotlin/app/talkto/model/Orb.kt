package app.talkto.model

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

enum class OrbMode { Idle, Listening, Thinking }

/** An RGB colour with channels 0..1, as the GPU wants it. */
data class Rgb(val r: Float, val g: Float, val b: Float) {
    companion object {
        fun lerp(a: Rgb, b: Rgb, t: Float) = Rgb(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t)
    }
}

/** The orb's colour for a tone the speech model detected. Everything else is the default aurora teal. */
object OrbTone {
    val DEFAULT = Rgb(0.36f, 1.00f, 0.78f)

    fun tint(tone: String?): Rgb = when (tone) {
        "Happy" -> Rgb(1.00f, 0.85f, 0.35f)
        "Excitement" -> Rgb(1.00f, 0.60f, 0.25f)
        "Surprised" -> Rgb(1.00f, 0.55f, 0.85f)
        "Angry", "Shouting" -> Rgb(1.00f, 0.30f, 0.30f)
        "Annoyed" -> Rgb(1.00f, 0.45f, 0.30f)
        "Disgusted" -> Rgb(0.60f, 0.85f, 0.30f)
        "Fearful" -> Rgb(0.60f, 0.50f, 1.00f)
        "Sad" -> Rgb(0.35f, 0.55f, 1.00f)
        "Laughing" -> Rgb(0.80f, 1.00f, 0.40f)
        "Rushed" -> Rgb(1.00f, 0.75f, 0.30f)
        "Slow" -> Rgb(0.35f, 0.80f, 1.00f)
        "Whispering" -> Rgb(0.75f, 0.70f, 1.00f)
        else -> DEFAULT   // Calm, no tone, or anything unknown
    }

    /** The bright core colour of the rim: the tint pulled most of the way to white. */
    fun hot(tint: Rgb) = Rgb.lerp(tint, Rgb(1f, 1f, 1f), 0.75f)
}

/**
 * The orb's motion, apart from the drawing. Feed it the time step, the mode and the raw microphone level; read back the smoothed
 * numbers the shader uses: fast attack and slow release on the voice, an impulse that fades, a colour that eases to the detected
 * tone, and a stiller orb when the user turned animations off. Pure maths, so it is tested on the JVM.
 */
class OrbDynamics {
    private var defaultTint = OrbTone.DEFAULT
    private var targetTint = OrbTone.DEFAULT
    private var toneTarget = 0f

    /** 0..1: how strongly a detected tone colours the animation. */
    var toneMix = 0f; private set
    /** 0..1: how hard the rim crackles (voice-driven when listening, steady when thinking). */
    var level = 0f; private set
    /** 0..1: an impulse (a tap, a finished transcript) that fades by itself. */
    var surge = 0f; private set
    /** 0..1: the intro (the rim unfolds, the dust is revealed top to bottom). */
    var intro = 0f; private set
    /** 0..1: how strongly the dust swirls (thinking). */
    var swirl = 0f; private set
    var tint = OrbTone.DEFAULT; private set

    /** Plays the intro again (the orb has just appeared). */
    fun restart() { intro = 0f; surge = 0f; level = 0f; swirl = 0f; toneMix = 0f }

    /** Settles to a calm, fully drawn orb at once (before the animation is switched off, so a still picture is never caught mid-spike). */
    fun rest() { level = 0f; surge = 0f; swirl = 0f; intro = 1f }

    fun pulse(amount: Float = 1f) { surge = maxOf(surge, amount.coerceIn(0f, 1f)) }

    /** Eases the colour toward a tone's tint; null (or a calm, unknown tone) goes back to the default colour. */
    fun setTone(tone: String?) {
        val real = OrbTone.tint(tone) != OrbTone.DEFAULT
        targetTint = if (real) OrbTone.tint(tone) else defaultTint
        toneTarget = if (real) 1f else 0f
    }

    /** The colour when no tone is heard. It eases there, or jumps with [snap]. */
    fun setDefaultTint(newTint: Rgb, snap: Boolean = false) {
        val toneActive = toneTarget > 0
        defaultTint = newTint
        if (!toneActive) targetTint = newTint
        if (snap) tint = targetTint
    }

    fun step(dt: Double, mode: OrbMode, rawLevel: Float, reducedMotion: Boolean = false) {
        // One NaN (a 0/0 in a level normaliser) would stick in every smoothed value for good, so it is read as 0.
        val t = (if (dt.isFinite()) dt else 0.0).coerceIn(0.0, 0.25)
        val raw = if (rawLevel.isFinite()) rawLevel else 0f
        intro = if (reducedMotion) 1f else minOf(1.0, intro + t / INTRO_SECONDS).toFloat()

        var target = when (mode) {
            OrbMode.Listening -> sqrt((raw * 3f).coerceIn(0f, 1f))
            OrbMode.Thinking -> 0.38f
            OrbMode.Idle -> 0f
        }
        if (reducedMotion) target *= 0.3f
        level = approach(level, target, t, if (target > level) 0.04 else 0.25)

        surge = if (reducedMotion) 0f else approach(surge, 0f, t, 0.5)
        swirl = approach(swirl, if (mode == OrbMode.Thinking && !reducedMotion) 1f else 0f, t, 0.4)
        tint = Rgb.lerp(tint, targetTint, 1f - exp(-t / 0.35).toFloat())
        toneMix = approach(toneMix, toneTarget, t, 0.35)
    }

    /** Exponential approach to a target with time constant tau (seconds), independent of the frame rate. */
    private fun approach(value: Float, target: Float, dt: Double, tau: Double): Float =
        value + (target - value) * (1f - exp(-dt / tau).toFloat())

    companion object { const val INTRO_SECONDS = 2.2 }
}

/** Three colours the floating animation is painted with. [sample] walks round them in a loop, so a slow drift never jumps. */
data class OrbPalette(val id: String, val name: String, val a: Rgb, val b: Rgb, val c: Rgb) {
    /** A colour on the loop A -> B -> C -> A. x is in turns (1 = once round); any value, also negative, is fine. */
    fun sample(x: Float): Rgb {
        val xf = if (x.isFinite()) x else 0f
        var f = xf - floor(xf)
        if (f >= 1f) f = 0f   // a tiny negative x rounds f up to exactly 1: that is the start of the loop, not its end
        val s = f * 3f
        val i = floor(s).toInt()
        var t = s - i
        t = t * t * (3f - 2f * t)   // ease, so each colour lingers a little
        return when (i) { 0 -> Rgb.lerp(a, b, t); 1 -> Rgb.lerp(b, c, t); else -> Rgb.lerp(c, a, t) }
    }
}

/** What the user can choose for the orb, and how a stored (possibly hand-edited) value is read back. */
object OrbLook {
    const val STRANDS = "strands"
    const val GLASS_ORB = "orb"
    const val CAPSULE = "capsule"

    val palettes: List<OrbPalette> = listOf(
        OrbPalette("siri", "Siri", Rgb(1.00f, 0.28f, 0.72f), Rgb(0.22f, 0.85f, 1.00f), Rgb(0.58f, 0.42f, 1.00f)),
        OrbPalette("spectrum", "Spectrum", Rgb(1.00f, 0.52f, 0.28f), Rgb(0.40f, 0.90f, 1.00f), Rgb(0.28f, 0.42f, 1.00f)),
        OrbPalette("aurora", "Aurora", Rgb(0.36f, 1.00f, 0.78f), Rgb(0.55f, 1.00f, 0.45f), Rgb(0.60f, 0.50f, 1.00f)),
        OrbPalette("sunset", "Sunset", Rgb(1.00f, 0.34f, 0.36f), Rgb(1.00f, 0.68f, 0.26f), Rgb(0.90f, 0.36f, 0.90f)),
        OrbPalette("ocean", "Ocean", Rgb(0.20f, 0.60f, 1.00f), Rgb(0.30f, 0.92f, 0.90f), Rgb(0.50f, 0.50f, 1.00f)),
        OrbPalette("mono", "Mono", Rgb(0.96f, 0.96f, 1.00f), Rgb(0.70f, 0.76f, 0.92f), Rgb(0.86f, 0.86f, 0.96f)),
    )

    data class Size(val id: String, val name: String, val dip: Int)
    val sizes = listOf(Size("small", "Small", 80), Size("medium", "Medium", 104), Size("large", "Large", 136))

    fun visualOf(id: String?): String = if (id == STRANDS || id == GLASS_ORB || id == CAPSULE) id else STRANDS
    fun paletteOf(id: String?): OrbPalette = palettes.firstOrNull { it.id == id } ?: palettes[0]
    fun sizeDip(id: String?): Int = sizes.firstOrNull { it.id == id }?.dip ?: sizes[1].dip

    /** Animation speed multiplier, 0.5..2 (NaN or infinity becomes 1). */
    fun speedOf(v: Double): Float = if (v.isFinite()) v.coerceIn(0.5, 2.0).toFloat() else 1f

    /** Glow multiplier, 0..2 (NaN or infinity becomes 1). */
    fun glowOf(v: Double): Float = if (v.isFinite()) v.coerceIn(0.0, 2.0).toFloat() else 1f
}

/** A pretend microphone: syllables with pauses. Pure and repeatable, so a settings preview and tests share it. */
object FakeVoice {
    /** The raw 0..~0.35 level a quiet speaker would give at time t seconds. */
    fun level(t: Double): Float {
        val syllables = maxOf(0.0, sin(t * 9)) * (0.5 + 0.5 * sin(t * 1.7))
        val texture = 0.6 + 0.4 * (0.5 + 0.5 * sin(t * 37.3 + kotlin.math.cos(t * 11)))
        return (syllables * 0.35 * texture).toFloat()
    }
}

/** One of the orb looks the user can choose in Settings > Animation. [source] says who draws it, for the licence page. */
data class OrbStyle(val id: String, val name: String, val source: String)

object OrbStyles {
    const val DEFAULT = "strands"

    val all: List<OrbStyle> = listOf(
        OrbStyle("strands", "Strands", "talkto"),
        OrbStyle("metaballs", "Metaballs", "Mirage"),
        OrbStyle("mesh", "Mesh", "Mirage"),
        OrbStyle("smoke", "Smoke ring", "Mirage"),
        OrbStyle("pulse", "Pulse", "Mirage"),
        OrbStyle("blob", "Blob", "Mirage"),
        OrbStyle("sphere", "Sphere", "Mirage"),
        OrbStyle("ripple", "Ripple", "Mirage"),
        OrbStyle("orbits", "Orbits", "Kraft"),
        OrbStyle("globe", "Globe", "Kraft"),
        OrbStyle("rubik", "Cube", "Kraft"),
        OrbStyle("wave", "Wave", "Kraft"),
        OrbStyle("web", "Web", "Kraft"),
        OrbStyle("braid", "Braid", "Kraft"),
        OrbStyle("ribbon", "Ribbon", "Kraft"),
        OrbStyle("ring", "Ring", "Kraft"),
        OrbStyle("morph", "Morph", "Kraft"),
    )

    fun of(id: String?): OrbStyle = all.firstOrNull { it.id == id } ?: all[0]

    /** Mirage looks are drawn by a shader and need Android 13; older phones get Strands. */
    fun needsShader(s: OrbStyle) = s.source == "Mirage"
}
