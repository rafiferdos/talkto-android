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
    /** Word errors in percent on 40 LibriSpeech clips, measured on the desktop PC (English, CPU). The same model family, not always the same file. */
    val wer: Double? = null,
    /** Speed on that PC, times faster than real time. Only a reference: this phone's own number (see ModelMeasure) wins when it exists. */
    val pcRtfx: Double? = null,
    /** Hears Bengali (Bangla). */
    val bangla: Boolean = false,
    /** False for a model that cannot do English at all (the Bengali-only ones). */
    val english: Boolean = true,
    /** Run on the real phone (the Vivo X200). Every sherpa-onnx model so far was only run on the emulator. */
    val phoneTested: Boolean = false,
    /** Bangla accuracy measured on the PC by `scripts/eval-bangla.ps1` (FLEURS bn_in test, 150 clips, sherpa-onnx 2.0.4, CPU, 4 threads): character and word error in percent, and times faster than real time. Null until measured; `docs/results/bangla-eval.md` has the run. */
    val bnCer: Double? = null,
    val bnWer: Double? = null,
    val bnRtfx: Double? = null,
    /** English word error in percent on 40 FLEURS en_us clips (`scripts/eval-bangla.ps1 -Lang en`); harder than the LibriSpeech clips behind [wer], so not comparable with it. */
    val enWer: Double? = null,
    /** ISO codes of the languages it is offered under, space separated; "*" for a model of very many languages. Empty: English only (plus Bangla when [bangla]). */
    val langs: String = "",
) {
    /**
     * English word error in percent, to compare models with. The two sets of clips are not equally hard: the models measured on both do 0.1 to 2.1 points worse on
     * the FLEURS clips ([enWer]), so a model known only from the other set ([wer]) is counted 1.5 worse. Null when neither was measured.
     */
    val englishError: Double? get() = enWer ?: wer?.plus(1.5)

    /** A download of at most 100 MB. */
    val tiny: Boolean get() = downloadMb in 1..100

    /** Whether the model is offered for the language code [code] ("es", "ja"...). */
    fun covers(code: String): Boolean = when (code) {
        "en" -> english
        "bn" -> bangla
        else -> langs == "*" || code in langs.split(' ')
    }

    /** Whether the model can be used for [language] at all: English and Bangla are enforced (Kitten cannot hear Bangla); for any other setting every model may try. */
    fun hears(language: String): Boolean = language !in setOf("en", "bn") || speaks(language)

    /** Whether the model is worth offering for a language setting: "en", "bn" or "auto" (any model that lists more than one language). */
    fun speaks(language: String): Boolean = when (language) {
        "en" -> english
        "bn" -> bangla
        else -> (languageCount ?: 1) > 1
    }
}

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
    /** Runners compiled into this build. A model whose runner is not here is listed but cannot be downloaded. */
    val supportedRunners: Set<String> = setOf("kitten-asr", "sherpa")

    private val first: List<ModelInfo> = listOf(
        ModelInfo("kitten-asr-tiny", "Kitten Tiny", "kitten-asr", "int4", 339, "1.0 GB",
            "The smallest and fastest. Plain text only: no tone, emotion or sound tags.",
            "English first; the model card also lists French, German, Spanish, Italian, Dutch, Polish, Portuguese, Russian.",
            "No licence stated by the authors", langs = "en fr de es it nl pl pt ru", tones = false, languageCount = 9, wer = 8.11, pcRtfx = 13.01, phoneTested = true),
        ModelInfo("kitten-asr-small-enhanced", "Kitten Small", "kitten-asr", "int4", 583, "1.6 GB",
            "Recommended for English with tone. Senses how you said it: emotion, delivery, emphasis, pauses and sounds like sighs.",
            "English first; the model card also lists Spanish, German, Italian, French, Russian.",
            "No licence stated by the authors", langs = "en es de it fr ru", tones = true, languageCount = 6, wer = 6.64, pcRtfx = 6.02, phoneTested = true),
        ModelInfo("kitten-asr-medium-enhanced", "Kitten Medium", "kitten-asr", "int4", 1395, "3.1 GB",
            "A little more accurate than Small, about twice as slow. Same tone sensing.",
            "English first; see the model card for others.",
            "No licence stated by the authors", langs = "en", tones = true, wer = 5.90, pcRtfx = 2.61, phoneTested = true),
        ModelInfo("parakeet-v3", "Parakeet v3", "sherpa", "int8", 640, "1.1 GB",
            "NVIDIA's Parakeet TDT 0.6B v3: very fast and accurate, writes punctuation and capitals itself, 25 European languages. Plain text.",
            "25 European languages.", "CC-BY-4.0", langs = "en es fr de it pt nl pl ru uk", enWer = 5.6, tones = false, languageCount = 25, wer = 3.54, pcRtfx = 20.58),
        ModelInfo("whisper-large-v3", "Whisper Large v3", "sherpa", "int8", 1693, "",
            "OpenAI's biggest Whisper: the most accurate Whisper and about 99 languages, but a heavy download, slow on a phone, and it needs several GB of free memory (not measured here). Plain text.",
            "About 99 languages.", "MIT", langs = "*", tones = false, languageCount = 99, wer = 3.69, pcRtfx = 0.40),
        ModelInfo("whisper-turbo", "Whisper Turbo", "sherpa", "int8", 989, "1.8 GB",
            "Whisper large-v3-turbo: close to Large v3 in accuracy, much faster, about 99 languages. Plain text.",
            "About 99 languages.", "MIT", langs = "*", enWer = 5.1, tones = false, languageCount = 99, wer = 4.57, pcRtfx = 0.64),
        ModelInfo("qwen3-asr", "Qwen3 ASR", "sherpa", "int8", 941, "1.8 GB",
            "Alibaba's Qwen3-ASR 0.6B: accurate, 30 languages, finds the language itself. Plain text.",
            "30 languages (no Bengali).", "Apache-2.0", langs = "en zh ja ko es fr de ru ar vi", tones = false, languageCount = 30, plainJson = true, wer = 3.83, pcRtfx = 7.59),
        ModelInfo("whisper-medium", "Whisper Medium", "sherpa", "int8", 902, "2.3 GB",
            "Accurate Whisper in about 99 languages; between Small and Large in size.", "About 99 languages.", "MIT", langs = "*", tones = false, languageCount = 99, wer = 6.34, pcRtfx = 0.66),
        ModelInfo("whisper-small", "Whisper Small", "sherpa", "int8", 358, "1.2 GB",
            "Whisper Small in about 99 languages, in a small download.", "About 99 languages.", "MIT", langs = "*", enWer = 7.5, tones = false, languageCount = 99, wer = 7.37, pcRtfx = 2.10),
        ModelInfo("whisper-tiny", "Whisper Tiny", "sherpa", "int8", 99, "0.5 GB",
            "The smallest Whisper, about 99 languages, for old phones. Least accurate.", "About 99 languages.", "MIT", langs = "*", tones = false, languageCount = 99),
        ModelInfo("sense-voice", "SenseVoice", "sherpa", "int8", 228, "0.5 GB",
            "Alibaba's SenseVoice: very fast, also names the mood (happy, sad, angry...) of what you said. Chinese, English, Japanese, Korean, Cantonese.",
            "5 languages.", "Model licence of FunAudioLLM", langs = "zh en ja ko yue", enWer = 6.4, tones = true, languageCount = 5),
        ModelInfo("indic-bn", "IndicConformer Bangla", "sherpa", "int8", 189, "0.5 GB",
            "AI4Bharat's IndicConformer for Bangla, made for Indian languages: the most accurate Bangla model measured here. No punctuation, no English.",
            "Bangla only.", "MIT (AI4Bharat)", tones = false, languageCount = 1, bangla = true, english = false, bnCer = 4.05, bnWer = 15.77, bnRtfx = 29.7),
        ModelInfo("fastconformer-bn", "FastConformer Bangla", "sherpa", "int8", 132, "",
            "A NeMo FastConformer trained for Bangla and converted to int8: the second most accurate Bangla model measured here, the fastest of them, and smaller than IndicConformer. No punctuation, no English.",
            "Bangla only.", "CC-BY-4.0 (SayedShaun; converted by Sporer)", tones = false, languageCount = 1, bangla = true, english = false, bnCer = 4.82, bnWer = 18.77, bnRtfx = 55.8),
        ModelInfo("omnilingual-300m", "Omnilingual 300M", "sherpa", "int8", 349, "0.8 GB",
            "Meta's Omnilingual ASR: over 1,600 languages, Bangla included, in a small download. Middle of the field for Bangla in the check made here. No punctuation.",
            "1,600+ languages.", "Apache-2.0", langs = "*", tones = false, languageCount = 1600, bangla = true, bnCer = 9.05, bnWer = 34.97, bnRtfx = 9.0),
        ModelInfo("omnilingual-1b", "Omnilingual 1B", "sherpa", "int8", 985, "1.4 GB",
            "The bigger Omnilingual: clearly better with Bangla than the 300M one, 3x the size, and still behind the Bangla-only models. No punctuation.",
            "1,600+ languages.", "Apache-2.0", langs = "*", tones = false, languageCount = 1600, bangla = true, bnCer = 6.33, bnWer = 26.24, bnRtfx = 3.7),
        ModelInfo("dolphin-small", "Dolphin Small", "sherpa", "int8", 239, "0.7 GB",
            "DataoceanAI's Dolphin: 40 Asian languages including Bangla, and Chinese dialects. The least accurate for Bangla in the check made here, so choose it for its other languages; not for English.",
            "40 Asian languages.", "Apache-2.0", langs = "zh ja ko vi th id ar bn", english = false, tones = false, languageCount = 40, bangla = true, bnCer = 12.78, bnWer = 35.11, bnRtfx = 26.8),
        ModelInfo("bangla-vosk", "Bangla Vosk (live)", "sherpa", "int8", 90, "0.4 GB",
            "A small streaming Bangla model from Alpha Cephei: the smallest download of the Bangla models and accurate for its size, but a small model, so noisy rooms may trip it. No punctuation, no English.",
            "Bangla only.", "Apache-2.0", tones = false, languageCount = 1, bangla = true, english = false, bnCer = 7.29, bnWer = 21.94, bnRtfx = 41.0),
    )

    val all: List<ModelInfo> = first + MoreModels.all

    fun find(id: String?): ModelInfo? = all.firstOrNull { it.id == id }

    /** The precision to request for a model; Kitten's int4 for anything unknown. */
    fun precisionOf(id: String): String = find(id)?.precision ?: "int4"

    /** "verbose_json" asks for segments and annotations; Qwen3 refuses it (no timestamp support), so it gets plain "json". */
    fun responseFormatOf(id: String): String = if (find(id)?.plainJson == true) "json" else "verbose_json"

    fun isSupported(m: ModelInfo): Boolean = m.runner in supportedRunners

    /** Plain-words reason a model cannot be downloaded in this build, or null if it can. */
    fun unavailableReason(m: ModelInfo): String? = if (isSupported(m)) null else "Not available in this version yet. Its engine runner is not built into this release."
}
