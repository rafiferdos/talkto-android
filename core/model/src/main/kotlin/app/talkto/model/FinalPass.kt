package app.talkto.model

/**
 * While you speak, each sentence is heard on its own, without the words around it. After Stop the same model can hear the whole recording once more, which is
 * more accurate in English (docs/results/english-eval.md: 1 to 3 points of word error). Only in English: on the K50i IndicConformer lost the first word of a
 * Bangla clip heard whole that it had right sentence by sentence, and no other language was measured.
 * Not for a model that senses tone: its marks were made sentence by sentence, and one hearing of the whole clip would replace them (never measured).
 */
object FinalPass {
    const val MAX_WAIT_MS = 2_500L
    /** Past this a model is given the clip in chunks again, so nothing is gained. Whisper takes 30 s at most. */
    const val MAX_CLIP_MS = 28_000

    /** [language] is the setting ("en", "bn", "auto"). [audioMs] of speech took this phone [spentMs] while recording; one [sentences] long clip was already heard whole. */
    fun worthIt(language: String, tones: Boolean, clipMs: Int, sentences: Int, audioMs: Long, spentMs: Long): Boolean =
        language == "en" && !tones && sentences > 1 && clipMs <= MAX_CLIP_MS && audioMs > 0 && clipMs * spentMs / audioMs <= MAX_WAIT_MS

    /** The second hearing replaces the live text unless it lost words: a model that gives up half way must not cost the user what was already written. */
    fun believe(live: String, whole: String): Boolean = words(whole) * 10 >= words(live) * 8

    private fun words(s: String) = s.split(Regex("""\s+""")).count { it.isNotBlank() }
}
