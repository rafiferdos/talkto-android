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

    private fun look(emoji: String, bg: Int): Look {
        val b = hex(bg)
        val fg = if (ToneColors.contrast(b, WHITE) >= ToneColors.contrast(b, ToneColors.INK)) WHITE else ToneColors.INK
        return Look(emoji, b, fg)
    }

    private val table: Map<String, Look> = mapOf(
        "Angry" to look("😠", 0xD92D2D),
        "Shouting" to look("📢", 0xC62020),
        "Annoyed" to look("😤", 0xF26B1D),
        "Laughing" to look("😂", 0xFFD43B),
        "Happy" to look("😊", 0x34C77B),
        "Excitement" to look("🤩", 0xFF9A2E),
        "Surprised" to look("😮", 0xE0509B),
        "Sad" to look("😢", 0x3B6FE0),
        "Fearful" to look("😨", 0x7A5AE6),
        "Disgusted" to look("🤢", 0x9BBF2E),
        "Whispering" to look("🤫", 0xB9B4FF),
        "Rushed" to look("⏩", 0xFFBE3D),
        "Slow" to look("🐢", 0x4FC3F7),
    )

    val tones: Set<String> get() = table.keys

    fun of(tone: String?): Look? = table[tone]
}
