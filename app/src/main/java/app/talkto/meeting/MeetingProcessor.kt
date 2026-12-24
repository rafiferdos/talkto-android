package app.talkto.meeting

import app.talkto.cleanup.LiteRtCleanup
import app.talkto.cleanup.LocalCleanup
import app.talkto.cleanup.RoutingLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.data.MeetingRepository
import app.talkto.model.CleanupModel
import app.talkto.model.EngineException
import app.talkto.model.FileStore
import app.talkto.model.Gain
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingNotes
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.MeetingTurns
import app.talkto.model.MeetingWait
import app.talkto.model.MeetingWhen
import app.talkto.model.Segmenter
import app.talkto.model.SpeakerTurn
import app.talkto.model.SummaryItem
import app.talkto.model.WordList
import app.talkto.model.hear
import app.talkto.speech.AudioPack
import app.talkto.speech.LanguageEar
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeakerPacks
import app.talkto.speech.SpeakerTurns
import app.talkto.speech.SpeechEngine
import app.talkto.speech.WavDisk
import app.talkto.ui.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The answer was stopped because something more important needs the phone; the question has to be asked again. */
class AskStopped : Exception("stopped")

/** The work has to wait: the phone has no room right now. Nothing is lost, the step goes on where it was. */
class MeetingWaits(val why: MeetingWait) : Exception(why.name)

/**
 * Turns a recording into a meeting: speakers, words, summary, and the better summary. One model is in memory at a time, everything found is saved at once,
 * and a step that was stopped (or killed) goes on from its last saved piece. A step that keeps killing the app is done with a lighter model, or without one.
 */
