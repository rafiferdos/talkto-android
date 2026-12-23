package app.talkto.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.RawQuery
import androidx.room3.RoomRawQuery
import androidx.room3.Update

@Dao
interface NoteDao {
    @Insert suspend fun insert(row: NoteRow): Long
    @Update suspend fun update(row: NoteRow): Int
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun row(id: Long): NoteRow?
    @RawQuery suspend fun rows(query: RoomRawQuery): List<NoteRow>

    @Query("SELECT * FROM note_items WHERE note_id IN (:ids) ORDER BY note_id, position") suspend fun items(ids: List<Long>): List<NoteItemRow>
    @Query(
        "SELECT nl.note_id AS note_id, l.name AS name FROM note_labels nl JOIN labels l ON l.id = nl.label_id " +
            "WHERE nl.note_id IN (:ids) ORDER BY l.name COLLATE NOCASE",
    )
    suspend fun labelsOf(ids: List<Long>): List<NoteLabelName>
    @Query("SELECT * FROM note_images WHERE note_id IN (:ids) ORDER BY note_id, position") suspend fun images(ids: List<Long>): List<NoteImageRow>

    @Insert suspend fun insertItems(items: List<NoteItemRow>)
    @Insert suspend fun insertImages(images: List<NoteImageRow>)
    @Query("DELETE FROM note_items WHERE note_id = :id") suspend fun deleteItems(id: Long)
    @Query("DELETE FROM note_labels WHERE note_id = :id") suspend fun deleteLabelLinks(id: Long)
    @Query("DELETE FROM note_images WHERE note_id = :id") suspend fun deleteImages(id: Long)
    @Query("INSERT OR IGNORE INTO labels(name) VALUES(:name)") suspend fun ensureLabel(name: String)
    @Query("INSERT OR IGNORE INTO note_labels(note_id, label_id) SELECT :noteId, id FROM labels WHERE name = :name")
    suspend fun linkLabel(noteId: Long, name: String)

    @Query("SELECT name FROM labels ORDER BY name COLLATE NOCASE") suspend fun labelNames(): List<String>
    @Query("SELECT COUNT(*) FROM labels WHERE name = :name AND name != :except") suspend fun labelClashes(name: String, except: String): Int
    @Query("UPDATE labels SET name = :new WHERE name = :old") suspend fun renameLabel(old: String, new: String): Int
    @Query("DELETE FROM labels WHERE name = :name") suspend fun deleteLabel(name: String)
    // a label change alters every note that carries it: bump their rev so a later sync sees the change
    @Query("UPDATE notes SET rev = rev + 1 WHERE id IN (SELECT nl.note_id FROM note_labels nl JOIN labels l ON l.id = nl.label_id WHERE l.name = :name)")
    suspend fun touchNotesWithLabel(name: String)

    @Query("UPDATE notes SET pinned = :v, archived = CASE WHEN :v THEN 0 ELSE archived END, updated_utc = :now, rev = rev + 1 WHERE id = :id")
    suspend fun setPinned(id: Long, v: Boolean, now: String)
    @Query("UPDATE notes SET archived = :v, pinned = CASE WHEN :v THEN 0 ELSE pinned END, updated_utc = :now, rev = rev + 1 WHERE id = :id")
    suspend fun setArchived(id: Long, v: Boolean, now: String)
    @Query("UPDATE notes SET color = :color, updated_utc = :now, rev = rev + 1 WHERE id = :id")
    suspend fun setColor(id: Long, color: String, now: String)
    @Query("UPDATE notes SET trashed_utc = :now, pinned = 0, archived = 0, rev = rev + 1 WHERE id = :id")
    suspend fun trash(id: Long, now: String)
    @Query("UPDATE notes SET trashed_utc = NULL, updated_utc = :now, rev = rev + 1 WHERE id = :id")
    suspend fun restore(id: Long, now: String)
    @Query("UPDATE notes SET sort_order = :order, rev = rev + 1 WHERE id = :id") suspend fun setSortOrder(id: Long, order: Int)

