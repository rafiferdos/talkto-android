package app.talkto.data

import androidx.room3.RoomRawQuery
import androidx.room3.withWriteTransaction
import androidx.sqlite.SQLiteStatement
import app.talkto.model.DictationRecord
import app.talkto.model.Interchange
import app.talkto.model.Note
import app.talkto.model.NoteColors
import app.talkto.model.NoteFilter
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import app.talkto.model.TrashPolicy
import app.talkto.model.WordEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The desktop's timestamp text ("O" format, 7 fractional digits): fixed width, so `ORDER BY` on it is chronological. */
internal object Iso {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
    fun format(t: Instant): String = fmt.format(t)
    fun parse(s: String): Instant = Instant.parse(s)
}

/** Notes, checklists, labels and the files they refer to. Mirrors the desktop `NoteStore` rules; see docs/port-spec.md. */
class NoteRepository(private val db: TalktoDatabase, private val clock: Clock = Clock.systemUTC()) {
    private val dao get() = db.notes()
    private fun now() = Iso.format(Instant.now(clock))

    // ---- write ----------------------------------------------------------------------------------

    /** Inserts (id 0) or updates a note, replacing its checklist items, labels and images. Returns it as stored. */
    suspend fun upsert(n: Note): Note {
        val now = now()
        val color = if (NoteColors.isKnown(n.color)) n.color else NoteColors.DEFAULT
        return db.withWriteTransaction {
            var id = n.id
            if (id != 0L) {
                val old = dao.row(id)
                if (old == null) {
                    id = 0   // deleted or purged while it was open for editing: keep the user's work as a new note instead of failing
                } else {
                    dao.update(
                        old.copy(
                            title = n.title, body = n.body, kind = kindText(n.kind), color = color, pinned = n.pinned, archived = n.archived,
                            trashedUtc = n.trashedAt?.let(Iso::format), updatedUtc = now, sourceDictationId = n.sourceDictationId,
                            audioPath = n.audioPath, enrichText = n.enrichText, tone = n.tone, rev = old.rev + 1, bodyHtml = n.bodyHtml,
                            model = n.model, language = n.language,
                        ),
                    )
                }
            }
            if (id == 0L) {
                id = dao.insert(
                    NoteRow(
                        title = n.title, body = n.body, kind = kindText(n.kind), color = color, pinned = n.pinned, archived = n.archived,
                        trashedUtc = n.trashedAt?.let(Iso::format), createdUtc = if (n.id == 0L) now else Iso.format(n.createdAt), updatedUtc = now,
                        sourceDictationId = n.sourceDictationId, audioPath = n.audioPath, enrichText = n.enrichText, tone = n.tone,
                        uid = n.uid, sortOrder = n.sortOrder, rev = n.rev + 1, bodyHtml = n.bodyHtml, model = n.model, language = n.language,
                    ),
                )
            }
            replaceChildren(id, n)
            get(id)!!   // read back inside the transaction: a purge cannot slip in between
        }
    }

