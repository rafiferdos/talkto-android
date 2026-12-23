package app.talkto.data

import androidx.room3.withWriteTransaction
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingMark
import app.talkto.model.MeetingSearch
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.SpeakerTurn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Clock

/** Recorded meetings with their speakers, transcript lines, marks and summary. */
class MeetingRepository(private val db: TalktoDatabase, private val clock: Clock = Clock.systemUTC()) {
    private val dao get() = db.meetings()
    private val tables = arrayOf("meetings", "meeting_speakers", "meeting_segments", "meeting_marks")

    suspend fun create(m: Meeting): Long = db.withWriteTransaction {
        val id = dao.insert(row(m.copy(id = 0)))
        val lines = m.lines.map { it.id }.zip(dao.insertSegments(m.lines.map { segment(id, it.copy(id = 0)) })).toMap()
        // a summary names its lines by id, and these have new ones
        fun MeetingSummary.moved() = copy(overview = overview.map { s -> s.copy(lines = s.lines.mapNotNull(lines::get)) }, items = items.map { i -> i.copy(lines = i.lines.mapNotNull(lines::get), taskId = null) })
        if (m.summary != null) dao.setSummary(id, m.summary!!.moved().encode(), m.summaryEdited, m.offer?.moved()?.encode(), m.updatedAt)
        m.names.forEach { (s, name) -> dao.putSpeaker(MeetingSpeakerRow(id, s, name)) }
        m.marks.forEach { dao.insertMark(MeetingMarkRow(0, id, it.atMs, it.note)) }
        id
    }

    suspend fun get(id: Long): Meeting? = dao.get(id)?.let { full(it) }
    fun observe(id: Long): Flow<Meeting?> = db.invalidationTracker.createFlow(*tables).map { get(id) }.distinctUntilChanged()

    /** Newest first, without their transcripts. [query] looks in titles, notes, summaries, names and every spoken line, and says in `found` what matched when the row does not show it. */
    suspend fun list(query: String = ""): List<Meeting> {
        val q = query.trim()
        val p = "%" + escapeLike(q) + "%"
        return (if (q.isEmpty()) dao.all() else dao.search(p)).mapNotNull { r ->
            val m = meeting(r).copy(names = dao.speakers(r.id).associate { it.speaker to it.name })
            if (q.isEmpty() || MeetingSearch.shows(m, q)) return@mapNotNull m
            // The summary is searched as it is stored, with the names of its fields: without words to show it was one of those that matched.
            val marks = dao.marks(r.id).map { MeetingMark(it.id, it.atMs, it.note) }
            MeetingSearch.reason(m.copy(marks = marks), q, dao.lineWith(r.id, p))?.let { m.copy(found = it) }
        }
    }
    fun observeList(query: String = ""): Flow<List<Meeting>> = db.invalidationTracker.createFlow(*tables).map { list(query) }.distinctUntilChanged()

    /** Meetings with work left, oldest first. */
    suspend fun unfinished(): List<Meeting> = dao.unfinished().map(::meeting)
    fun observeUnfinished(): Flow<List<Meeting>> = db.invalidationTracker.createFlow("meetings").map { unfinished() }.distinctUntilChanged()
    /** Recordings that never got their end: the app or the phone died. */
    suspend fun cutOff(): List<Meeting> = dao.cutOff().map(::meeting)

    suspend fun setTitle(id: Long, title: String) = dao.setTitle(id, title.trim(), clock.millis())
    suspend fun setNotes(id: Long, notes: String) = dao.setNotes(id, notes, clock.millis())
    suspend fun setLanguage(id: Long, language: String) = dao.setLanguage(id, language)
    suspend fun setAudio(id: Long, path: String?, durationMs: Long) = dao.setAudio(id, path, durationMs)
    suspend fun setProgress(id: Long, status: MeetingStatus, step: MeetingStep, tries: Int = 0, error: String? = null) = dao.setProgress(id, status.name, step.name, tries, error)
    suspend fun setSpeechModel(id: Long, model: String?) = dao.setSpeechModel(id, model)
    suspend fun linesLeft(id: Long): Int = dao.linesLeft(id)
    suspend fun parts(id: Long): String? = dao.parts(id)
    suspend fun setParts(id: Long, parts: String?) = dao.setParts(id, parts)