    @Query("SELECT audio_path FROM notes WHERE id IN (:ids) AND audio_path IS NOT NULL") suspend fun audioOf(ids: List<Long>): List<String>
    @Query("SELECT path FROM note_images WHERE note_id IN (:ids)") suspend fun imagePathsOf(ids: List<Long>): List<String>
    @Query("DELETE FROM notes WHERE id IN (:ids)") suspend fun deleteNotes(ids: List<Long>)
    @Query("SELECT id FROM notes WHERE trashed_utc IS NOT NULL") suspend fun trashedIds(): List<Long>
    @Query("SELECT id FROM notes WHERE trashed_utc IS NOT NULL AND trashed_utc < :cutoff") suspend fun expiredIds(cutoff: String): List<Long>
    @Query("SELECT EXISTS(SELECT 1 FROM notes WHERE audio_path = :p) OR EXISTS(SELECT 1 FROM note_images WHERE path = :p) OR EXISTS(SELECT 1 FROM dictations WHERE audio_path = :p)")
    suspend fun isReferenced(p: String): Boolean

    @Query("SELECT COUNT(*) FROM notes WHERE uid = :uid") suspend fun uidCount(uid: String): Int
}

@Dao
interface TaskDao {
    @Insert suspend fun insert(row: TaskRow): Long
    @Update suspend fun update(row: TaskRow): Int
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun get(id: Long): TaskRow?
    @Query("SELECT * FROM tasks WHERE done_at IS NULL ORDER BY CASE WHEN due_at IS NULL THEN 1 ELSE 0 END, due_at, sort, id") suspend fun open(): List<TaskRow>
    @Query("SELECT * FROM tasks WHERE done_at IS NOT NULL ORDER BY done_at DESC LIMIT :limit") suspend fun done(limit: Int): List<TaskRow>
    @Query("SELECT * FROM tasks ORDER BY id") suspend fun all(): List<TaskRow>
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun delete(id: Long): Int
    @Query("SELECT id FROM tasks WHERE parent_id = :id") suspend fun children(id: Long): List<Long>

    @Query("SELECT * FROM projects ORDER BY sort, id") suspend fun projects(): List<ProjectRow>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(row: ProjectRow): Long
    @Update suspend fun update(row: ProjectRow): Int
    @Query("DELETE FROM projects WHERE id = :id") suspend fun deleteProject(id: Long)

    @Query("SELECT * FROM sections ORDER BY sort, id") suspend fun sections(): List<SectionRow>
    @Insert suspend fun insert(row: SectionRow): Long
    @Update suspend fun update(row: SectionRow): Int
    @Query("DELETE FROM sections WHERE id = :id") suspend fun deleteSection(id: Long)

    @Query("SELECT * FROM labels_t ORDER BY name") suspend fun labels(): List<TaskLabelRow>
    @Insert suspend fun insert(row: TaskLabelRow): Long
    @Update suspend fun update(row: TaskLabelRow): Int
    @Query("DELETE FROM labels_t WHERE id = :id") suspend fun deleteLabel(id: Long)

    @Query("SELECT * FROM task_labels") suspend fun labelLinks(): List<TaskLabelLink>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(row: TaskLabelLink)
    @Query("DELETE FROM task_labels WHERE task_id = :taskId") suspend fun unlabel(taskId: Long)

    @Query("SELECT * FROM comments ORDER BY created_at, id") suspend fun comments(): List<CommentRow>
    @Insert suspend fun insert(row: CommentRow): Long
    @Update suspend fun update(row: CommentRow): Int
    @Query("DELETE FROM comments WHERE id = :id") suspend fun deleteComment(id: Long)
    @Query("DELETE FROM comments WHERE task_id = :taskId") suspend fun deleteCommentsOf(taskId: Long)