    private suspend fun replaceChildren(id: Long, n: Note) {
        dao.deleteItems(id)
        dao.insertItems(n.items.mapIndexed { i, it -> NoteItemRow(noteId = id, text = it.text, checked = it.checked, position = i) })
        dao.deleteLabelLinks(id)
        for (name in n.labels.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }) {
            dao.ensureLabel(name)
            dao.linkLabel(id, name)
        }
        dao.deleteImages(id)
        dao.insertImages(n.images.mapIndexed { i, p -> NoteImageRow(noteId = id, path = p, position = i) })
    }

    suspend fun setPinned(id: Long, pinned: Boolean) = dao.setPinned(id, pinned, now())

    /** Archiving also unpins, as Keep does. */
    suspend fun setArchived(id: Long, archived: Boolean) = dao.setArchived(id, archived, now())

    suspend fun setColor(id: Long, color: String) = dao.setColor(id, if (NoteColors.isKnown(color)) color else NoteColors.DEFAULT, now())

    /** Moves to the trash (also unpins and unarchives); the files stay until the trash is emptied. */
    suspend fun trash(id: Long) = dao.trash(id, now())

    suspend fun restore(id: Long) = dao.restore(id, now())

    /** Writes the manual order of these notes (first = top of its group). Notes created later start at 0, so they come first. */
    suspend fun reorder(idsInOrder: List<Long>) = db.withWriteTransaction { idsInOrder.forEachIndexed { i, id -> dao.setSortOrder(id, i + 1) } }

    /** Deletes for good. Returns the audio and image files that belonged to it and that no other note still uses. */
    suspend fun deletePermanently(id: Long): List<String> = deleteIds(listOf(id))

    suspend fun emptyTrash(): List<String> = db.withWriteTransaction { deleteIds(dao.trashedIds()) }

    /** Removes notes that have been in the trash longer than the retention (7 days); returns their orphaned files. */
    suspend fun purgeTrash(now: Instant = Instant.now(clock)): List<String> =
        db.withWriteTransaction { deleteIds(dao.expiredIds(Iso.format(TrashPolicy.cutoff(now)))) }

    private suspend fun deleteIds(ids: List<Long>): List<String> {
        if (ids.isEmpty()) return emptyList()
        return db.withWriteTransaction {
            val files = ids.chunked(IN_LIMIT).flatMap { dao.audioOf(it) + dao.imagePathsOf(it) }
            ids.chunked(IN_LIMIT).forEach { dao.deleteNotes(it) }
            // a file that a surviving note still points at (two notes made from one recording) must not be deleted
            files.distinct().filter { !dao.isReferenced(it) }
        }
    }

    /** Of these files, the ones no note refers to any more (safe for the caller to delete). */
    suspend fun unreferenced(paths: Collection<String>): List<String> = paths.filter { !dao.isReferenced(it) }

    /** Adds a note from an export file as written (timestamps, rev and sort order kept). False when its uid is already here. */
    suspend fun importNote(n: Note, sourceDictationId: Long?): Boolean = db.withWriteTransaction {
        if (dao.uidCount(n.uid) > 0) return@withWriteTransaction false
        val id = dao.insert(
            NoteRow(
                title = n.title, body = n.body, kind = kindText(n.kind), color = n.color, pinned = n.pinned, archived = n.archived,
                trashedUtc = n.trashedAt?.let(Iso::format), createdUtc = Iso.format(n.createdAt), updatedUtc = Iso.format(n.updatedAt),
                sourceDictationId = sourceDictationId, audioPath = n.audioPath, enrichText = n.enrichText, tone = n.tone,
                uid = n.uid, sortOrder = n.sortOrder, rev = n.rev, bodyHtml = n.bodyHtml, model = n.model, language = n.language,
            ),
        )
        replaceChildren(id, n)
        true
    }

    // ---- read -----------------------------------------------------------------------------------

    /** Every note in every state (notes, archive, trash), oldest first: what an export writes. */
    suspend fun all(): List<Note> = load(dao.rows(RoomRawQuery("SELECT * FROM notes ORDER BY id")))

    suspend fun get(id: Long): Note? = dao.row(id)?.let { load(listOf(it)).firstOrNull() }

    /** One note, again whenever anything about it changes (the editor reloads when a voice recording adds words to it). Null once it is gone. */
    fun observe(id: Long): Flow<Note?> = db.invalidationTracker.createFlow("notes", "note_items", "labels", "note_labels", "note_images").map { get(id) }

    /** Notes for a view, pinned first, then manual order, then most recently edited. Search terms must all match title, body, an item or a label. */
    suspend fun query(f: NoteFilter, limit: Int = 2000): List<Note> {
        val where = StringBuilder()
        val binds = mutableListOf<Any>()
        when (f.view) {
            NoteView.Notes -> where.append("WHERE n.trashed_utc IS NULL AND n.archived = 0")
            NoteView.Archive -> where.append("WHERE n.trashed_utc IS NULL AND n.archived = 1")
            NoteView.Trash -> where.append("WHERE n.trashed_utc IS NOT NULL")
        }
        for (term in (f.search ?: "").split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            where.append(" AND (n.title LIKE ? ESCAPE '\\' OR n.body LIKE ? ESCAPE '\\'")
            where.append(" OR EXISTS(SELECT 1 FROM note_items x WHERE x.note_id = n.id AND x.text LIKE ? ESCAPE '\\')")
            where.append(" OR EXISTS(SELECT 1 FROM note_labels nl JOIN labels l ON l.id = nl.label_id WHERE nl.note_id = n.id AND l.name LIKE ? ESCAPE '\\'))")
            val p = "%" + escapeLike(term) + "%"
            repeat(4) { binds += p }
        }
        f.label?.let { where.append(" AND EXISTS(SELECT 1 FROM note_labels nl JOIN labels l ON l.id = nl.label_id WHERE nl.note_id = n.id AND l.name = ?)"); binds += it }
        f.color?.let { where.append(" AND n.color = ?"); binds += it }
        if (f.hasImages == true) where.append(" AND EXISTS(SELECT 1 FROM note_images x WHERE x.note_id = n.id)")
        if (f.hasAudio == true) where.append(" AND n.audio_path IS NOT NULL")
        f.kind?.let { where.append(" AND n.kind = ?"); binds += kindText(it) }
        f.tone?.let { where.append(" AND n.tone = ?"); binds += it }
        where.append(
            if (f.view == NoteView.Trash) " ORDER BY n.trashed_utc DESC, n.id DESC"
            else " ORDER BY n.pinned DESC, n.sort_order ASC, n.updated_utc DESC, n.id DESC",
        )
        where.append(" LIMIT ?"); binds += limit.toLong()

        val raw = RoomRawQuery("SELECT n.* FROM notes n $where") { st -> binds.forEachIndexed { i, v -> st.bind(i + 1, v) } }
        return load(dao.rows(raw))
    }

    /** Re-runs [query] whenever any notes table changes. */
    fun observe(f: NoteFilter, limit: Int = 2000): Flow<List<Note>> =
        db.invalidationTracker.createFlow("notes", "note_items", "labels", "note_labels", "note_images").map { query(f, limit) }

    // ---- labels ---------------------------------------------------------------------------------

    suspend fun labels(): List<String> = dao.labelNames()

    /** Creates a label that no note carries yet (the Edit labels screen). An existing name (any case) is left as it is. */
    suspend fun createLabel(name: String) {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "A label needs a name." }
        dao.ensureLabel(clean)
    }

    fun observeLabels(): Flow<List<String>> = db.invalidationTracker.createFlow("labels").map { dao.labelNames() }

    /** Renames a label; refuses a name another label already has (case-insensitive). */
    suspend fun renameLabel(oldName: String, newName: String) {
        val clean = newName.trim()
        require(clean.isNotEmpty()) { "A label needs a name." }
        db.withWriteTransaction {
            require(dao.labelClashes(clean, oldName) == 0) { "A label called '$clean' already exists." }
            dao.touchNotesWithLabel(oldName)
            dao.renameLabel(oldName, clean)
        }
    }

    suspend fun deleteLabel(name: String) = db.withWriteTransaction {
        dao.touchNotesWithLabel(name)
        dao.deleteLabel(name)
    }

    // ---- plumbing -------------------------------------------------------------------------------

    private suspend fun load(rows: List<NoteRow>): List<Note> {
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { it.id }.chunked(IN_LIMIT)
        val items = ids.flatMap { dao.items(it) }.groupBy { it.noteId }
        val labels = ids.flatMap { dao.labelsOf(it) }.groupBy({ it.noteId }, { it.name })
        val images = ids.flatMap { dao.images(it) }.groupBy({ it.noteId }, { it.path })
        return rows.map { r ->
            Note(
                id = r.id, title = r.title, body = r.body, kind = if (r.kind == "list") NoteKind.List else NoteKind.Text, color = r.color,
                pinned = r.pinned, archived = r.archived, trashedAt = r.trashedUtc?.let(Iso::parse),
                createdAt = Iso.parse(r.createdUtc), updatedAt = Iso.parse(r.updatedUtc), sourceDictationId = r.sourceDictationId,
                audioPath = r.audioPath, enrichText = r.enrichText, tone = r.tone,
                items = items[r.id].orEmpty().map { NoteItem(it.id, it.text, it.checked) },
                labels = labels[r.id].orEmpty(), images = images[r.id].orEmpty(),
                uid = r.uid, sortOrder = r.sortOrder, rev = r.rev, bodyHtml = r.bodyHtml, model = r.model, language = r.language,
            )
        }
    }

    private fun kindText(k: NoteKind) = if (k == NoteKind.List) "list" else "text"

    private companion object {
        /** Bound variables per IN (...) list. The bundled SQLite allows 32766, older system ones 999: stay well under both. */
        const val IN_LIMIT = 500
    }
}

