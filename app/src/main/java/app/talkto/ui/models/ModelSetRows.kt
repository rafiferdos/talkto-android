package app.talkto.ui.models

import app.talkto.R
import app.talkto.meeting.MeetingModels
import app.talkto.model.AutoProfile
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModels
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelSet
import app.talkto.speech.CleanupPacks
import app.talkto.speech.LanguageEar
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeakerPacks
import app.talkto.ui.settings.SettingsRepository

/** The three things a model is chosen for, and the two small ones the Notetaker needs beside them. */
enum class ModelJob(val label: Int) { English(R.string.models_job_english), Bangla(R.string.models_job_bangla), Writing(R.string.models_job_writing), Helper(R.string.models_job_helper) }

/** One model of a set or of a short list; [id] is its pack. */
data class ModelPart(val job: ModelJob, val id: String, val name: String, val mb: Int, val installed: Boolean)

/** [noWriter]: the set has a writing model, but this phone has too little memory for it, so it is left out. */
data class ModelSetRow(val set: ModelSet, val parts: List<ModelPart>, val inUse: Boolean, val recommended: Boolean, val noWriter: Boolean) {
    val missing get() = parts.filter { !it.installed }
    val mbLeft get() = missing.sumOf { it.mb }
}

/** What is chosen for one job ([now] is null when nothing is) and the short list to change it from. */
data class ModelJobRow(val job: ModelJob, val now: ModelPart?, val options: List<ModelPart>)

/** The sets and the three choices, read from the settings and written back to them. It keeps nothing itself. */
class ModelSetChoice(private val store: ModelStore, private val settings: SettingsRepository, private val downloads: ModelDownloads) {
    private val meeting = MeetingModels(store, settings)
    private val total get() = CleanupHardware.totalMb

    private fun part(job: ModelJob, id: String) = packInfo(id).let { (name, mb) -> ModelPart(job, id, name, mb, store.isInstalled(id)) }
    private fun writer(set: ModelSet) = set.writer?.let { CleanupModels.find(it) }?.takeIf { meeting.fits(it) }
    private fun parts(set: ModelSet) = listOfNotNull(part(ModelJob.English, set.english), part(ModelJob.Bangla, set.bangla), writer(set)?.let { part(ModelJob.Writing, CleanupPacks.idOf(it)) }) + helpers()
    fun helpers() = listOf(part(ModelJob.Helper, SpeakerPacks.ID), part(ModelJob.Helper, LanguageEar.MODEL))

    private fun uses(set: ModelSet) = AutoProfile.of(store.autoProfile) == AutoProfile.Manual && store.chosen(false) == set.english && store.chosen(true) == set.bangla && writer(set).let { it == null || it.id == settings.cleanupModel }

    /** The sets this phone can run, the recommended one first. */
    fun sets(): List<ModelSetRow> {
        val best = ModelSet.recommended(total, settings.language)
        return ModelSet.entries.filter { it.hearsOn(total) || it == best }.filter { it != ModelSet.Biggest || writer(it) != null }.sortedBy { it != best }
            .map { ModelSetRow(it, parts(it), uses(it), it == best, it.writer != null && writer(it) == null) }
    }

    fun jobs(): List<ModelJobRow> {
        fun hearing(job: ModelJob, all: List<String>, now: String?) = ModelJobRow(job, now?.let { part(job, it) }, (all + listOfNotNull(now)).distinct().filter { it == now || ModelCatalog.find(it)?.let { m -> app.talkto.model.AutoProfiles.memoryMb(m) <= total / 2 } == true }.map { part(job, it) })
        val writers = ModelSet.entries.mapNotNull { writer(it) }.map { it.id } + "qwen3:0.6b"
        val writes = CleanupModels.find(settings.cleanupModel)?.id
        return listOf(
            hearing(ModelJob.English, ModelSet.entries.map { it.english }, chosen(false)), hearing(ModelJob.Bangla, ModelSet.entries.map { it.bangla }, chosen(true)),
            ModelJobRow(ModelJob.Writing, writes?.let { part(ModelJob.Writing, "cleanup:$it") }, (writers + listOfNotNull(writes)).distinct().map { part(ModelJob.Writing, "cleanup:$it") }),
        )
    }
    /** For Bangla a model that hears both languages may do both; with Auto on it is what Auto takes. */
    private fun chosen(bangla: Boolean): String? = if (AutoProfile.of(store.autoProfile) != AutoProfile.Manual) store.active(if (bangla) "bn" else "en").ifEmpty { null }
        else store.chosen(bangla) ?: if (bangla) store.selected?.takeIf { ModelCatalog.find(it)?.bangla == true } else null

    /** One tap: all three choices are set, and what is missing is downloaded one after another. */
    fun use(row: ModelSetRow) {
        store.choose(row.set.english, false); store.choose(row.set.bangla, true)
        settings.cleanupModel = writer(row.set)?.id ?: "auto"
        downloads.start(row.missing.map { it.id })
    }
    fun use(p: ModelPart) {
        when (p.job) { ModelJob.English -> store.choose(p.id, false); ModelJob.Bangla -> store.choose(p.id, true); ModelJob.Writing -> settings.cleanupModel = p.id.removePrefix("cleanup:"); ModelJob.Helper -> Unit }
        if (!p.installed) downloads.start(p.id)
        store.touch()
    }
}
