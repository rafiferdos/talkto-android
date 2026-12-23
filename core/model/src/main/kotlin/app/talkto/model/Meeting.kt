package app.talkto.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One stretch of one person talking, as the speaker model found it. Turns of different people can overlap. */
data class SpeakerTurn(val startMs: Long, val endMs: Long, val speaker: Int)

/** One line of a meeting's transcript. [text] is null until it was heard. [mark] is the colour the user gave it by hand ("none" takes the automatic one away). */
data class MeetingLine(val id: Long, val startMs: Long, val endMs: Long, val speaker: Int, val text: String?, val language: String? = null, val mark: String? = null)

/** A moment the user marked while recording, or a note typed at that moment. */
data class MeetingMark(val id: Long, val atMs: Long, val note: String? = null)

enum class MeetingStatus { Recording, Waiting, Working, Ready, Failed }

/** Where the work on a meeting stands; each step is saved, so stopped work goes on where it was. */
enum class MeetingStep { Speakers, Words, Summary, Better, Done }

data class Meeting(
    val id: Long = 0, val uid: String, val title: String = "", val createdAt: Long, val updatedAt: Long = createdAt, val durationMs: Long = 0,
    /** "room", "call" or "calendar"; [app] is the call app's name or the calendar event. */
    val origin: String = "room", val app: String? = null,
    /** "en", "bn" or "mix" (each line is heard in the language it is spoken in). */
    val language: String = "en",
    val audioPath: String? = null, val status: MeetingStatus = MeetingStatus.Recording, val step: MeetingStep = MeetingStep.Speakers,
    /** How often the current step was started without finishing: a step that keeps killing the app is done with a lighter model. */
    val tries: Int = 0, val error: String? = null, val speechModel: String? = null,
    val summary: MeetingSummary? = null, val summaryEdited: Boolean = false,
    /** A newer summary made after the user changed theirs: offered, never put in its place. */
    val offer: MeetingSummary? = null,
    val notes: String = "", val names: Map<Int, String> = emptyMap(), val lines: List<MeetingLine> = emptyList(), val marks: List<MeetingMark> = emptyList(),
    /** In a list that was searched: the words that matched, when the row does not show them by itself. */
    val found: String? = null,
) {
    fun nameOf(speaker: Int): String = names[speaker]?.takeIf { it.isNotBlank() } ?: "Speaker ${speaker + 1}"

    companion object {
        /** A recording is named after its meeting. A backup that names any other file is not believed: deleting that meeting would delete the file. */
        fun ownsAudio(uid: String, path: String) = uid.none { it in "/\\:" } && (path == "meetings/$uid.wav" || path == "meetings/$uid.m4a")
    }
}

/** What a coloured line is. The order is the order of importance: a line that is several things shows the first. */
enum class LineKind { Decision, Action, Question, Key }

/** One statement of a summary with the transcript lines it comes from. */
@Serializable data class SummaryItem(val kind: LineKind, val text: String, val lines: List<Long> = emptyList(), val who: String? = null, val whenSaid: String? = null, val taskId: Long? = null,
    /** An action the model doubts: shown apart as "possible", never thrown away. */ val maybe: Boolean = false)

@Serializable data class SummarySentence(val text: String, val lines: List<Long> = emptyList())

@Serializable data class MeetingSummary(
    val overview: List<SummarySentence> = emptyList(), val items: List<SummaryItem> = emptyList(), val title: String = "",
    val model: String = "", val language: String = "",
) {
    fun of(kind: LineKind) = items.filter { it.kind == kind && !it.maybe }
    val possible get() = items.filter { it.maybe }
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        /** Null for text that is not a summary, so a damaged row costs its summary and not the meeting. */
        fun decode(s: String?): MeetingSummary? = s?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/** The colour of each line: the user's own choice first, else what the summary says about it. */
object LineColours {
    fun of(lines: List<MeetingLine>, summary: MeetingSummary?): Map<Long, LineKind> {
        val said = HashMap<Long, LineKind>()
        for (i in summary?.items.orEmpty().filter { !it.maybe }) for (id in i.lines) said.merge(id, i.kind) { a, b -> minOf(a, b) }
        for (l in lines) if (l.mark != null) { val k = LineKind.entries.firstOrNull { it.name == l.mark }; if (k == null) said.remove(l.id) else said[l.id] = k }
        return said
    }
}

/** Turns of talking made into pieces a speech model can hear: one person each, never overlapping, at most [MAX_MS] long. */
object MeetingTurns {
    const val MAX_MS = 24_000L
    private const val MIN_MS = 300L
    /** A shorter "yeah" while someone else talks stays with that person: heard alone it is mostly the other voice. */
    private const val INTERRUPTS_MS = 1_000L
    private const val JOIN_MS = 900L
    private const val PAD_MS = 150L

    /** [loudness] gives how loud a moment is; a long piece is cut at its quietest place near the end. */
    fun pieces(turns: List<SpeakerTurn>, totalMs: Long, loudness: (Long) -> Float = { 0f }): List<SpeakerTurn> {
        val all = turns.map { it.copy(startMs = it.startMs.coerceIn(0, totalMs), endMs = it.endMs.coerceIn(0, totalMs)) }.filter { it.endMs > it.startMs }
        val said = all.filter { t -> t.endMs - t.startMs >= INTERRUPTS_MS || all.none { it !== t && it.speaker != t.speaker && it.startMs <= t.startMs && it.endMs >= t.endMs && it.endMs - it.startMs > t.endMs - t.startMs } }
        // Who has the floor at each moment: the one who started last.
        val floor = said.flatMap { listOf(it.startMs, it.endMs) }.distinct().sorted().zipWithNext().mapNotNull { (from, to) ->
            said.filter { it.startMs <= from && it.endMs >= to }.maxByOrNull { it.startMs }?.copy(startMs = from, endMs = to)
        }
        val joined = ArrayList<SpeakerTurn>()
        for (t in floor) {
            val last = joined.lastOrNull()
            if (last != null && last.speaker == t.speaker && t.startMs - last.endMs < JOIN_MS) joined[joined.lastIndex] = last.copy(endMs = t.endMs) else joined += t
        }
        val kept = joined.filter { it.endMs - it.startMs >= MIN_MS }
        return kept.flatMapIndexed { i, t ->
            // neighbours share the pause between them
            val before = t.startMs - (kept.getOrNull(i - 1)?.endMs ?: -t.startMs); val after = (kept.getOrNull(i + 1)?.startMs ?: (2 * totalMs - t.endMs)) - t.endMs
            split(t.copy(startMs = t.startMs - minOf(PAD_MS, before / 2), endMs = t.endMs + minOf(PAD_MS, after / 2)), loudness)
        }
    }

    private fun split(t: SpeakerTurn, loudness: (Long) -> Float): List<SpeakerTurn> {
        val out = ArrayList<SpeakerTurn>()
        var from = t.startMs
        while (t.endMs - from > MAX_MS) {
            // the last piece must not be a scrap, so the cut is looked for between a third and the whole of what still fits
            val latest = minOf(from + MAX_MS, t.endMs - 2_000)
            val cut = (from + MAX_MS / 3..latest step 100).minBy { loudness(it) }
            out += t.copy(startMs = from, endMs = cut); from = cut
        }
        out += t.copy(startMs = from)
        return out
    }
}
