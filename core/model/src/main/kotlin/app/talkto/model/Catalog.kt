package app.talkto.model

/**
 * One speech-to-text model the engine can download (the same list as the desktop app).
 * @param id the app's id for this card; @param engine the name the engine knows it by (a second precision of one model shares it);
 * @param precision the precision the app requests; @param downloadMb size on disk in MiB;
 * @param memory peak memory while loaded as the engine reports it for CPU (blank when not stated); @param tones emits emotion, delivery, emphasis, pauses and sounds;
 * @param languageCount how many languages the model card states (null when it does not say); @param plainJson the runner refuses "verbose_json" (Qwen3).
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
    val languageCount: Int? = null,
    val engine: String = id,
    val plainJson: Boolean = false,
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
            "No licence stated by the authors", tones = false, languageCount = 9),
        ModelInfo("kitten-asr-small-enhanced", "Kitten Small", "kitten-asr", "int4", 583, "1.6 GB",
            "Recommended. Senses how you said it: emotion, delivery, emphasis, pauses and sounds like sighs.",
            "English first; the model card also lists Spanish, German, Italian, French, Russian.",
            "No licence stated by the authors", tones = true, languageCount = 6),
        ModelInfo("kitten-asr-medium-enhanced", "Kitten Medium", "kitten-asr", "int4", 1395, "3.1 GB",
            "A little more accurate than Small, about twice as slow. Same tone sensing.",
            "English first; see the model card for others.",
            "No licence stated by the authors", tones = true),
        ModelInfo("parakeet", "Parakeet v3", "gguf-asr", "q4_k", 364, "",
            "NVIDIA's Parakeet TDT 0.6B v3 (4-bit): fast, adds punctuation and capitals itself, 25 European languages. Plain text, no tone.",
            "25 European languages.", "CC-BY-4.0", tones = false, languageCount = 25),
        ModelInfo("parakeet-q8", "Parakeet v3 (high quality)", "gguf-asr", "q8_0", 637, "",
            "Parakeet v3 with less compression. Same speed class.",
            "25 European languages.", "CC-BY-4.0", tones = false, languageCount = 25, engine = "parakeet"),
        ModelInfo("qwen3-asr", "Qwen3 ASR", "gguf-asr", "q4_k", 511, "",
            "Alibaba's Qwen3-ASR 0.6B (4-bit): 30 languages, finds the language itself. Plain text, no tone.",
            "30 languages.", "Apache-2.0", tones = false, languageCount = 30, plainJson = true),
        ModelInfo("qwen3-asr-q8", "Qwen3 ASR (high quality)", "gguf-asr", "q8_0", 803, "",
            "Qwen3 ASR with less compression. Same 30 languages.",
            "30 languages.", "Apache-2.0", tones = false, languageCount = 30, plainJson = true, engine = "qwen3-asr"),
        ModelInfo("whisper-turbo", "Whisper Turbo", "whisper", "q4_k", 475, "",
            "OpenAI's Whisper large-v3-turbo (4-bit): the widest language coverage and very accurate, but slow on a phone CPU. Plain text.",
            "About 99 languages.", "MIT", tones = false, languageCount = 99),
        ModelInfo("whisper-turbo-q8", "Whisper Turbo (high quality)", "whisper", "q8_0", 834, "",
            "Whisper Turbo with less compression. Same languages, slower.",
            "About 99 languages.", "MIT", tones = false, languageCount = 99, engine = "whisper-turbo"),
        ModelInfo("whisper-tiny-en", "Whisper Tiny (English)", "whisper", "q5_1", 30, "",
            "Tiny English dictation for old phones. Smallest download here; least accurate.", "English only.", "MIT", tones = false, languageCount = 1),
        ModelInfo("whisper-base-en", "Whisper Base (English)", "whisper", "q5_1", 56, "",
            "Small English dictation, quick; fine for short notes.", "English only.", "MIT", tones = false, languageCount = 1),
        ModelInfo("whisper-small-en", "Whisper Small (English)", "whisper", "q5_1", 181, "",
            "Balanced English dictation; more accurate than the multilingual Small of the same size.", "English only.", "MIT", tones = false, languageCount = 1),
        ModelInfo("whisper-small", "Whisper Small", "whisper", "q5_1", 181, "",
            "Whisper Small in about 99 languages, in a small download.", "About 99 languages.", "MIT", tones = false, languageCount = 99),
        ModelInfo("whisper-medium", "Whisper Medium", "whisper", "q5_0", 514, "",
            "Accurate Whisper in about 99 languages; between Small and Large v3 in size.", "About 99 languages.", "MIT", tones = false, languageCount = 99),
        ModelInfo("whisper-large-v3", "Whisper Large v3", "whisper", "q5_0", 1031, "",
            "OpenAI's biggest Whisper, 99 languages. Most accurate Whisper, very slow on a phone.", "About 99 languages.", "MIT", tones = false, languageCount = 99),
        ModelInfo("distil-whisper-large-v35", "Distil-Whisper Large v3.5", "whisper", "f16", 1449, "",
            "Distilled Whisper Large v3, English only. The file is uncompressed (f16).", "English only.", "MIT", tones = false, languageCount = 1),
        ModelInfo("indic-conformer", "IndicConformer", "indic", "q8_0", 0, "",
            "AI4Bharat's multilingual model for Indian languages. Plain text.",
            "Indian languages.", "MIT", tones = false),
        ModelInfo("indic-conformer-nemo-hi", "IndicConformer Hindi", "indic", "f32", 0, "2.8 GB",
            "AI4Bharat's Hindi-only model. Plain text.",
            "Hindi.", "MIT", tones = false, languageCount = 1),
    )

    fun find(id: String?): ModelInfo? = all.firstOrNull { it.id == id }

    /** The precision to request for a model; Kitten's int4 for anything unknown. */
    fun precisionOf(id: String): String = find(id)?.precision ?: "int4"

    /** "verbose_json" asks for segments and annotations; Qwen3 refuses it (no timestamp support), so it gets plain "json". */
    fun responseFormatOf(id: String): String = if (find(id)?.plainJson == true) "json" else "verbose_json"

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