    /** The pieces to transcribe, in place of any older ones; the summary made from those goes too, unless the user wrote in it. */
    suspend fun setPieces(id: Long, pieces: List<SpeakerTurn>) = db.withWriteTransaction {
        dao.deleteSegments(id); dao.setParts(id, null)
        dao.insertSegments(pieces.map { MeetingSegmentRow(0, id, it.startMs, it.endMs, it.speaker, null, null, null) })
        dao.get(id)?.let { if (!it.summaryEdited) dao.setSummary(id, null, false, null, clock.millis()) }
    }
    suspend fun setText(lineId: Long, text: String, language: String?) = dao.setText(lineId, text, language)
    suspend fun setLineLanguage(lineId: Long, language: String) = dao.setLineLanguage(lineId, language)
    /** Finished meetings older than [before] that still have their recording. */
    suspend fun withAudioBefore(before: Long): List<Meeting> = dao.withAudioBefore(before).map(::meeting)
    suspend fun setLineMark(lineId: Long, mark: String?) = dao.setMark(lineId, mark)
    suspend fun setLineSpeaker(lineId: Long, speaker: Int) = dao.setSpeaker(lineId, speaker)

    /** A blank name gives "Speaker n" back. */
    suspend fun rename(id: Long, speaker: Int, name: String) = if (name.isBlank()) dao.deleteSpeaker(id, speaker) else dao.putSpeaker(MeetingSpeakerRow(id, speaker, name.trim()))
    /** [from] was [into] all along: every line moves, and [into] keeps its name or takes the other's. */
    suspend fun merge(id: Long, from: Int, into: Int) = db.withWriteTransaction {
        if (from == into) return@withWriteTransaction
        val names = dao.speakers(id).associate { it.speaker to it.name }
        dao.moveSpeaker(id, from, into); dao.deleteSpeaker(id, from)
        if (into !in names) names[from]?.let { dao.putSpeaker(MeetingSpeakerRow(id, into, it)) }
    }

    suspend fun addMark(id: Long, atMs: Long, note: String? = null): Long = dao.insertMark(MeetingMarkRow(0, id, atMs, note?.takeIf { it.isNotBlank() }))
    suspend fun setMarkNote(markId: Long, note: String?) = dao.setMarkNote(markId, note?.takeIf { it.isNotBlank() })
    suspend fun deleteMark(markId: Long) = dao.deleteMark(markId)

    /** A summary from a model. The user's own version is never replaced: the new one is offered beside it. */
    suspend fun putSummary(id: Long, s: MeetingSummary) = db.withWriteTransaction {
        val r = dao.get(id) ?: return@withWriteTransaction
        if (r.summaryEdited) dao.setSummary(id, r.summary, true, s.encode(), clock.millis())
        else dao.setSummary(id, s.encode(), false, null, clock.millis())
        if (r.title.isBlank() && s.title.isNotBlank()) dao.setTitle(id, s.title, clock.millis())
    }
    suspend fun editSummary(id: Long, s: MeetingSummary, byUser: Boolean = true) = db.withWriteTransaction { dao.get(id)?.let { dao.setSummary(id, s.encode(), byUser || it.summaryEdited, it.offer, clock.millis()) } }
    suspend fun answerOffer(id: Long, take: Boolean) = db.withWriteTransaction { dao.get(id)?.let { if (take && it.offer != null) dao.setSummary(id, it.offer, false, null, clock.millis()) else dao.setSummary(id, it.summary, it.summaryEdited, null, clock.millis()) } }

    /** Deletes the meeting; the caller deletes its recording. */
    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun allFull(): List<Meeting> = dao.all().map { full(it) }
    /** Adds a meeting from a backup unless it is already here; true when it was new. */
    suspend fun import(m: Meeting): Boolean = if (dao.idOf(m.uid) != null) false else { create(m); true }

    private suspend fun full(r: MeetingRow) = meeting(r).copy(
        names = dao.speakers(r.id).associate { it.speaker to it.name },
        lines = dao.segments(r.id).map { MeetingLine(it.id, it.startMs, it.endMs, it.speaker, it.text, it.language, it.mark) },
        marks = dao.marks(r.id).map { MeetingMark(it.id, it.atMs, it.note) },
    )

    private fun meeting(r: MeetingRow) = Meeting(
        r.id, r.uid, r.title, r.createdAt, r.updatedAt, r.durationMs, r.origin, r.app, r.language, r.audioPath,
        MeetingStatus.entries.firstOrNull { it.name == r.status } ?: MeetingStatus.Failed, MeetingStep.entries.firstOrNull { it.name == r.step } ?: MeetingStep.Speakers,
        r.tries, r.error, r.speechModel, MeetingSummary.decode(r.summary), r.summaryEdited, MeetingSummary.decode(r.offer), r.notes,
    )
    private fun row(m: Meeting) = MeetingRow(
        m.id, m.uid, m.title, m.createdAt, m.updatedAt, m.durationMs, m.origin, m.app, m.language, m.audioPath, m.status.name, m.step.name,
        m.tries, m.error, m.speechModel, m.summary?.encode(), m.summaryEdited, m.offer?.encode(), null, m.notes,
    )
    private fun segment(id: Long, l: MeetingLine) = MeetingSegmentRow(l.id, id, l.startMs, l.endMs, l.speaker, l.text, l.language, l.mark)
}
