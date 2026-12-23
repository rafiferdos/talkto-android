package app.talkto.ui.meeting

import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.data.MeetingRepository
import app.talkto.data.TaskRepository
import app.talkto.meeting.MeetingController
import app.talkto.meeting.MeetingModels
import app.talkto.meeting.MeetingProcessor
import app.talkto.meeting.MeetingWork
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingGate
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingMark
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.SpeakerTurn
import app.talkto.model.SummaryItem
import app.talkto.model.SummarySentence
import app.talkto.model.TranscriptionResult
import app.talkto.model.Wav
import app.talkto.speech.CleanupPacks
import app.talkto.speech.LanguageEar
import app.talkto.speech.ModelStore
import app.talkto.speech.Pack
import app.talkto.speech.SherpaPacks
import app.talkto.speech.SpeakerPacks
import app.talkto.speech.SpeechEngine
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.tasks.TaskExtractor
import app.talkto.ui.HomeFixture
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import dagger.Lazy
import java.io.File

/** The real meeting classes over a scratch database, a scratch model store and pretend models. */
class MeetingFixture(val fx: HomeFixture = HomeFixture()) {
    val settings = SettingsRepository(fx.context)
    private val prefs = fx.context.getSharedPreferences("settings", 0)
    private val before = prefs.all.filterKeys { it.startsWith("meeting_") }
    val root = File(fx.context.cacheDir, "meeting-models-${System.nanoTime()}")
    val store = ModelStore(fx.context, root)
    val repo = MeetingRepository(fx.db)
    val tasks = TaskRepository(fx.db)
    private val dictations = DictationRepository(fx.db)

    /** What the engine was asked: the model and the language of every piece. */
    val heard = ArrayList<Pair<String, String?>>()
    var onHear: (Int) -> String = { "Line ${it + 1}." }
    val engine = object : SpeechEngine {
        override suspend fun transcribe(pcm: FloatArray, modelId: String, language: String?, partial: Boolean): TranscriptionResult { engineMb = 1200; val t = onHear(heard.size); heard += modelId to language; return TranscriptionResult(t, t, null, emptyList(), pcm.size / 16000.0) }
        override fun unload() { engineMb = 0 }
    }
    /** What the speech model takes while it is loaded. */
    var engineMb = 0
    val models = MeetingModels(store, settings)
    val processor = MeetingProcessor(repo, fx.files, store, engine, UnavailableLocalCleanup, dictations, settings, models).also { p ->
        p.findSpeakers = { _, _, _ -> listOf(SpeakerTurn(0, 4000, 0), SpeakerTurn(4500, 8000, 1), SpeakerTurn(8500, 12000, 0)) }
        p.ask = { m, prompt, text, _ -> asked += m.id; answer(prompt, text) }
        p.ear = { object : MeetingProcessor.LanguageEarLike { override fun hear(pcm: FloatArray) = languages.removeFirstOrNull() ?: "en"; override fun close() {} } }
    }
    val asked = ArrayList<String>()
    val languages = ArrayDeque<String>()
    var answer: (String, String) -> String = { prompt, _ ->
        when {
            prompt.contains("OVERVIEW") -> "TITLE: The plan\nOVERVIEW: They agreed on the plan [1]. The work starts soon [2]."
            prompt == app.talkto.model.MeetingNotes.checkPrompt() -> "1"
            else -> "DECISION: The plan is agreed [1]\nACTION: Speaker 2 | send the plan | by Friday [2]\nQUESTION: Who pays for it? [3]"
        }
    }
    val voice = VoiceController(fx.context, fx.repo, dictations, fx.files, engine, store, settings, CleanupService(settings, store, UnavailableLocalCleanup))
    var phone = MeetingGate.Phone(9000, 16000, true, 90, false, false, false)
    val work: MeetingWork = MeetingWork(fx.context, repo, fx.files, settings, processor, Lazy { controller }, Lazy { voice }).also { it.phone = { phone } }
    val controller: MeetingController by lazy { MeetingController(fx.context, repo, fx.files, engine, settings, Lazy { voice }, Lazy { work }) }
    val capture by lazy { TaskCapture(voice, TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, ReminderScheduler(fx.context, tasks), dictations, settings) }

    val downloads by lazy { app.talkto.ui.models.ModelDownloads(store) }

    /** A phone with room for the bigger model, whatever the test runs on. */
    private val memoryBefore = app.talkto.model.CleanupHardware.totalMb

    init { fx.context.getSharedPreferences("speech", 0).edit().apply { for (k in listOf("model", "model_next", "model_bn", "model_bn_next", "auto_profile")) remove(k) }.commit()   // the phone's own choices; fx puts them back
        settings.cleanupModel = "auto"; app.talkto.model.CleanupHardware.totalMb = 16_000; settings.meetingKeepFreeMb = 1024; settings.meetingWhen = app.talkto.model.MeetingWhen.QuickThenBetter; settings.meetingBetter = "auto"; settings.meetingKeepAudio = "always"; settings.meetingSummaryLanguage = "auto" }