internal fun escapeLike(term: String) = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

private fun SQLiteStatement.bind(index: Int, value: Any) {
    when (value) {
        is String -> bindText(index, value)
        is Long -> bindLong(index, value)
        else -> error("unsupported bind type ${value::class}")
    }
}

/** Dictation history and the personal word list. */
class DictationRepository(private val db: TalktoDatabase) {
    private val dao get() = db.dictations()
    private val tagsSerializer = ListSerializer(String.serializer())

    suspend fun insert(r: DictationRecord): Long = dao.insert(
        DictationRow(
            createdUtc = Iso.format(r.createdAt), durationMs = r.durationMs, rawText = r.rawText, text = r.text,
            tagsJson = Json.encodeToString(tagsSerializer, r.tags), model = r.model, audioPath = r.audioPath,
            latencyMs = r.latencyMs, status = r.status, error = r.error, enrichText = r.enrichText, origin = r.origin,
        ),
    )

    suspend fun get(id: Long): DictationRecord? = dao.get(id)?.let(::record)

    /** Newest first. A blank query lists everything; `%` and `_` in the query are literal. */
    suspend fun search(query: String?, limit: Int = 200, offset: Int = 0): List<DictationRecord> {
        val q = query?.trim()
        val rows = if (q.isNullOrEmpty()) dao.page(limit, offset) else dao.search("%" + escapeLike(q) + "%", limit, offset)
        return rows.map(::record)
    }

