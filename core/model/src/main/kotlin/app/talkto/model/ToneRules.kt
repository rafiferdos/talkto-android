package app.talkto.model

/**
 * Which of the engine's tone tags are believed. Kitten writes a tag for whatever it guesses, and one guessed word used to colour a whole
 * sentence. A stretch of words keeps its emotion only when it is long enough to be a real mood, and a note's mood must cover enough of
 * the words. Deliveries (whispering, slow, rushed...) need a longer stretch than emotions. "Everything" keeps every tag as the engine wrote it.
 */
data class ToneRules(
    val enabled: Boolean = true,
    /** Fewest words an emotion stretch needs to be kept. */
    val minEmotionWords: Int = 1,
    /** Fewest words a delivery stretch needs to be kept. */
    val minDeliveryWords: Int = 1,
    /** Share of all the words the winning tone must cover to name the mood (0 to 1). */
    val minShare: Float = 0f,
) {
    /** The tokens with every stretch that is too short or too thin put back to plain; all of them when tones are switched off. */
    fun apply(tokens: List<ToneToken>): List<ToneToken> {
        if (tokens.none { it.emotion != null || it.delivery != null }) return tokens
        if (!enabled) return tokens.map { if (it.emotion != null || it.delivery != null) it.copy(emotion = null, delivery = null) else it }
        if (minEmotionWords <= 1 && minDeliveryWords <= 1) return tokens
        val a = pass(tokens, { it.emotion }, { it.copy(emotion = null) }, minEmotionWords)
        return pass(a, { it.delivery }, { it.copy(delivery = null) }, minDeliveryWords)
    }

    private fun pass(tokens: List<ToneToken>, get: (ToneToken) -> String?, clear: (ToneToken) -> ToneToken, min: Int): List<ToneToken> {
        if (min <= 1) return tokens
        val out = tokens.toMutableList()
        var run = ArrayList<Int>()
        var runTone: String? = null
        var words = 0
        fun flush() { if (runTone != null && words < min) for (i in run) out[i] = clear(out[i]); run = ArrayList(); words = 0 }
        for ((i, t) in tokens.withIndex()) {
            if (t.kind != ToneKind.Text || t.text.isBlank()) continue   // pauses and sounds do not break a stretch
            val tone = get(t)
            if (tone != runTone) { flush(); runTone = tone }
            if (tone != null) { run += i; words += t.text.split(Regex("""\s+""")).count { it.isNotEmpty() } }
        }
        flush()
        return out
    }

    companion object {
        val Everything = ToneRules()
        val Balanced = ToneRules(minEmotionWords = 3, minDeliveryWords = 5, minShare = 0.4f)
        val Strict = ToneRules(minEmotionWords = 5, minDeliveryWords = 8, minShare = 0.6f)

        /** "strict", "balanced" or "everything". */
        fun of(sensitivity: String?, enabled: Boolean = true): ToneRules {
            val base = when (sensitivity) { "strict" -> Strict; "everything" -> Everything; else -> Balanced }
            return base.copy(enabled = enabled)
        }

        /**
         * What the app uses when it reads an annotated transcript. The app sets it from Settings at start; it begins as [Everything]
         * so that a plain JVM test sees the engine's tags exactly as written.
         */
        @Volatile var current: ToneRules = Everything
    }
}
