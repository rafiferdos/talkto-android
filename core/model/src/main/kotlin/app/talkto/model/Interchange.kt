package app.talkto.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.time.DateTimeException
import java.time.Instant
import java.util.UUID

/**
 * `talkto-export-v1.json`: everything in the database as one self-contained file (see docs/interchange.md). It is what a later
 * sync or a move between devices reads, so its shape is pinned by a round-trip test. Local integer ids are not part of it:
 * notes are identified by `uid`, and a note's `sourceDictationId` points at a dictation inside the same file.
 */
object Interchange {
    const val FORMAT = "talkto-export-v1"

    /** [board] holds the Tasks area; its ids only tie rows of one file together (a task to its project, section and parent). */
    class Snapshot(val notes: List<Note>, val dictations: List<DictationRecord>, val words: List<WordEntry>, val board: TaskBoard = TaskBoard(), val meetings: List<Meeting> = emptyList()) {
        val tasks get() = board.tasks
    }

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(s: Snapshot, exportedAt: Instant, app: String): String = json.encodeToString(
        File(FORMAT, exportedAt.toString(), app, s.notes.map(::noteDto), s.dictations.map(::dictationDto), s.words.map { WordDto(it.find, it.replace) }, taskDtos(s.board),
            s.board.projects.map { p -> ProjectDto(p.name, p.color, p.favorite, p.archived, p.parentId?.let { s.board.project(it)?.name }, p.view, p.sort) },
            s.board.sections.mapNotNull { x -> s.board.project(x.projectId)?.let { SectionDto(it.name, x.name, x.sort) } },
            s.board.labels.map { LabelDto(it.name, it.color, it.favorite) },
            s.board.activity.map { a -> ActivityDto(a.kind, a.title, a.at, a.priority, s.board.project(a.projectId)?.name ?: Project.inbox.name) },
            s.meetings.map(::meetingDto),
        ),
    )

    /** Reads an export. Every failure (not JSON, wrong format, a missing or malformed field, a bad date) is an IllegalArgumentException. */
    fun decode(text: String): Snapshot = try {
        val root = json.parseToJsonElement(text).jsonObject
        // The format is checked before anything else is read, so a future v2 file says "unsupported", not "malformed".
        val format = (root["format"] as? JsonPrimitive)?.contentOrNull
        require(format == FORMAT) { "unsupported export format: $format" }
        val f = json.decodeFromJsonElement<File>(root)
        Snapshot(f.notes.map(::note), f.dictations.map(::dictation), f.words.map { WordEntry(it.find, it.replace) }, board(f), f.meetings.map(::meeting))
    } catch (e: IllegalArgumentException) {
        throw e                                  // includes SerializationException, which extends it, and the require above
    } catch (e: DateTimeException) {
        throw IllegalArgumentException("not a talkto export: ${e.message}", e)
    }

    @Serializable private class File(
        val format: String, val exportedUtc: String, val app: String,
        val notes: List<NoteDto> = emptyList(), val dictations: List<DictationDto> = emptyList(), val words: List<WordDto> = emptyList(),
        val tasks: List<TaskDto> = emptyList(),
        val projects: List<ProjectDto> = emptyList(), val sections: List<SectionDto> = emptyList(), val taskLabels: List<LabelDto> = emptyList(),
        val activity: List<ActivityDto> = emptyList(), val meetings: List<MeetingDto> = emptyList(),
    )

    @Serializable private class ProjectDto(val name: String, val color: String = "grey", val favorite: Boolean = false, val archived: Boolean = false, val parent: String? = null, val view: String = "list", val sort: Int = 0)
    @Serializable private class SectionDto(val project: String, val name: String, val sort: Int = 0)
    @Serializable private class LabelDto(val name: String, val color: String = "grey", val favorite: Boolean = false)
    @Serializable private class ActivityDto(val kind: String, val title: String, val at: Long, val priority: Int = 0, val project: String = "Inbox")
    @Serializable private class ReminderDto(val at: Long? = null, val offsetMin: Int? = null)
    @Serializable private class CommentDto(val text: String, val audioPath: String? = null, val createdAt: Long = 0, val filePath: String? = null)

    // Every field that an older or foreign writer might leave out has a default: the desktop has no uid, sortOrder or rev.
    @Serializable private class NoteDto(
        val uid: String = "", val title: String = "", val body: String = "", val kind: String = "text", val color: String = NoteColors.DEFAULT,
        val pinned: Boolean = false, val archived: Boolean = false, val trashedUtc: String? = null, val createdUtc: String, val updatedUtc: String,
        val sourceDictationId: Long? = null, val audioPath: String? = null, val enrichText: String? = null, val tone: String? = null,
        val sortOrder: Int = 0, val rev: Long = 0,
        val items: List<ItemDto> = emptyList(), val labels: List<String> = emptyList(), val images: List<String> = emptyList(),
        val bodyHtml: String? = null, val model: String? = null, val language: String? = null,
    )

