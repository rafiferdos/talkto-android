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

    class Snapshot(val notes: List<Note>, val dictations: List<DictationRecord>, val words: List<WordEntry>, val tasks: List<Task> = emptyList())

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(s: Snapshot, exportedAt: Instant, app: String): String = json.encodeToString(
        File(FORMAT, exportedAt.toString(), app, s.notes.map(::noteDto), s.dictations.map(::dictationDto), s.words.map { WordDto(it.find, it.replace) }, s.tasks.map(::taskDto)),
    )

    /** Reads an export. Every failure (not JSON, wrong format, a missing or malformed field, a bad date) is an IllegalArgumentException. */
    fun decode(text: String): Snapshot = try {
        val root = json.parseToJsonElement(text).jsonObject
        // The format is checked before anything else is read, so a future v2 file says "unsupported", not "malformed".
        val format = (root["format"] as? JsonPrimitive)?.contentOrNull
        require(format == FORMAT) { "unsupported export format: $format" }
        val f = json.decodeFromJsonElement<File>(root)
        Snapshot(f.notes.map(::note), f.dictations.map(::dictation), f.words.map { WordEntry(it.find, it.replace) }, f.tasks.map(::task))
    } catch (e: IllegalArgumentException) {
        throw e                                  // includes SerializationException, which extends it, and the require above
    } catch (e: DateTimeException) {
        throw IllegalArgumentException("not a talkto export: ${e.message}", e)
    }

    @Serializable private class File(
        val format: String, val exportedUtc: String, val app: String,
        val notes: List<NoteDto> = emptyList(), val dictations: List<DictationDto> = emptyList(), val words: List<WordDto> = emptyList(),
        val tasks: List<TaskDto> = emptyList(),
    )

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
    )

    @Serializable private class ItemDto(val text: String, val checked: Boolean)
    @Serializable private class WordDto(val find: String, val replace: String)

    @Serializable private class DictationDto(
        val id: Long, val createdUtc: String, val durationMs: Long = 0, val rawText: String = "", val text: String = "", val tags: List<String> = emptyList(),
        val model: String = "", val audioPath: String? = null, val latencyMs: Long = 0, val status: String = "ok", val error: String? = null,
        val enrichText: String? = null, val origin: String = "app",
    )

    private fun noteDto(n: Note) = NoteDto(
        n.uid, n.title, n.body, if (n.kind == NoteKind.List) "list" else "text", n.color, n.pinned, n.archived,
        n.trashedAt?.toString(), n.createdAt.toString(), n.updatedAt.toString(), n.sourceDictationId, n.audioPath, n.enrichText, n.tone,
        n.sortOrder, n.rev, n.items.map { ItemDto(it.text, it.checked) }, n.labels, n.images, n.bodyHtml, n.model, n.language,
    )

    private fun taskDto(t: Task) = TaskDto(t.title, t.detail, t.steps, t.dueAt, t.dueHasTime, t.remindAt, t.repeat, t.priority, t.doneAt, t.createdAt, t.updatedAt, t.sourceDictationId, t.sort)

    private fun task(d: TaskDto) = Task(0, d.title, d.detail, d.steps, d.dueAt, d.dueHasTime, d.remindAt, d.repeat, d.priority, d.doneAt, d.createdAt, d.updatedAt, d.sourceDictationId, d.sort)

    private fun note(d: NoteDto) = Note(
        id = 0, title = d.title, body = d.body, kind = if (d.kind == "list") NoteKind.List else NoteKind.Text,
        color = if (NoteColors.isKnown(d.color)) d.color else NoteColors.DEFAULT, pinned = d.pinned, archived = d.archived,
        trashedAt = d.trashedUtc?.let(Instant::parse), createdAt = Instant.parse(d.createdUtc), updatedAt = Instant.parse(d.updatedUtc),
        // A path from a file is untrusted: one that could leave the storage folder would crash every later open of the note.
        sourceDictationId = d.sourceDictationId, audioPath = d.audioPath?.takeIf(FileStore::isSafeRelative), enrichText = d.enrichText, tone = d.tone,
        items = d.items.map { NoteItem(0, it.text, it.checked) }, labels = d.labels, images = d.images.filter(FileStore::isSafeRelative),
        uid = d.uid.ifBlank { UUID.randomUUID().toString() }, sortOrder = d.sortOrder, rev = d.rev, bodyHtml = d.bodyHtml, model = d.model, language = d.language,
    )

    private fun dictationDto(r: DictationRecord) = DictationDto(
        r.id, r.createdAt.toString(), r.durationMs, r.rawText, r.text, r.tags, r.model, r.audioPath, r.latencyMs, r.status, r.error, r.enrichText, r.origin,
    )

    private fun dictation(d: DictationDto) = DictationRecord(
        d.id, Instant.parse(d.createdUtc), d.durationMs, d.rawText, d.text, d.tags, d.model, d.audioPath?.takeIf(FileStore::isSafeRelative),
        d.latencyMs, d.status, d.error, d.enrichText, d.origin,
    )
}
