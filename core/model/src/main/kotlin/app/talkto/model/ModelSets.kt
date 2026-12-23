package app.talkto.model

/**
 * The ready-made sets on the Models page: one model that hears English (and the rest), one that hears Bangla, and one that writes (tidying, Refine and
 * meeting notes). Chosen by measurement: English and Bangla errors in docs/results/english-eval.md and bangla-eval.md, writing in meeting-eval.md.
 */
enum class ModelSet(val id: String, val english: String, val bangla: String, val writer: String?) {
    Everyday("everyday", "parakeet-v2", "indic-bn", "gemma4:e2b"),
    Light("light", "canary-180m", "fastconformer-bn", null),
    Feelings("feelings", EngineModels.SMALL, "indic-bn", "gemma4:e2b"),
    Many("many", "whisper-turbo", "indic-bn", "gemma4:e2b"),
    Biggest("biggest", "parakeet-v2", "indic-bn", "gemma4:e4b");

    /** Its larger speech model takes no more than half the phone's memory. */
    fun hearsOn(totalMb: Int) = memoryMb <= totalMb / 2
    private val memoryMb get() = maxOf(AutoProfiles.memoryMb(ModelCatalog.find(english)!!), AutoProfiles.memoryMb(ModelCatalog.find(bangla)!!))

    companion object {
        /** The one shown first: Everyday where it leaves three quarters of the memory alone, a language other than English and Bangla needs Many. */
        fun recommended(totalMb: Int, language: String): ModelSet = when {
            language !in setOf("en", "bn", "auto") && Many.hearsOn(totalMb) -> Many
            Everyday.memoryMb <= totalMb / 4 -> Everyday
            else -> Light
        }
    }
}