    fun observe(query: String?, limit: Int = 200): Flow<List<DictationRecord>> =
        db.invalidationTracker.createFlow("dictations").map { search(query, limit) }

    /** Replaces what a dictation says (and its tone marks), e.g. after the recording was heard again or cleaned up. The first version stays in raw_text. */
    suspend fun updateText(id: Long, text: String, enrich: String?): Boolean = dao.updateText(id, text, enrich) > 0

    suspend fun delete(id: Long): Boolean = dao.delete(id) > 0

    /** Every dictation, oldest first: what an export writes. */
    suspend fun all(): List<DictationRecord> = dao.all().map(::record)

    /** Adds a dictation from an export unless an identical one (same time and raw text) exists. Returns its id here and whether it was new. */
    suspend fun importRecord(r: DictationRecord): Pair<Long, Boolean> {
        val same = dao.sameAs(Iso.format(r.createdAt), r.rawText)
        return if (same != null) same to false else insert(r.copy(id = 0)) to true
    }

    suspend fun words(): List<WordEntry> = dao.words().map { WordEntry(it.find, it.replace, it.id) }

    fun observeWords(): Flow<List<WordEntry>> = db.invalidationTracker.createFlow("words").map { words() }

    suspend fun addWord(find: String, replace: String): Long {
        requireFind(find)
        return db.withWriteTransaction {
            require(dao.wordClashes(find, 0) == 0) { "'$find' is already in the word list." }
            dao.insertWord(WordRow(find = find, replace = replace))
        }
    }

    suspend fun updateWord(id: Long, find: String, replace: String) {
        requireFind(find)
        db.withWriteTransaction {
            require(dao.wordClashes(find, id) == 0) { "'$find' is already in the word list." }
            dao.updateWord(id, find, replace)
        }
    }

    suspend fun deleteWord(id: Long) = dao.deleteWord(id)

    private fun requireFind(find: String) = require(find.isNotBlank()) { "The word to find can't be empty." }

    private fun record(r: DictationRow) = DictationRecord(
        r.id, Iso.parse(r.createdUtc), r.durationMs, r.rawText, r.text, Json.decodeFromString(tagsSerializer, r.tagsJson),
        r.model, r.audioPath, r.latencyMs, r.status, r.error, r.enrichText, r.origin,
    )
}

class ImportResult(val notesAdded: Int, val notesSkipped: Int, val dictationsAdded: Int, val wordsAdded: Int, val tasksAdded: Int = 0)

/** Reads and writes `talkto-export-v1.json` (see docs/interchange.md). Importing never changes or deletes anything already here. */
class BackupRepository(private val db: TalktoDatabase, private val notes: NoteRepository, private val dictations: DictationRepository, private val tasks: TaskRepository = TaskRepository(db), private val meetings: MeetingRepository = MeetingRepository(db)) {
    suspend fun snapshot(): Interchange.Snapshot = Interchange.Snapshot(notes.all(), dictations.all(), dictations.words(), tasks.board(), meetings.allFull())

    suspend fun export(app: String, now: Instant = Instant.now()): String = Interchange.encode(snapshot(), now, app)

    /** All or nothing: one transaction, so a file that fails halfway leaves the database as it was. Throws IllegalArgumentException for a bad file. */
    suspend fun import(text: String): ImportResult {
        val s = Interchange.decode(text)
        return db.withWriteTransaction {
            val idMap = HashMap<Long, Long>()
            var dictationsAdded = 0
            for (d in s.dictations) {
                val (id, isNew) = dictations.importRecord(d)
                if (isNew) dictationsAdded++
                idMap[d.id] = id
            }
            var added = 0
            for (n in s.notes) if (notes.importNote(n, n.sourceDictationId?.let(idMap::get))) added++
            val tasksAdded = tasks.importBoard(s.board.copy(tasks = s.board.tasks.map { it.copy(sourceDictationId = it.sourceDictationId?.let(idMap::get)) }))
            val have = dictations.words().map { it.find.lowercase() }.toMutableSet()
            var words = 0
            for (w in s.words) if (w.find.isNotBlank() && have.add(w.find.lowercase())) { dictations.addWord(w.find, w.replace); words++ }
            for (m in s.meetings) meetings.import(m)
            ImportResult(added, s.notes.size - added, dictationsAdded, words, tasksAdded)
        }
    }
}