    fun install(vararg ids: String) { val all: List<Pack> = SherpaPacks.all + CleanupPacks.all + SpeakerPacks.all; for (id in ids) for (name in all.first { it.engineId == id }.sha256.keys) File(store.packDir(id)!!, name).apply { parentFile!!.mkdirs(); writeText("stand-in") } }
    fun installAll() = install(SpeakerPacks.ID, "parakeet-v2", "indic-bn", LanguageEar.MODEL, "cleanup:gemma4:e2b")

    /** A finished recording of [seconds] with a sound in it. */
    fun wav(seconds: Int, name: String = "m"): String {
        val pcm = ByteArray(seconds * Wav.BYTES_PER_SECOND)
        for (i in 0 until pcm.size / 2) { val v = (Math.sin(i / 8.0) * 6000).toInt(); pcm[2 * i] = v.toByte(); pcm[2 * i + 1] = (v shr 8).toByte() }
        fx.files.file("meetings/$name.wav").outputStream().use { it.write(Wav.header(pcm.size)); it.write(pcm) }
        return "meetings/$name.wav"
    }

    fun close() {
        app.talkto.model.CleanupHardware.totalMb = memoryBefore
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("meeting_") }.forEach { remove(it) }; for ((k, v) in before) when (v) { is String -> putString(k, v); is Int -> putInt(k, v); is Boolean -> putBoolean(k, v); is Set<*> -> @Suppress("UNCHECKED_CAST") putStringSet(k, v as Set<String>) } }.commit()
        root.deleteRecursively(); fx.close()
    }

    companion object {
        private fun t(m: Int, s: Int) = (m * 60 + s) * 1000L
        /** A meeting with everything on the page; the lines have fixed ids 1..n. */
        fun sample(): Meeting {
            var id = 0L
            fun l(m: Int, s: Int, len: Int, who: Int, text: String, lang: String = "en") = MeetingLine(++id, t(m, s), t(m, s) + len * 1000L, who, text, lang)
            val lines = listOf(
                l(0, 4, 9, 0, "Okay, everyone is here. Three things today: the launch date, the price, and who writes the help pages."),
                l(0, 15, 12, 1, "On the date, the store review took six days last time. If we send it on the fifth we are safe for the fourteenth."),
                l(0, 29, 5, 0, "Then the launch is on the fourteenth of January. Agreed?"),
                l(0, 35, 2, 2, "Agreed."),
                l(0, 39, 11, 2, "দামটা নিয়ে একটা কথা আছে। ছাত্রদের জন্য আমরা কি আলাদা দাম রাখব?", "bn"),
                l(0, 52, 9, 1, "I don't know yet. We have no numbers on how many students use it."),
                l(1, 3, 8, 0, "Let's leave that open and keep one price for the launch, four ninety nine."),
                l(1, 13, 10, 1, "I'll pull the student numbers from the sign-up form by Thursday."),
                l(1, 25, 9, 2, "আমি হেল্প পেজগুলো লিখে ফেলব, সোমবারের মধ্যে।", "bn"),
                l(1, 36, 12, 0, "Good. One more thing, support mail doubled since the last update, mostly about sign-in. That is worth fixing before the launch."),
                l(1, 50, 7, 1, "The sign-in fix is small, I can look at it this week."),
            )
            val s = MeetingSummary(
                overview = listOf(SummarySentence("The app launches on 14 January at one price, 4.99.", listOf(3, 7)), SummarySentence("Support mail has doubled because of sign-in problems, so that gets fixed first.", listOf(10))),
                items = listOf(
                    SummaryItem(LineKind.Decision, "Launch on 14 January", listOf(3)), SummaryItem(LineKind.Decision, "One price of 4.99 for the launch", listOf(7)),
                    SummaryItem(LineKind.Action, "Pull the student numbers from the sign-up form", listOf(8), "Nadia", "by Thursday"), SummaryItem(LineKind.Action, "Write the help pages", listOf(9), "Imran", "by Monday"),
                    SummaryItem(LineKind.Question, "Should students get their own price?", listOf(5, 6)), SummaryItem(LineKind.Key, "Support mail doubled since the last update, mostly about sign-in", listOf(10)),
                    SummaryItem(LineKind.Action, "Look at the sign-in fix", listOf(11), "Nadia", "this week", maybe = true),
                ), title = "Launch planning", model = "gemma4:e2b", language = "English",
            )
            return Meeting(7, "sample", "Launch planning", createdAt = java.time.LocalDate.of(2026, 12, 16).atTime(10, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), durationMs = t(1, 58), language = "mix",
                status = MeetingStatus.Ready, step = MeetingStep.Done, summary = s, names = mapOf(0 to "Tareq", 1 to "Nadia", 2 to "Imran"), lines = lines, marks = listOf(MeetingMark(1, t(1, 5), "Check the price in other countries")))
        }
    }
}