@Singleton
class MeetingProcessor @Inject constructor(
    private val repo: MeetingRepository, private val files: FileStore, private val store: ModelStore, private val engine: SpeechEngine, private val local: LocalCleanup,
    private val dictations: DictationRepository, private val settings: SettingsRepository, private val models: MeetingModels,
    private val sounds: app.talkto.speech.SoundTagger? = null,
) {
    /** The language model; tests replace it. */
    internal var ask: suspend (CleanupModel, String, String, Int) -> String = { m, prompt, text, limit -> lite!!.ask(models.file(m), prompt, text, limit) }
    internal var findSpeakers: suspend (File, File, (Double) -> Unit) -> List<SpeakerTurn> = SpeakerTurns::find
    internal var ear: () -> LanguageEarLike = { LanguageEar(store).let { e -> object : LanguageEarLike { override fun hear(pcm: FloatArray) = e.hear(pcm); override fun close() = e.close() } } }
    private val lite: LiteRtCleanup? get() = (local as? RoutingLocalCleanup)?.lite

    interface LanguageEarLike : java.io.Closeable { fun hear(pcm: FloatArray): String }

    /** Works on [id] until it is done. [gate] is asked before every heavy piece with the memory it needs and throws [MeetingWaits] when the phone has no room. */
    suspend fun run(id: Long, gate: suspend (Meeting, Int) -> Unit, onProgress: (MeetingStep, Float) -> Unit = { _, _ -> }) {
        while (true) {
            currentCoroutineContext().ensureActive()
            val m = repo.get(id) ?: return
            val step = m.step
            if (step == MeetingStep.Done) { repo.setProgress(id, MeetingStatus.Ready, step); return }
            val shown = if (step == MeetingStep.Better) MeetingStatus.Ready else MeetingStatus.Working
            repo.setProgress(id, shown, step, m.tries + 1)   // counted before the work: a try that kills the app must be seen
            try {
                onProgress(step, 0f)
                val next = when (step) {
                    MeetingStep.Speakers -> speakers(m, gate, onProgress)
                    MeetingStep.Words -> words(m, gate, onProgress)
                    MeetingStep.Summary -> summary(m, gate, onProgress, better = false)
                    else -> summary(m, gate, onProgress, better = true)
                }
                // a summary is worth reading while a better one is still to come
                repo.setProgress(id, if (next == MeetingStep.Better || next == MeetingStep.Done) MeetingStatus.Ready else MeetingStatus.Working, next)
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    val rest = if (step == MeetingStep.Better) MeetingStatus.Ready else MeetingStatus.Waiting
                    when {
                        e is MeetingWaits || e is CancellationException -> repo.setProgress(id, rest, step, m.tries)   // stopped on purpose is not a failed try
                        step == MeetingStep.Better -> repo.setProgress(id, MeetingStatus.Ready, MeetingStep.Done, 0, null)   // the quick summary stands
                        else -> repo.setProgress(id, MeetingStatus.Failed, step, 0, e.message ?: e.javaClass.simpleName)
                    }
                }
                throw e
            }
        }
    }

    /** The recording as a WAV: the original, or unpacked into the cache when it was made smaller already. */
    private suspend fun wav(m: Meeting): File {
        val f = m.audioPath?.let { files.resolve(it) }?.takeIf { it.isFile } ?: throw EngineException("The recording is gone.")
        if (f.extension == "wav") return f
        val out = File(f.parentFile, "${f.nameWithoutExtension}.work.wav")
        if (!out.isFile) { val c = currentCoroutineContext(); withContext(Dispatchers.IO) { val part = File(out.path + ".part"); if (AudioPack.unpack(f, part) { c.isActive }) part.renameTo(out) }; c.ensureActive() }
        return out
    }

    /** Asks for [needMb] only after the speech model of the step (or dictation) before was put away: its own memory must not keep the work waiting. */
    private suspend fun room(m: Meeting, needMb: Int, gate: suspend (Meeting, Int) -> Unit) { gate(m, 0); engine.unload(); gate(m, needMb) }

    // ---- 1. who speaks when

    private suspend fun speakers(m: Meeting, gate: suspend (Meeting, Int) -> Unit, onProgress: (MeetingStep, Float) -> Unit): MeetingStep {
        gate(m, 0); freeModels()
        gate(m, MeetingModels.SPEAKERS_MB)
        val wav = wav(m)
        val loud = withContext(Dispatchers.IO) { WavDisk.loudness(wav) }
        val total = loud.size * 100L
        val turns = if (models.speakersReady() && m.tries < GIVE_UP) findSpeakers(File(store.packDir(SpeakerPacks.ID)!!, SpeakerPacks.FILE), wav) { s -> onProgress(MeetingStep.Speakers, (s * 1000 / total).toFloat().coerceIn(0f, 1f)) }
        else withContext(Dispatchers.Default) { oneSpeaker(wav, total) }
        repo.setPieces(m.id, MeetingTurns.pieces(turns, total) { ms -> loud.getOrElse((ms / 100).toInt()) { 0f } })
        return MeetingStep.Words
    }

    /** Without the speaker model: the sentences between the pauses, all by one person. */
    private suspend fun oneSpeaker(wav: File, totalMs: Long): List<SpeakerTurn> {
        val seg = Segmenter(); val out = ArrayList<SpeakerTurn>()
        fun add(from: Int, to: Int) { out += SpeakerTurn(from * 1000L / BYTES, to * 1000L / BYTES, 0) }
        wav.inputStream().buffered(1 shl 18).use { i ->
            i.skip(app.talkto.model.Wav.HEADER_SIZE.toLong())
            val buf = ByteArray(BYTES)
            while (true) { currentCoroutineContext().ensureActive(); val n = i.read(buf); if (n <= 0) break; for (s in seg.feed(buf.copyOf(n - n % 2))) add(s.start, s.end) }
            seg.finish()?.let { add(it.start, it.end) }
        }
        return out.filter { it.startMs < totalMs }
    }

    // ---- 2. what they say

    private suspend fun words(m: Meeting, gate: suspend (Meeting, Int) -> Unit, onProgress: (MeetingStep, Float) -> Unit): MeetingStep {
        lite?.unload()
        val wav = wav(m)
        val list = dictations.words()
        var lines = m.lines
        val total = lines.size.coerceAtLeast(1)
        if (m.language == "mix" && lines.any { it.language == null }) { tellLanguages(m, wav, gate); lines = repo.get(m.id)!!.lines }
        var tries = m.tries
        var used: String? = null
        // all of one language, then the other: changing the model for every line would take longer than hearing it
        for ((lang, group) in lines.filter { it.text == null }.groupBy { it.language ?: if (m.language == "mix") "en" else m.language }.toSortedMap()) {
            var model = models.speech(lang) ?: throw EngineException(if (lang == "bn") NO_BANGLA else NO_SPEECH)
            if (tries >= GIVE_UP) models.lighterSpeech(lang, model)?.let { model = it }
            val need = models.speechNeedMb(model)
            for (l in group) {
                currentCoroutineContext().ensureActive()
                if (used == model) gate(m, 0) else room(m, need, gate)
                used = model
                val sound = withContext(Dispatchers.IO) { WavDisk.bytes(wav, l.startMs, l.endMs) }
                // laughter and coughs are nobody's words
                val heard = if (sound.size < 3200) null else sounds?.gate(app.talkto.model.VoiceGate.MEETING).hear(sound) { engine.transcribe(it, model, lang) }
                val text = WordList.apply(heard?.text.orEmpty(), list).trim()
                repo.setText(l.id, text, lang)
                if (tries > 0) { tries = 0; repo.setProgress(m.id, MeetingStatus.Working, MeetingStep.Words, 1) }   // it gets on, so nothing is broken
                onProgress(MeetingStep.Words, 1f - (repoLeft(m.id).toFloat() / total))
            }
        }
        used?.takeIf { repo.get(m.id)?.lines.orEmpty().any { !it.text.isNullOrBlank() } }?.let { repo.setSpeechModel(m.id, it) }   // none: nobody was heard
        engine.unload()
        return MeetingStep.Summary
    }
    private suspend fun repoLeft(id: Long) = repo.linesLeft(id)

    /** Marks every line English or Bangla. A short one takes the language of the line before it, or of the first long one after it. */
    private suspend fun tellLanguages(m: Meeting, wav: File, gate: suspend (Meeting, Int) -> Unit) = withContext(Dispatchers.Default) {
        if (!models.languageReady()) { val only = listOf("en", "bn").firstOrNull { models.speech(it) != null } ?: "en"; m.lines.forEach { repo.setLineLanguage(it.id, only) }; return@withContext }
        gate(m, 300); engine.unload()
        ear().use { ear ->
            var last: String? = null
            val waiting = ArrayList<MeetingLine>()
            for (l in m.lines) {
                ensureActive()
                val known = l.language ?: if (l.endMs - l.startMs < LanguageEar.MIN_MS) null else ear.hear(Gain.apply(WavDisk.read(wav, l.startMs, minOf(l.endMs, l.startMs + 12_000))))
                if (known == null) { if (last == null) waiting += l else repo.setLineLanguage(l.id, last); continue }
                last = known
                if (l.language == null) repo.setLineLanguage(l.id, known)
                waiting.forEach { repo.setLineLanguage(it.id, known) }; waiting.clear()
            }
            // a meeting of single words: hear them after all
            waiting.forEach { repo.setLineLanguage(it.id, ear.hear(Gain.apply(WavDisk.read(wav, it.startMs, it.endMs)))) }
        }
    }

    // ---- 3. what it was about

    private suspend fun summary(m: Meeting, gate: suspend (Meeting, Int) -> Unit, onProgress: (MeetingStep, Float) -> Unit, better: Boolean): MeetingStep {
        val step = if (better) MeetingStep.Better else MeetingStep.Summary
        val background = settings.meetingWhen != MeetingWhen.QuickThenBetter
        val quick = models.quick(); val big = models.better()
        val model = when {
            better -> big.takeIf { m.tries < GIVE_UP }
            background && big != null && m.tries < GIVE_UP -> big   // it waits for a free phone anyway, so it does the better one at once
            m.tries < GIVE_UP * 2 -> quick
            else -> null
        }
        val n = MeetingNotes.Numbered(m)
        if (model != null && n.lines.isNotEmpty()) {
            room(m, MeetingModels.needMb(model), gate)
            val lang = summaryLanguage(m)
            val saved = MeetingNotes.Parts.decode(repo.parts(m.id))?.takeIf { it.model == model.id && it.done.size <= n.parts.size }
            val done = saved?.done.orEmpty().toMutableList()
            val people = m.lines.map { it.speaker }.distinct().map { m.nameOf(it) }
            val steps = n.parts.size + 1f
            suspend fun put(prompt: String, text: String, limit: Int): String {
                while (true) try { return ask(model, prompt, text, limit) }
                catch (e: AskStopped) { currentCoroutineContext().ensureActive(); room(m, MeetingModels.needMb(model), gate) }   // the gate waits for what stopped it
            }
            for (i in done.size until n.parts.size) {
                gate(m, 0)
                onProgress(step, i / steps)
                done += MeetingNotes.readPart(put(MeetingNotes.partPrompt(lang), n.text(n.parts[i]), 700), n.parts[i], n, people)
                repo.setParts(m.id, MeetingNotes.Parts(model.id, done).encode())
            }
            onProgress(step, n.parts.size / steps)
            var items = MeetingNotes.merge(done)
            val actions = items.filter { it.kind == LineKind.Action }
            if (actions.isNotEmpty()) items = MeetingNotes.readCheck(put(MeetingNotes.checkPrompt(), MeetingNotes.asChecklist(actions), 250), items)
            val own = listOf(m.notes) + m.marks.mapNotNull { it.note }
            val notes = MeetingNotes.asNotes(items, n).ifBlank { n.text(n.parts.first()) } + own.filter { it.isNotBlank() }.joinToString("") { "\nNOTE by the person who recorded this: ${it.replace('\n', ' ').take(600)}" }
            val (title, overview) = MeetingNotes.readMerge(put(MeetingNotes.mergePrompt(lang), notes, 400), n, items)
            // the user may have renamed or deleted it meanwhile; the repository keeps an edited summary and offers this one
            repo.putSummary(m.id, MeetingSummary(overview, items, title, model.id, lang))
            repo.setParts(m.id, null)
            lite?.unload()
        }
        finishAudio(repo.get(m.id) ?: return MeetingStep.Done)
        return if (!better && !background && big != null) MeetingStep.Better else MeetingStep.Done
    }

    private fun summaryLanguage(m: Meeting): String = when (settings.meetingSummaryLanguage) {
        "en" -> "English"; "bn" -> "Bangla"
        else -> { val talked = m.lines.groupBy { it.language ?: m.language }.mapValues { (_, l) -> l.sumOf { it.endMs - it.startMs } }; if (talked.maxByOrNull { it.value }?.key == "bn") "Bangla" else "English" }
    }

    /** Smaller, or gone, as the user chose. A meeting whose words are missing keeps its recording whatever was chosen. */
    private suspend fun finishAudio(m: Meeting) = withContext(Dispatchers.IO) {
        val f = m.audioPath?.let { files.resolve(it) } ?: return@withContext
        File(f.parentFile, "${f.nameWithoutExtension}.work.wav").delete()
        if (settings.meetingKeepAudio == "delete" && m.lines.any { !it.text.isNullOrBlank() }) { repo.setAudio(m.id, null, m.durationMs); f.delete(); return@withContext }
        if (f.extension != "wav" || !f.isFile) return@withContext
        val small = m.audioPath!!.removeSuffix(".wav") + ".m4a"
        val c = currentCoroutineContext()
        if (runCatching { AudioPack.pack(f, files.file(small)) { c.isActive } }.getOrDefault(false)) { repo.setAudio(m.id, small, m.durationMs); f.delete() }   // a phone that cannot pack keeps the WAV
        c.ensureActive()
    }

    // ---- questions

    /** Answers [question] from the meeting's own lines; an empty list when it was not talked about. */
    suspend fun answer(m: Meeting, question: String): List<app.talkto.model.SummarySentence> {
        val model = models.quick() ?: throw EngineException(NO_SUMMARY)
        engine.unload()
        val n = MeetingNotes.Numbered(m)
        val at = MeetingNotes.linesFor(question, n)
        val reply = ask(model, MeetingNotes.askPrompt(if (question.any { it in '\u0980'..'\u09FF' }) "Bangla" else "English"), at.joinToString("\n") { n.text(it..it) } + "\n\nQuestion: $question", 300)
        return if (reply.contains("NOT SAID")) emptyList() else MeetingNotes.sentences(reply, n)
    }

    /** Stops the summary model in the middle of its answer. */
    fun stopAsking() { lite?.stopAsking() }
    suspend fun freeSummary() { lite?.unload() }
    suspend fun freeModels() { engine.unload(); lite?.unload() }

    companion object {
        /** So many started and never finished tries of one step mean the model kills the app. */
        const val GIVE_UP = 2
        const val NO_SPEECH = "no_speech_model"
        const val NO_BANGLA = "no_bangla_model"
        const val NO_SUMMARY = "no_summary_model"
        private const val BYTES = 32_000
    }
}