    @Serializable private class TaskDto(
        val title: String, val detail: String = "", val steps: List<String> = emptyList(), val dueAt: Long? = null, val dueHasTime: Boolean = false,
        val remindAt: Long? = null, val repeat: String? = null, val priority: Int = 0, val doneAt: Long? = null, val createdAt: Long = 0, val updatedAt: Long = 0,
        val sourceDictationId: Long? = null, val sort: Int = 0,
        /** 2: [priority] is a weight 0 to 3. A file without it is from 0.7, with 0 normal, 1 important, 2 urgent. */
        val priorityScale: Int = 1,
        val project: String? = null, val section: String? = null, val labels: List<String> = emptyList(),
        /** The position of the parent task in this list. */
        val parent: Int? = null,
        val deadlineAt: Long? = null, val durationMin: Int? = null, val repeatFromDone: Boolean = false,
        val reminders: List<ReminderDto> = emptyList(), val comments: List<CommentDto> = emptyList(),
    )

    @Serializable private class ItemDto(val text: String, val checked: Boolean)
    @Serializable private class WordDto(val find: String, val replace: String)

    @Serializable private class DictationDto(
        val id: Long, val createdUtc: String, val durationMs: Long = 0, val rawText: String = "", val text: String = "", val tags: List<String> = emptyList(),
        val model: String = "", val audioPath: String? = null, val latencyMs: Long = 0, val status: String = "ok", val error: String? = null,
        val enrichText: String? = null, val origin: String = "app",
    )

    /** The line ids tie the summary to its lines inside this file only. */
    @Serializable private class LineDto(val id: Long, val startMs: Long, val endMs: Long, val speaker: Int, val text: String? = null, val language: String? = null, val mark: String? = null)
    @Serializable private class MarkDto(val atMs: Long, val note: String? = null)
    @Serializable private class MeetingDto(
        val uid: String, val title: String = "", val createdAt: Long, val updatedAt: Long = 0, val durationMs: Long = 0, val origin: String = "room", val app: String? = null, val language: String = "en",
        val audioPath: String? = null, val speechModel: String? = null, val summary: MeetingSummary? = null, val summaryEdited: Boolean = false, val notes: String = "",
        val names: Map<Int, String> = emptyMap(), val lines: List<LineDto> = emptyList(), val marks: List<MarkDto> = emptyList(),
    )

    private fun meetingDto(m: Meeting) = MeetingDto(m.uid, m.title, m.createdAt, m.updatedAt, m.durationMs, m.origin, m.app, m.language, m.audioPath, m.speechModel, m.summary, m.summaryEdited, m.notes, m.names,
        m.lines.map { LineDto(it.id, it.startMs, it.endMs, it.speaker, it.text, it.language, it.mark) }, m.marks.map { MarkDto(it.atMs, it.note) })

    /** A meeting from a file is as finished as it was; work that had not been done is not started here. */
    private fun meeting(d: MeetingDto) = Meeting(0, d.uid.ifBlank { UUID.randomUUID().toString() }, d.title, d.createdAt, d.updatedAt, d.durationMs, d.origin, d.app, d.language, d.audioPath?.takeIf { Meeting.ownsAudio(d.uid, it) },
        MeetingStatus.Ready, MeetingStep.Done, 0, null, d.speechModel, d.summary, d.summaryEdited, null, d.notes, d.names,
        d.lines.map { MeetingLine(it.id, it.startMs, it.endMs, it.speaker, it.text, it.language, it.mark) }, d.marks.map { MeetingMark(0, it.atMs, it.note) })

    private fun noteDto(n: Note) = NoteDto(
        n.uid, n.title, n.body, if (n.kind == NoteKind.List) "list" else "text", n.color, n.pinned, n.archived,
        n.trashedAt?.toString(), n.createdAt.toString(), n.updatedAt.toString(), n.sourceDictationId, n.audioPath, n.enrichText, n.tone,
        n.sortOrder, n.rev, n.items.map { ItemDto(it.text, it.checked) }, n.labels, n.images, n.bodyHtml, n.model, n.language,
    )

    private fun taskDtos(b: TaskBoard): List<TaskDto> {
        val index = b.tasks.mapIndexed { i, t -> t.id to i }.toMap()
        return b.tasks.map { t ->
            TaskDto(
                t.title, t.detail, emptyList(), t.dueAt, t.dueHasTime, t.remindAt, t.repeat, t.priority, t.doneAt, t.createdAt, t.updatedAt, t.sourceDictationId, t.sort,
                priorityScale = 2, project = b.project(t.projectId)?.name, section = b.sections.firstOrNull { it.id == t.sectionId }?.name, labels = t.labels,
                parent = t.parentId?.let(index::get), deadlineAt = t.deadlineAt, durationMin = t.durationMin, repeatFromDone = t.repeatFromDone,
                reminders = t.reminders.map { ReminderDto(it.at, it.offsetMin) }, comments = b.comments(t.id).map { CommentDto(it.text, it.audioPath, it.createdAt, it.filePath) },
            )
        }
    }

