package app.talkto.model

/** What this phone has, as far as picking a model cares. */
data class HardwareProfile(val totalMb: Int, val availMb: Int)

/** Speed and memory of a model measured on this phone with the bundled clip ("Measure on this phone"). They replace the PC reference numbers. */
data class ModelMeasure(
    val rtfx: Double, val peakMb: Int,
    /** Word error (English clips) and character error (Bangla clips) in percent; null when the model was not scored on that language. */
    val wer: Double? = null, val cer: Double? = null,
    val backend: String = "cpu", val appVersion: String = "", val date: String = "",
)

/** The "Auto" choice: the best model for this phone that can run in this build. */
object AutoPick {
    /**
     * With [preferTone] it is the Kitten model that hears emotion (English only), when the phone can hold it. Bangla gets the Bangla models, other
     * languages the multilingual ones. [available] says which models this build can run; Kitten Small is the fallback.
     */
    fun speech(hw: HardwareProfile, preferTone: Boolean, language: String, available: (ModelInfo) -> Boolean = ModelCatalog::isSupported): String {
        val order: List<String> = when {
            // Bangla: the lowest measured character-error rate among the models this phone can hold (a model may use a quarter of its RAM).
            language == "bn" -> ModelCatalog.all.filter { it.bangla && AutoProfiles.memoryMb(it) <= hw.totalMb / 4 }.sortedBy { it.bnCer ?: 999.0 }.map { it.id }.ifEmpty { listOf("bangla-vosk") }
            language != "en" -> if (hw.totalMb >= 4096) listOf("parakeet-v3", "whisper-turbo", "whisper-small") else listOf("whisper-small", "whisper-tiny")
            preferTone && hw.totalMb >= 3072 -> listOf(EngineModels.SMALL)
            hw.totalMb >= 4096 -> listOf("parakeet-v3", EngineModels.SMALL)
            hw.totalMb >= 2048 -> listOf(EngineModels.SMALL, EngineModels.TINY)
            else -> listOf(EngineModels.TINY)
        }
        return order.firstOrNull { id -> ModelCatalog.find(id)?.let(available) == true } ?: EngineModels.SMALL
    }
}

/** How "Auto" weighs the downloaded models: the most accurate one that fits free memory, or the fastest. */
enum class AutoProfile(val key: String) {
    Manual("manual"), Quality("quality"), Speed("speed");
    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Manual }
}

object AutoProfiles {
    /** Downloaded for the Notetaker, which only asks it "Bangla or English?": far too weak to write a dictation unless the user picks it. */
    val HELPERS = setOf("whisper-tiny")

    /**
     * Memory the model needs, in MB: measured on this phone when [phone] has it, else the catalogue text ("1.6 GB"), else an estimate from the
     * download size (the weights plus the runtime), else 2 GB.
     */
    fun memoryMb(m: ModelInfo, phone: Map<String, ModelMeasure> = emptyMap()): Int {
        phone[m.id]?.let { return it.peakMb }
        val r = Regex("""([\d.]+)\s*(GB|MB)""", RegexOption.IGNORE_CASE).find(m.memory)
        if (r != null) {
            val v = r.groupValues[1].toDoubleOrNull()
            if (v != null) return (if (r.groupValues[2].equals("GB", true)) v * 1024 else v).toInt()
        }
        return if (m.downloadMb > 0) (m.downloadMb * 2 + 300) else 2000
    }

    /**
     * The model Auto uses right now, among those downloaded and runnable here, or null when there is none (the caller keeps the user's choice).
     * Models need 30% headroom over free memory; if none fits, the smallest is used. Quality takes the lowest word-error rate (for Bangla the lowest
     * measured character-error rate), then a model that hears tone; Speed takes the fastest, then the smallest download.
     * Only models that speak the language setting count.
     */
    fun pick(
        profile: AutoProfile, hw: HardwareProfile, language: String, installed: Set<String>,
        available: (ModelInfo) -> Boolean = ModelCatalog::isSupported, phone: Map<String, ModelMeasure> = emptyMap(),
    ): String? {
        if (profile == AutoProfile.Manual) return null
        val all = ModelCatalog.all.filter { it.id in installed && it.id !in HELPERS && available(it) && it.speaks(language) }
        if (all.isEmpty()) return null
        val fits = all.filter { memoryMb(it, phone) * 1.3 <= hw.availMb }.ifEmpty { listOf(all.minBy { memoryMb(it, phone) }) }
        // Benchmarked on this phone beats PC figures, but only when every candidate was: the two are not comparable.
        if (profile == AutoProfile.Quality && fits.all { scored(it, language, phone) }) return fits.maxBy { PhoneScore.of(phone.getValue(it.id), hw.totalMb).value }.id
        return when (profile) {
            AutoProfile.Quality ->
                if (language == "bn") fits.minBy { it.bnCer ?: 999.0 }
                else fits.minWith(compareBy<ModelInfo>({ it.englishError ?: 50.0 }, { if (it.tones) 0 else 1 }))
            else -> fits.maxWith(compareBy<ModelInfo>({ ModelRanking.speedOf(it, phone) ?: 0.0 }, { -it.downloadMb }))
        }.id
    }

    private fun scored(m: ModelInfo, language: String, phone: Map<String, ModelMeasure>) =
        phone[m.id]?.let { if (language == "bn") it.cer != null else it.wer != null } == true
}

