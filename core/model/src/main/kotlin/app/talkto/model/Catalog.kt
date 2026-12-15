package app.talkto.model

/**
 * One speech-to-text model the engine can download.
 * @param id the engine's model name; @param precision the precision the app requests;
 * @param downloadMb size on disk in MiB (the desktop's measured figure; the Models page uses exact byte counts from M7 on);
 * @param memory peak memory while loaded as the engine reports it for CPU; @param tones emits emotion, delivery, emphasis, pauses and sounds.
 */
data class ModelInfo(
    val id: String,
    val name: String,
    val runner: String,
    val precision: String,
    val downloadMb: Int,
    val memory: String,
    val blurb: String,
    val languages: String,
    val license: String,
    val tones: Boolean,
)

object EngineModels {
    const val TINY = "kitten-asr-tiny"
    const val SMALL = "kitten-asr-small-enhanced"
    const val MEDIUM = "kitten-asr-medium-enhanced"

    /** The engine model for a settings value. Older values are "small"/"medium"; newer ones are the model id. Unknown becomes Small. */
    fun fromChoice(choice: String?): String = when {
        choice.equals("medium", ignoreCase = true) -> MEDIUM
        ModelCatalog.find(choice) != null -> choice!!
        else -> SMALL
    }

    /** Short label for the UI ("Kitten Small"); unknown names are shown as they are. */
    fun displayName(engineName: String): String = ModelCatalog.find(engineName)?.name ?: engineName
}

object ModelCatalog {
    /**
     * Runners compiled into this build. A model whose runner is not here is listed but cannot be downloaded.
     * Parakeet, Qwen3 and Whisper join after each one really transcribes on the phone (plan M7b).
     */
    val supportedRunners: Set<String> = setOf("kitten-asr")

    val all: List<ModelInfo> = listOf(
        ModelInfo("kitten-asr-tiny", "Kitten Tiny", "kitten-asr", "int4", 339, "1.0 GB",
            "The smallest and fastest. Plain text only: no tone, emotion or sound tags.",
            "English first; the model card also lists French, German, Spanish, Italian, Dutch, Polish, Portuguese, Russian.",
            "No licence stated by the authors", tones = false),
        ModelInfo("kitten-asr-small-enhanced", "Kitten Small", "kitten-asr", "int4", 583, "1.6 GB",
            "Recommended. Senses how you said it: emotion, delivery, emphasis, pauses and sounds like sighs.",
            "English first; the model card also lists Spanish, German, Italian, French, Russian.",
            "No licence stated by the authors", tones = true),
        ModelInfo("kitten-asr-medium-enhanced", "Kitten Medium", "kitten-asr", "int4", 1395, "3.1 GB",
            "A little more accurate than Small, about twice as slow. Same tone sensing.",
            "English first; see the model card for others.",
            "No licence stated by the authors", tones = true),
        ModelInfo("parakeet", "Parakeet v3", "gguf-asr", "q4_k", 364, "",
            "NVIDIA's Parakeet TDT 0.6B v3 (4-bit): very fast and accurate for English and many European languages. Plain text, no tone.",
            "Many European languages (see the model card).",
            "CC-BY-4.0", tones = false),
        ModelInfo("qwen3-asr", "Qwen3 ASR", "gguf-asr", "q4_k", 511, "",
            "Alibaba's Qwen3-ASR 0.6B (4-bit): broad language coverage. Plain text, no tone.",
            "Many languages (see the model card).",
            "Apache-2.0", tones = false),
        ModelInfo("whisper-turbo", "Whisper Turbo", "whisper", "q4_k", 475, "",
            "OpenAI's Whisper large-v3-turbo (4-bit): the widest language coverage and very accurate, but slow on a phone CPU. Plain text.",
            "About 99 languages (see the model card).",
            "MIT", tones = false),
        ModelInfo("indic-conformer", "IndicConformer", "indic", "q8_0", 0, "",
            "AI4Bharat's multilingual model for Indian languages. Plain text.",
            "Indian languages.",
            "MIT", tones = false),
        ModelInfo("indic-conformer-nemo-hi", "IndicConformer Hindi", "indic", "f32", 0, "2.8 GB",
            "AI4Bharat's Hindi-only model. Plain text.",
            "Hindi.",
            "MIT", tones = false),
    )

    fun find(id: String?): ModelInfo? = all.firstOrNull { it.id == id }

    /** The precision to request for a model; Kitten's int4 for anything unknown. */
    fun precisionOf(id: String): String = find(id)?.precision ?: "int4"

    /** "verbose_json" asks for segments and annotations; Qwen3 refuses it (no timestamp support), so it gets plain "json". */
    fun responseFormatOf(id: String): String = if (id == "qwen3-asr") "json" else "verbose_json"

    fun isSupported(m: ModelInfo): Boolean = m.runner in supportedRunners

    /** Plain-words reason a model cannot be downloaded in this build, or null if it can. */
    fun unavailableReason(m: ModelInfo): String? {
        if (isSupported(m)) return null
        return if (m.runner == "indic") {
            "Not available in this version. It needs a runner that is not built for Android yet, and the Hugging Face pack can be gated."
        } else {
            "Not available in this version yet. Its engine runner is not built into this release."
        }
    }
}
