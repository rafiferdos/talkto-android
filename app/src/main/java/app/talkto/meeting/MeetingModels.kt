package app.talkto.meeting

import app.talkto.R
import app.talkto.model.AutoProfile
import app.talkto.model.AutoProfiles
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.MeetingGate
import app.talkto.model.CleanupModels
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelSet
import app.talkto.speech.CleanupPacks
import app.talkto.speech.LanguageEar
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeakerPacks
import app.talkto.ui.settings.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Which models a meeting uses. Chosen by measurement (docs/results/meeting-eval.md); every one of them can be missing, and the meeting then does without it. */
@Singleton
class MeetingModels @Inject constructor(private val store: ModelStore, private val settings: SettingsRepository) {
    /** What the notetaker works best with, in the order it is needed; [mb] is the download. */
    data class Wanted(val packId: String, val name: String, val mb: Int, val installed: Boolean, /** What it does, a string resource. */ val job: Int)

    val changes get() = store.changes
    fun speakersReady() = store.isInstalled(SpeakerPacks.ID)
    fun languageReady() = store.isInstalled(LanguageEar.MODEL)

    /** The speech model for one language, or null when none that hears it is downloaded. */
    fun speech(language: String): String? = store.active(language).ifEmpty {
        val installed = ModelCatalog.all.map { it.id }.filter { store.isInstalled(it) && ModelCatalog.find(it)!!.hears(language) }.toSet()
        AutoProfiles.pick(AutoProfile.Quality, store.hardware(), language, installed, phone = store.measures())
    }?.takeIf { store.isInstalled(it) }

    /** A lighter model for the same language, for when [than] keeps failing. */
    fun lighterSpeech(language: String, than: String): String? = ModelCatalog.all.filter { store.isInstalled(it.id) && it.hears(language) && it.downloadMb < (ModelCatalog.find(than)?.downloadMb ?: 0) }.maxByOrNull { it.downloadMb }?.id

    fun speechNeedMb(id: String): Int = store.measures()[id]?.peakMb ?: ModelCatalog.find(id)?.let { AutoProfiles.memoryMb(it) } ?: 1000

    private fun installed(m: CleanupModel) = store.isInstalled(CleanupPacks.idOf(m))
    fun file(m: CleanupModel) = java.io.File(store.packDir(CleanupPacks.idOf(m))!!, m.file)
    private fun ready(id: String) = CleanupModels.find(id)?.takeIf(::installed)

    /** The writing model of the Models page, when it is one that was measured on meetings and this phone can run it. */
    private fun writer() = CleanupModels.find(settings.cleanupModel)?.takeIf { it.id in SUMMARY && fits(it) }
    /** The summary right after the meeting. */
    fun quick(): CleanupModel? = writer()?.takeIf(::installed) ?: ready(QUICK) ?: ready(BIG)
    /** The better one for when the phone is free; null when it is off, not downloaded, the same as [quick], or too big for this phone ever to run beside other apps. */
    fun better(): CleanupModel? = when (val b = settings.meetingBetter) { "off" -> null; "auto" -> ready(BIG); else -> ready(b) }?.takeIf { it.id != quick()?.id && fits(it) }
    fun fits(m: CleanupModel) = MeetingGate.fits(needMb(m), settings.meetingKeepFreeMb, CleanupHardware.totalMb)

    fun wanted(language: String = settings.meetingLanguage): List<Wanted> = buildList {
        val set = ModelSet.recommended(CleanupHardware.totalMb, settings.language)
        add(Wanted(SpeakerPacks.ID, "Nemotron 3 Diarization", 65, speakersReady(), R.string.meeting_job_speakers))
        for (l in if (language == "mix") listOf("en", "bn") else listOf(language)) {
            // the model of the Models page first, also while it is still to be downloaded; a set's own when nothing was ever chosen
            val have = speech(l); val id = have ?: store.chosen(l == "bn")?.takeIf { ModelCatalog.find(it)?.hears(l) == true } ?: if (l == "bn") set.bangla else set.english
            ModelCatalog.find(id)?.let { add(Wanted(id, it.name, it.downloadMb, have != null, if (l == "bn") R.string.meeting_job_bangla else R.string.meeting_job_english)) }
        }
        if (language == "mix") ModelCatalog.find(LanguageEar.MODEL)?.let { add(Wanted(it.id, it.name, it.downloadMb, languageReady(), R.string.meeting_job_language)) }
        // a phone that could never run it is not asked to download it
        (quick() ?: writer() ?: CleanupModels.find(QUICK)!!.takeIf(::fits))?.let { add(Wanted(CleanupPacks.idOf(it), it.name, it.downloadMb, quick() != null, R.string.meeting_job_quick)) }
    }

    companion object {
        const val QUICK = "gemma4:e2b"
        const val BIG = "gemma4:e4b"
        val SUMMARY = listOf(QUICK, BIG)
        const val SPEAKERS_MB = 300
        /** How much less memory the K50i had available while the model worked (docs/results/meeting-eval.md), rounded up. */
        fun needMb(m: CleanupModel): Int = when (m.id) { QUICK -> 2_200; BIG -> 4_000; else -> m.needMb }
    }
}
