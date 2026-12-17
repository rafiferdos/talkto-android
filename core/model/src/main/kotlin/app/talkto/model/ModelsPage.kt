package app.talkto.model

import kotlin.math.ln

/** The language switch on the Models page (0.7 P10). [setting] is the Settings value it stands for. */
enum class ModelLanguage(val key: String, val label: String) {
    English("en", "English"), Bangla("bn", "বাংলা"), All("all", "All"),
    Spanish("es", "Español"), French("fr", "Français"), German("de", "Deutsch"), Russian("ru", "Русский"), Ukrainian("uk", "Українська"),
    Arabic("ar", "العربية"), Chinese("zh", "中文"), Cantonese("yue", "粵語"), Japanese("ja", "日本語"), Korean("ko", "한국어"), Vietnamese("vi", "Tiếng Việt");

    fun matches(m: ModelInfo): Boolean = this == All || m.covers(key)

    companion object {
        /** The switch position for a Settings language ("en", "bn", "auto" or any other code, which shows everything). */
        fun of(setting: String): ModelLanguage = when (setting) { "en" -> English; "bn" -> Bangla; else -> All }
    }
}

/** One bar on a card: [fill] 0..1 (null = not measured, the track stays empty) and the number in words. */
data class Meter(val fill: Float?, val text: String)

/**
 * The three meters of a model card. Longer is better for accuracy and speed; the size bar is simply longer for a bigger download. A number is only
 * shown when it was measured: the English figures on the PC with 40 LibriSpeech clips, the Bangla ones by `scripts/eval-bangla.ps1` (P10).
 * Nothing here is a phone number: a phone figure appears only when "Measure on this phone" produced it, and says so.
 */
object ModelMeters {
    private const val NOT_MEASURED = "not measured"
    private const val WER_CAP = 20.0   // a model this wrong has an empty bar
    private const val CER_CAP = 20.0
    private const val FLEURS_CAP = 40.0   // the harder clips behind enWer
    private const val SPEED_CAP = 60.0
    private const val SIZE_CAP_MB = 2_000.0

    /** Whether the card speaks about Bangla: the Bangla switch, or a model that cannot do English at all. */
    fun bangla(m: ModelInfo, lang: ModelLanguage): Boolean = lang == ModelLanguage.Bangla || (!m.english && m.bangla)

    fun accuracy(m: ModelInfo, lang: ModelLanguage): Meter =
        if (bangla(m, lang)) m.bnCer?.let { Meter(clamp(1 - it / CER_CAP), "%.1f %% CER (PC, Bangla)".format(it)) } ?: Meter(null, NOT_MEASURED)
        else m.wer?.let { Meter(clamp(1 - it / WER_CAP), "%.1f %% WER (PC)".format(it)) }
            ?: m.enWer?.let { Meter(clamp(1 - it / FLEURS_CAP), "%.1f %% WER (PC, FLEURS)".format(it)) } ?: Meter(null, NOT_MEASURED)

    fun speed(m: ModelInfo, lang: ModelLanguage, phone: Map<String, ModelMeasure> = emptyMap()): Meter {
        phone[m.id]?.let { return Meter(fillOfSpeed(it.rtfx), "%.1fx real time (this phone)".format(it.rtfx)) }
        val x = (if (bangla(m, lang)) m.bnRtfx else m.pcRtfx) ?: return Meter(null, NOT_MEASURED)
        return Meter(fillOfSpeed(x), "%.1fx real time (PC)".format(x))
    }

    fun size(m: ModelInfo): Meter =
        if (m.downloadMb <= 0) Meter(null, NOT_MEASURED)
        else Meter(clamp(m.downloadMb / SIZE_CAP_MB), if (m.downloadMb >= 1024) "%.2f GB".format(m.downloadMb / 1024.0) else "${m.downloadMb} MB")

    /** Speed is logarithmic: 0.4x and 4x are as far apart as 4x and 40x. */
    private fun fillOfSpeed(x: Double) = clamp(ln(1 + x) / ln(1 + SPEED_CAP))
    private fun clamp(v: Double): Float = v.coerceIn(0.0, 1.0).toFloat()
}

/** The purpose sections of the Models page, in page order. */
enum class ModelSection(val key: String) { Best("best"), Tone("tone"), Tiny("tiny"), Small("small"), More("more") }

object ModelSections {
    /** The models a search box keeps: every word must be in the name, the languages or the description. */
    fun search(models: List<ModelInfo>, query: String): List<ModelInfo> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        return if (words.isEmpty()) models else models.filter { m -> "${m.name} ${m.languages} ${m.blurb}".lowercase().let { text -> words.all { it in text } } }
    }

    /** A model may use about half the phone's memory while it runs; the rest is Android, the app and the cleanup model. */
    private fun fits(m: ModelInfo, hw: HardwareProfile, phone: Map<String, ModelMeasure>) = AutoProfiles.memoryMb(m, phone) <= hw.totalMb / 2

    /**
     * Every model once: **Best for you** (the first three of the recommended order for the language that fit this phone's memory), **Senses tone**,
     * **Tiny** (at most 100 MB), **Small and fast** (under 500 MB), and **More models** for the rest and for models whose runner is not in this build.
     * Empty sections are left out. For Bangla the recommended order is the lowest measured character error.
     */
    fun of(
        models: List<ModelInfo>, lang: ModelLanguage, hw: HardwareProfile, phone: Map<String, ModelMeasure> = emptyMap(),
        available: (ModelInfo) -> Boolean = ModelCatalog::isSupported,
    ): Map<ModelSection, List<ModelInfo>> {
        val ordered = ModelRanking.order(models.filter(lang::matches), RankBy.Recommended, available, language = lang.key, phone = phone, totalMb = hw.totalMb)
        val best = ordered.filter { available(it) && fits(it, hw, phone) }.take(3).ifEmpty { ordered.filter(available).take(1) }
        var left = ordered - best.toSet()
        val tone = left.filter { it.tones && available(it) }
        left = left - tone.toSet()
        val tiny = left.filter { it.tiny && available(it) }
        left = left - tiny.toSet()
        val small = left.filter { it.downloadMb in 1..499 && available(it) }
        val more = left - small.toSet()
        return linkedMapOf(ModelSection.Best to best, ModelSection.Tone to tone, ModelSection.Tiny to tiny, ModelSection.Small to small, ModelSection.More to more).filterValues { it.isNotEmpty() }
    }
}
