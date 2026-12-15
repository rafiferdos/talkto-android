package app.talkto.model

/** What this phone has, as far as picking a model cares. */
data class HardwareProfile(val totalMb: Int, val availMb: Int)

/** The "Auto" choice: the best model for this phone that can run in this build (the desktop's rules, over the models that are really available). */
object AutoPick {
    /**
     * With [preferTone] it is the Kitten model that hears emotion (English only), when the phone can hold it; otherwise, or for other languages,
     * the first available of the fast accurate models. [available] says which models this build can run; Kitten Small is the fallback.
     */
    fun speech(hw: HardwareProfile, preferTone: Boolean, language: String, available: (ModelInfo) -> Boolean = ModelCatalog::isSupported): String {
        val order: List<String> = when {
            language != "en" -> if (hw.totalMb >= 4096) listOf("parakeet", "qwen3-asr", "whisper-small") else listOf("whisper-small", "parakeet")
            preferTone && hw.totalMb >= 3072 -> listOf(EngineModels.SMALL)
            hw.totalMb >= 4096 -> listOf("parakeet", "whisper-base-en", EngineModels.SMALL)
            hw.totalMb >= 2048 -> listOf("whisper-base-en", EngineModels.SMALL)
            else -> listOf("whisper-tiny-en", EngineModels.TINY)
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
    /** Memory the model needs, in MB, from its catalogue text ("1.6 GB", "900 MB"); 2 GB when it cannot be read. */
    fun memoryMb(m: ModelInfo): Int {
        val r = Regex("""([\d.]+)\s*(GB|MB)""", RegexOption.IGNORE_CASE).find(m.memory) ?: return 2000
        val v = r.groupValues[1].toDoubleOrNull() ?: return 2000
        return (if (r.groupValues[2].equals("GB", true)) v * 1024 else v).toInt()
    }

    /**
     * The model Auto uses right now, among those downloaded and runnable here, or null when there is none (the caller keeps the user's choice).
     * Models need 30% headroom over free memory; if none fits, the smallest is used. Quality takes the largest that fits (more parameters hear more),
     * Speed the smallest download that still senses tone, else the smallest. A tone-sensing model wins a tie in both. Language other than English
     * keeps only models that list more than English.
     */
    fun pick(profile: AutoProfile, hw: HardwareProfile, language: String, installed: Set<String>, available: (ModelInfo) -> Boolean = ModelCatalog::isSupported): String? {
        if (profile == AutoProfile.Manual) return null
        val all = ModelCatalog.all.filter { it.id in installed && available(it) && (language == "en" || (it.languageCount ?: 1) > 1) }
        if (all.isEmpty()) return null
        val fits = all.filter { memoryMb(it) * 1.3 <= hw.availMb }.ifEmpty { listOf(all.minBy { memoryMb(it) }) }
        return when (profile) {
            AutoProfile.Quality -> fits.maxWith(compareBy<ModelInfo>({ memoryMb(it) }, { if (it.tones) 1 else 0 }))
            else -> (fits.filter { it.tones }.ifEmpty { fits }).minWith(compareBy<ModelInfo>({ it.downloadMb }, { memoryMb(it) }))
        }.id
    }
}

/** What the Models page can order by. Speed and accuracy are left out until they are measured on the phone. */
enum class RankBy { Recommended, Size, Languages }

enum class ModelFilter { All, Downloaded, EnglishOnly, ManyLanguages, SensesTone, Under500Mb }

object ModelRanking {
    fun matches(m: ModelInfo, filter: ModelFilter, installed: Set<String>): Boolean = when (filter) {
        ModelFilter.Downloaded -> m.id in installed
        ModelFilter.EnglishOnly -> m.languageCount == 1
        ModelFilter.ManyLanguages -> (m.languageCount ?: 0) >= 20
        ModelFilter.SensesTone -> m.tones
        ModelFilter.Under500Mb -> m.downloadMb in 1..499
        ModelFilter.All -> true
    }

    /** Recommended keeps the catalogue's own order but puts models this build can run first; Size is smallest first (unknown sizes last); Languages is most first (unknown last). Ties by name. */
    fun order(models: List<ModelInfo>, by: RankBy, available: (ModelInfo) -> Boolean = ModelCatalog::isSupported): List<ModelInfo> = when (by) {
        RankBy.Recommended -> models.withIndex().sortedWith(compareBy({ !available(it.value) }, { it.index })).map { it.value }
        RankBy.Size -> models.sortedWith(compareBy<ModelInfo>({ it.downloadMb <= 0 }, { it.downloadMb }).thenBy { it.name.lowercase() })
        RankBy.Languages -> models.sortedWith(compareBy<ModelInfo>({ it.languageCount == null }, { -(it.languageCount ?: 0) }).thenBy { it.name.lowercase() })
    }

    /** The chip that crowns the best model on a criterion ("Smallest download"); null for Recommended. */
    fun crown(by: RankBy): String? = when (by) { RankBy.Size -> "Smallest download"; RankBy.Languages -> "Most languages"; RankBy.Recommended -> null }
}