/** What the Models page can order by (the desktop's list). Recommended is the average position over speed, accuracy and memory. */
enum class RankBy { Recommended, Speed, Accuracy, Memory, Size, Languages }

enum class ModelFilter { All, Downloaded, EnglishOnly, ManyLanguages, SensesTone, Under500Mb, Bangla }

object ModelRanking {
    fun matches(m: ModelInfo, filter: ModelFilter, installed: Set<String>): Boolean = when (filter) {
        ModelFilter.Downloaded -> m.id in installed
        ModelFilter.EnglishOnly -> m.languageCount == 1 && m.english
        ModelFilter.ManyLanguages -> (m.languageCount ?: 0) >= 20
        ModelFilter.SensesTone -> m.tones
        ModelFilter.Under500Mb -> m.downloadMb in 1..499
        ModelFilter.Bangla -> m.bangla
        ModelFilter.All -> true
    }

    /** Times faster than real time: this phone's measurement when there is one, else the PC reference. */
    fun speedOf(m: ModelInfo, phone: Map<String, ModelMeasure>): Double? = phone[m.id]?.rtfx ?: m.pcRtfx

    /** Peak memory in MB: measured on this phone, else the catalogue's figure for the model; null when neither exists. */
    fun memoryOf(m: ModelInfo, phone: Map<String, ModelMeasure>): Int? = phone[m.id]?.peakMb ?: AutoProfiles.memoryMb(m).takeIf { m.memory.isNotBlank() }

    /** 1-based positions for a criterion; models that tie share a position (1, 1, 3). Models without a value get none. */
    fun positions(models: List<ModelInfo>, value: (ModelInfo) -> Double?, higherIsBetter: Boolean): Map<String, Int> {
        val known = models.mapNotNull { m -> value(m)?.let { m.id to it } }
        val sorted = known.sortedBy { if (higherIsBetter) -it.second else it.second }
        val out = HashMap<String, Int>()
        for ((i, e) in sorted.withIndex()) out[e.first] = if (i > 0 && sorted[i - 1].second == e.second) out.getValue(sorted[i - 1].first) else i + 1
        return out
    }

    /**
     * Order for the Models page. Models that speak [language] come first. Speed, Accuracy and Memory sort by that one criterion (unknown last);
     * Recommended averages a model's positions over the criteria it has, needing at least two of the three, the others go last in catalogue order.
     * For Bangla, Recommended is the lowest measured Bangla character-error rate. Size is smallest first, Languages most first; ties by name.
     */
    fun order(
        models: List<ModelInfo>, by: RankBy, available: (ModelInfo) -> Boolean = ModelCatalog::isSupported,
        language: String = "en", phone: Map<String, ModelMeasure> = emptyMap(), totalMb: Int = 0,
    ): List<ModelInfo> {
        val speed = positions(models, { speedOf(it, phone) }, true)
        val acc = positions(models, { it.englishError }, false)
        val mem = positions(models, { memoryOf(it, phone)?.toDouble() }, false)
        val rest: Comparator<ModelInfo> = when (by) {
            RankBy.Recommended -> if (language == "bn") compareBy({ it.bnCer ?: 999.0 }) else compareBy {
                val p = listOfNotNull(speed[it.id], acc[it.id], mem[it.id])
                if (p.size >= 2) p.average() else 1000.0
            }
            RankBy.Speed -> compareBy({ speed[it.id] ?: 1000 })
            RankBy.Accuracy -> compareBy({ acc[it.id] ?: 1000 })
            RankBy.Memory -> compareBy({ mem[it.id] ?: 1000 })
            RankBy.Size -> compareBy<ModelInfo>({ it.downloadMb <= 0 }, { it.downloadMb })
            RankBy.Languages -> compareBy<ModelInfo>({ it.languageCount == null }, { -(it.languageCount ?: 0) })
        }
        val index = models.withIndex().associate { it.value.id to it.index }
        // Recommended: what scored well on this phone leads, best score first.
        val good: (ModelInfo) -> Int = { m -> phone[m.id]?.takeIf { by == RankBy.Recommended && totalMb > 0 }?.let { PhoneScore.of(it, totalMb) }?.takeIf { it.accuracyMeasured && it.value >= 50 }?.value ?: 0 }
        return models.sortedWith(compareBy<ModelInfo>({ !available(it) }, { !it.speaks(language) && language != "en" }, { -good(it) }).then(rest).thenBy { index[it.id] ?: 0 }.thenBy { it.name.lowercase() })
    }

    /** The chips that crown a model ("Fastest", "Most accurate"...): the model that is first on a criterion, plus "Senses tone" and "Bangla". */
    fun crowns(m: ModelInfo, models: List<ModelInfo>, phone: Map<String, ModelMeasure> = emptyMap()): List<String> = buildList {
        if (positions(models, { speedOf(it, phone) }, true)[m.id] == 1) add("Fastest")
        if (positions(models, { it.englishError }, false)[m.id] == 1) add("Most accurate")
        if (positions(models, { memoryOf(it, phone)?.toDouble() }, false)[m.id] == 1) add("Lightest")
        if (m.downloadMb > 0 && models.filter { it.downloadMb > 0 }.minOf { it.downloadMb } == m.downloadMb) add("Smallest download")
        if (m.tones) add("Senses tone")
        if (m.bangla) add("Bangla")
    }
}