    private fun board(f: File): TaskBoard {
        val projects = mutableListOf(Project.inbox)
        fun projectId(name: String?): Long {
            if (name == null) return Project.INBOX
            projects.firstOrNull { it.name.equals(name, true) }?.let { return it.id }
            val id = -(projects.size.toLong())
            projects += Project(id, name)
            return id
        }
        f.projects.forEach { d -> val id = projectId(d.name); projects.replaceAll { if (it.id == id) it.copy(color = d.color, favorite = d.favorite, archived = d.archived, view = d.view, sort = d.sort) else it } }
        f.projects.filter { it.parent != null }.forEach { d -> val id = projectId(d.name); val parent = projectId(d.parent); projects.replaceAll { if (it.id == id) it.copy(parentId = parent) else it } }
        val sections = mutableListOf<Section>()
        fun sectionId(project: Long, name: String, sort: Int = 0): Long =
            sections.firstOrNull { it.projectId == project && it.name.equals(name, true) }?.id ?: Section(-(sections.size + 1L), project, name, sort).also(sections::add).id
        f.sections.forEach { sectionId(projectId(it.project), it.name, it.sort) }
        val tasks = mutableListOf<Task>()
        val comments = mutableListOf<Comment>()
        var extra = f.tasks.size.toLong()
        /** A damaged file can make two tasks each other's parent: neither would be shown, and deleting one would never end. */
        fun loops(i: Int): Boolean {
            var at = f.tasks[i].parent
            repeat(f.tasks.size) { if (at == i) return true; at = at?.let(f.tasks::getOrNull)?.parent ?: return false }
            return false
        }
        f.tasks.forEachIndexed { i, d ->
            val id = -(i + 1L)
            val project = projectId(d.project)
            val priority = if (d.priorityScale >= 2) d.priority.coerceIn(0, 3) else when (d.priority) { 2 -> 3; 1 -> 2; else -> 0 }
            tasks += Task(
                id, d.title, d.detail, d.dueAt, d.dueHasTime, d.remindAt, d.repeat, priority, d.doneAt, d.createdAt, d.updatedAt, d.sourceDictationId, d.sort,
                projectId = project, sectionId = d.section?.let { sectionId(project, it) }, parentId = d.parent?.takeIf { it in f.tasks.indices && !loops(i) }?.let { -(it + 1L) },
                labels = d.labels, deadlineAt = d.deadlineAt, durationMin = d.durationMin, repeatFromDone = d.repeatFromDone, reminders = d.reminders.map { Reminder(it.at, it.offsetMin) },
            )
            // a path from a file is untrusted, like a note's
            d.comments.forEach { c -> comments += Comment(-(comments.size + 1L), id, c.text, c.audioPath?.takeIf(FileStore::isAttachment), c.createdAt, c.filePath?.takeIf(FileStore::isAttachment)) }
            // 0.7 kept steps inside the task; they are sub-tasks now
            d.steps.forEachIndexed { n, step -> extra++; tasks += Task(-extra, step, parentId = id, projectId = project, createdAt = d.createdAt, updatedAt = d.updatedAt, sort = n + 1) }
        }
        val labels = f.taskLabels.map { it.name to Label(0, it.name, it.color, it.favorite) }.toMap().values.toList() +
            tasks.flatMap { it.labels }.distinctBy { it.lowercase() }.filter { n -> f.taskLabels.none { it.name.equals(n, true) } }.map { Label(0, it) }
        val activity = f.activity.mapIndexed { i, a -> Activity(-(i + 1L), a.kind, 0, a.title, a.at, a.priority, projectId(a.project)) }
        return TaskBoard(tasks, projects, sections, labels.mapIndexed { i, l -> l.copy(id = -(i + 1L)) }, comments, activity)
    }

    private fun note(d: NoteDto) = Note(
        id = 0, title = d.title, body = d.body, kind = if (d.kind == "list") NoteKind.List else NoteKind.Text,
        color = if (NoteColors.isKnown(d.color)) d.color else NoteColors.DEFAULT, pinned = d.pinned, archived = d.archived,
        trashedAt = d.trashedUtc?.let(Instant::parse), createdAt = Instant.parse(d.createdUtc), updatedAt = Instant.parse(d.updatedUtc),
        // A path from a file is untrusted: one that could leave the storage folder would crash every later open of the note.
        sourceDictationId = d.sourceDictationId, audioPath = d.audioPath?.takeIf(FileStore::isAttachment), enrichText = d.enrichText, tone = d.tone,
        items = d.items.map { NoteItem(0, it.text, it.checked) }, labels = d.labels, images = d.images.filter(FileStore::isAttachment),
        uid = d.uid.ifBlank { UUID.randomUUID().toString() }, sortOrder = d.sortOrder, rev = d.rev, bodyHtml = d.bodyHtml, model = d.model, language = d.language,
    )

    private fun dictationDto(r: DictationRecord) = DictationDto(
        r.id, r.createdAt.toString(), r.durationMs, r.rawText, r.text, r.tags, r.model, r.audioPath, r.latencyMs, r.status, r.error, r.enrichText, r.origin,
    )

    private fun dictation(d: DictationDto) = DictationRecord(
        d.id, Instant.parse(d.createdUtc), d.durationMs, d.rawText, d.text, d.tags, d.model, d.audioPath?.takeIf(FileStore::isAttachment),
        d.latencyMs, d.status, d.error, d.enrichText, d.origin,
    )
}
