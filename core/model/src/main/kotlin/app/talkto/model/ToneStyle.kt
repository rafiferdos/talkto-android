package app.talkto.model

/**
 * How a sentence looks when the model heard a tone in it: a solid background in the tone's colour, text that reads on it
 * (white or ink, whichever has the better contrast) and an emoji pinned to the sentence. Calm, no tone and anything unknown are plain (null).
 * Emoji and hues follow the desktop app's tone table; the backgrounds are solid, so each was picked to give 4.5:1 text contrast.
 */
object ToneStyle {
    data class Look(val emoji: String, val bg: Rgb, val fg: Rgb)

    private val WHITE = Rgb(1f, 1f, 1f)

    private fun hex(rgb: Int) = Rgb((rgb shr 16 and 0xFF) / 255f, (rgb shr 8 and 0xFF) / 255f, (rgb and 0xFF) / 255f)

    private fun mix(a: Rgb, b: Rgb, t: Float) = Rgb(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t)

    private fun look(emoji: String, bg: Int, theme: String = HIGHLIGHTER): Look {
        val base = hex(bg)
        // Highlighter keeps the bright colour; Deep darkens it (white text); Chalk is the same hue washed toward white (ink text).
        val b = when (theme) { DEEP -> mix(base, Rgb(0f, 0f, 0f), 0.5f); CHALK -> mix(base, WHITE, 0.55f); else -> base }
        val fg = if (ToneColors.contrast(b, WHITE) >= ToneColors.contrast(b, ToneColors.INK)) WHITE else ToneColors.INK
        return Look(emoji, b, fg)
    }

    private val base: List<Triple<String, String, Int>> = listOf(
        Triple("Angry", "😠", 0xD92D2D),
        Triple("Shouting", "📢", 0xC62020),
        Triple("Annoyed", "😤", 0xF26B1D),
        Triple("Laughing", "😂", 0xFFD43B),
        Triple("Happy", "😊", 0x34C77B),
        Triple("Excitement", "🤩", 0xFF9A2E),
        Triple("Surprised", "😮", 0xE0509B),
        Triple("Sad", "😢", 0x3B6FE0),
        Triple("Fearful", "😨", 0x7A5AE6),
        Triple("Disgusted", "🤢", 0x9BBF2E),
        Triple("Whispering", "🤫", 0xB9B4FF),
        Triple("Rushed", "⏩", 0xFFBE3D),
        Triple("Slow", "🐢", 0x4FC3F7),
    )

    const val HIGHLIGHTER = "highlighter"
    const val DEEP = "deep"
    const val CHALK = "chalk"
    /** The ways the tone backgrounds can look, in the order Settings lists them. */
    val themes = listOf(HIGHLIGHTER, DEEP, CHALK)

    private val tables: Map<String, Map<String, Look>> = themes.associateWith { th -> base.associate { (name, emoji, hex) -> name to look(emoji, hex, th) } }

    val tones: Set<String> get() = tables.getValue(HIGHLIGHTER).keys

    /** The editor lens paints a tone as its colour at this alpha over the ground (docs/design/0.7.md, section 12: every tone keeps 4.5:1 with `onSurface` text up to 0.46). */
    const val UNDERLAY_ALPHA = 0.40f

    /** What the ground looks like under a tone's underlay: the Highlighter colour at [UNDERLAY_ALPHA] over [ground]. Null for no tone. */
    fun underlay(tone: String?, ground: Rgb): Rgb? = of(tone, HIGHLIGHTER)?.let { mix(ground, it.bg, UNDERLAY_ALPHA) }

    fun of(tone: String?, theme: String = HIGHLIGHTER): Look? = tables[theme]?.get(tone) ?: tables.getValue(HIGHLIGHTER)[tone]
}