    @Query("SELECT * FROM reminders") suspend fun reminderRows(): List<ReminderRow>
    @Insert suspend fun insert(row: ReminderRow): Long
    @Query("DELETE FROM reminders WHERE task_id = :taskId") suspend fun deleteRemindersOf(taskId: Long)

    @Query("SELECT * FROM activity ORDER BY at, id") suspend fun activity(): List<ActivityRow>
    @Insert suspend fun insert(row: ActivityRow): Long
    @Query("DELETE FROM activity WHERE id = :id") suspend fun deleteActivity(id: Long)
}

@Dao
interface DictationDao {
    @Insert suspend fun insert(row: DictationRow): Long
    @Query("SELECT * FROM dictations WHERE id = :id") suspend fun get(id: Long): DictationRow?
    @Query("SELECT * FROM dictations ORDER BY created_utc DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun page(limit: Int, offset: Int): List<DictationRow>
    @Query("SELECT * FROM dictations WHERE text LIKE :pattern ESCAPE '\\' ORDER BY created_utc DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun search(pattern: String, limit: Int, offset: Int): List<DictationRow>
    @Query("UPDATE dictations SET text = :text, enrich_text = :enrich WHERE id = :id") suspend fun updateText(id: Long, text: String, enrich: String?): Int
    @Query("DELETE FROM dictations WHERE id = :id") suspend fun delete(id: Long): Int
    @Query("SELECT * FROM dictations ORDER BY id") suspend fun all(): List<DictationRow>
    @Query("SELECT id FROM dictations WHERE created_utc = :created AND raw_text = :raw LIMIT 1") suspend fun sameAs(created: String, raw: String): Long?

    @Insert suspend fun insertWord(row: WordRow): Long
    @Query("UPDATE words SET find = :find, replace = :replace WHERE id = :id") suspend fun updateWord(id: Long, find: String, replace: String)
    @Query("DELETE FROM words WHERE id = :id") suspend fun deleteWord(id: Long)
    @Query("SELECT * FROM words ORDER BY find COLLATE NOCASE") suspend fun words(): List<WordRow>
    @Query("SELECT COUNT(*) FROM words WHERE find = :find AND id != :exceptId") suspend fun wordClashes(find: String, exceptId: Long): Int
}

/** Each write names its columns: the work in the background and the open page change the same meeting at the same time. */
@Dao
interface MeetingDao {
    @Insert suspend fun insert(row: MeetingRow): Long
    @Insert suspend fun insertSegments(rows: List<MeetingSegmentRow>): List<Long>
    @Insert suspend fun insertMark(row: MeetingMarkRow): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSpeaker(row: MeetingSpeakerRow)

    @Query("SELECT * FROM meetings WHERE id = :id") suspend fun get(id: Long): MeetingRow?
    @Query("SELECT id FROM meetings WHERE uid = :uid") suspend fun idOf(uid: String): Long?
    @Query("SELECT * FROM meetings ORDER BY created_at DESC, id DESC") suspend fun all(): List<MeetingRow>
    @Query("""SELECT * FROM meetings WHERE title LIKE :p ESCAPE '\' OR notes LIKE :p ESCAPE '\' OR summary LIKE :p ESCAPE '\' OR app LIKE :p ESCAPE '\'
        OR id IN (SELECT meeting_id FROM meeting_segments WHERE text LIKE :p ESCAPE '\') OR id IN (SELECT meeting_id FROM meeting_speakers WHERE name LIKE :p ESCAPE '\')
        OR id IN (SELECT meeting_id FROM meeting_marks WHERE note LIKE :p ESCAPE '\') ORDER BY created_at DESC, id DESC""")
    suspend fun search(p: String): List<MeetingRow>
    @Query("SELECT * FROM meeting_segments WHERE meeting_id = :id ORDER BY start_ms, id") suspend fun segments(id: Long): List<MeetingSegmentRow>
    @Query("SELECT text FROM meeting_segments WHERE meeting_id = :id AND text LIKE :p ESCAPE '\\' ORDER BY start_ms, id LIMIT 1") suspend fun lineWith(id: Long, p: String): String?
    @Query("SELECT * FROM meeting_speakers WHERE meeting_id = :id") suspend fun speakers(id: Long): List<MeetingSpeakerRow>
    @Query("SELECT * FROM meeting_marks WHERE meeting_id = :id ORDER BY at_ms, id") suspend fun marks(id: Long): List<MeetingMarkRow>
    @Query("SELECT * FROM meetings WHERE status IN ('Waiting', 'Working') OR (status = 'Ready' AND step = 'Better') ORDER BY created_at, id") suspend fun unfinished(): List<MeetingRow>
    @Query("SELECT * FROM meetings WHERE status = 'Recording'") suspend fun cutOff(): List<MeetingRow>
    @Query("SELECT * FROM meetings WHERE audio_path IS NOT NULL AND created_at < :before AND status = 'Ready'") suspend fun withAudioBefore(before: Long): List<MeetingRow>
    @Query("SELECT COUNT(*) FROM meeting_segments WHERE meeting_id = :id AND text IS NULL") suspend fun linesLeft(id: Long): Int
    @Query("SELECT parts FROM meetings WHERE id = :id") suspend fun parts(id: Long): String?

    @Query("UPDATE meetings SET title = :title, updated_at = :now WHERE id = :id") suspend fun setTitle(id: Long, title: String, now: Long)
    @Query("UPDATE meetings SET notes = :notes, updated_at = :now WHERE id = :id") suspend fun setNotes(id: Long, notes: String, now: Long)
    @Query("UPDATE meetings SET language = :language WHERE id = :id") suspend fun setLanguage(id: Long, language: String)
    @Query("UPDATE meetings SET duration_ms = :ms, audio_path = :audio WHERE id = :id") suspend fun setAudio(id: Long, audio: String?, ms: Long)
    @Query("UPDATE meetings SET status = :status, step = :step, tries = :tries, error = :error WHERE id = :id") suspend fun setProgress(id: Long, status: String, step: String, tries: Int, error: String?)
    @Query("UPDATE meetings SET speech_model = :model WHERE id = :id") suspend fun setSpeechModel(id: Long, model: String?)
    @Query("UPDATE meetings SET parts = :parts WHERE id = :id") suspend fun setParts(id: Long, parts: String?)
    @Query("UPDATE meetings SET summary = :summary, summary_edited = :edited, offer = :offer, updated_at = :now WHERE id = :id") suspend fun setSummary(id: Long, summary: String?, edited: Boolean, offer: String?, now: Long)
    @Query("UPDATE meeting_segments SET text = :text, language = :language WHERE id = :id") suspend fun setText(id: Long, text: String, language: String?)
    @Query("UPDATE meeting_segments SET language = :language WHERE id = :id") suspend fun setLineLanguage(id: Long, language: String)
    @Query("UPDATE meeting_segments SET mark = :mark WHERE id = :id") suspend fun setMark(id: Long, mark: String?)
    @Query("UPDATE meeting_segments SET speaker = :speaker WHERE id = :id") suspend fun setSpeaker(id: Long, speaker: Int)
    @Query("UPDATE meeting_segments SET speaker = :into WHERE meeting_id = :id AND speaker = :from") suspend fun moveSpeaker(id: Long, from: Int, into: Int)
    @Query("UPDATE meeting_marks SET note = :note WHERE id = :id") suspend fun setMarkNote(id: Long, note: String?)

    @Query("DELETE FROM meeting_segments WHERE meeting_id = :id") suspend fun deleteSegments(id: Long)
    @Query("DELETE FROM meeting_speakers WHERE meeting_id = :id AND speaker = :speaker") suspend fun deleteSpeaker(id: Long, speaker: Int)
    @Query("DELETE FROM meeting_marks WHERE id = :id") suspend fun deleteMark(id: Long)
    @Query("DELETE FROM meetings WHERE id = :id") suspend fun delete(id: Long)
}
