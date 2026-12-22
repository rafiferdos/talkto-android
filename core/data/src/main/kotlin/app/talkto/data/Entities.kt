package app.talkto.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

// Same tables and column names as the desktop's schema 2, plus three Android-only columns on notes (uid, sort_order, rev).
// Timestamps are ISO-8601 UTC text with seven fractional digits (the desktop's "O" format), so they sort as text.

@Entity(
    tableName = "notes",
    indices = [Index("uid", unique = true), Index(value = ["pinned", "sort_order", "updated_utc", "id"], name = "idx_notes_order")],
)
data class NoteRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String = "",
    val body: String = "",
    val kind: String = "text",
    val color: String = "Default",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    @ColumnInfo(name = "trashed_utc") val trashedUtc: String? = null,
    @ColumnInfo(name = "created_utc") val createdUtc: String,
    @ColumnInfo(name = "updated_utc") val updatedUtc: String,
    @ColumnInfo(name = "source_dictation_id") val sourceDictationId: Long? = null,
    @ColumnInfo(name = "audio_path") val audioPath: String? = null,
    @ColumnInfo(name = "enrich_text") val enrichText: String? = null,
    val tone: String? = null,
    val uid: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    val rev: Long = 0,
    @ColumnInfo(name = "body_html") val bodyHtml: String? = null,
    /** The speech model that made the tone marks in [enrichText]; null for a typed note. */
    val model: String? = null,
    val language: String? = null,
)

@Entity(
    tableName = "note_items",
    foreignKeys = [ForeignKey(NoteRow::class, parentColumns = ["id"], childColumns = ["note_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["note_id", "position"])],
)
data class NoteItemRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "note_id") val noteId: Long,
    val text: String,
    val checked: Boolean,
    val position: Int,
)

@Entity(tableName = "labels", indices = [Index("name", unique = true)])
data class LabelRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

@Entity(
    tableName = "note_labels",
    primaryKeys = ["note_id", "label_id"],
    foreignKeys = [
        ForeignKey(NoteRow::class, parentColumns = ["id"], childColumns = ["note_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(LabelRow::class, parentColumns = ["id"], childColumns = ["label_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("label_id")],
)
data class NoteLabelRow(
    @ColumnInfo(name = "note_id") val noteId: Long,
    @ColumnInfo(name = "label_id") val labelId: Long,
)

@Entity(
    tableName = "note_images",
    foreignKeys = [ForeignKey(NoteRow::class, parentColumns = ["id"], childColumns = ["note_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["note_id", "position"])],
)
data class NoteImageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "note_id") val noteId: Long,
    val path: String,
    val position: Int,
)

@Entity(tableName = "dictations", indices = [Index(value = ["created_utc", "id"], name = "idx_dictations_created")])
data class DictationRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "created_utc") val createdUtc: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "raw_text") val rawText: String,
    val text: String,
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    val model: String,
    @ColumnInfo(name = "audio_path") val audioPath: String? = null,
    @ColumnInfo(name = "latency_ms") val latencyMs: Long,
    val status: String,
    val error: String? = null,
    /** Kitten's annotated text (the tone tags), so a dictation can show how it sounded. Null for older ones. */
    @ColumnInfo(name = "enrich_text") val enrichText: String? = null,
    /** Where it was dictated: app, bubble, keyboard or tile. */
    @ColumnInfo(defaultValue = "app") val origin: String = "app",
)

@Entity(tableName = "words", indices = [Index("find", unique = true)])
data class WordRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val find: String,
    val replace: String,
)

@Entity(tableName = "tasks", indices = [Index(value = ["done_at", "due_at"], name = "idx_tasks_state")])
data class TaskRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    @ColumnInfo(defaultValue = "") val detail: String = "",
    /** A JSON list of strings. */
    @ColumnInfo(defaultValue = "[]") val steps: String = "[]",
    @ColumnInfo(name = "due_at") val dueAt: Long? = null,
    @ColumnInfo(name = "due_has_time", defaultValue = "0") val dueHasTime: Boolean = false,
    @ColumnInfo(name = "remind_at") val remindAt: Long? = null,
    /** daily, weekdays, weekly or monthly. */
    val repeat: String? = null,
    @ColumnInfo(defaultValue = "0") val priority: Int = 0,
    @ColumnInfo(name = "done_at") val doneAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "source_dictation_id") val sourceDictationId: Long? = null,
    @ColumnInfo(defaultValue = "0") val sort: Int = 0,
    @ColumnInfo(name = "project_id", defaultValue = "1") val projectId: Long = 1,
    @ColumnInfo(name = "section_id") val sectionId: Long? = null,
    @ColumnInfo(name = "parent_id") val parentId: Long? = null,
    @ColumnInfo(name = "deadline_at") val deadlineAt: Long? = null,
    @ColumnInfo(name = "duration_min") val durationMin: Int? = null,
    @ColumnInfo(name = "repeat_from_done", defaultValue = "0") val repeatFromDone: Boolean = false,
)

@Entity(tableName = "projects")
data class ProjectRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: String,
    val favorite: Boolean,
    val archived: Boolean,
    @ColumnInfo(name = "parent_id") val parentId: Long?,
    val view: String,
    val sort: Int,
)

@Entity(tableName = "sections")
data class SectionRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, @ColumnInfo(name = "project_id") val projectId: Long, val name: String, val sort: Int)

/** A label of the Tasks area (notes have their own `labels` table). */
@Entity(tableName = "labels_t")
data class TaskLabelRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val color: String, val favorite: Boolean)

@Entity(tableName = "task_labels", primaryKeys = ["task_id", "label_id"])
data class TaskLabelLink(@ColumnInfo(name = "task_id") val taskId: Long, @ColumnInfo(name = "label_id") val labelId: Long)

@Entity(tableName = "comments")
data class CommentRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "task_id") val taskId: Long,
    val text: String,
    @ColumnInfo(name = "audio_path") val audioPath: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "file_path") val filePath: String? = null,
)

@Entity(tableName = "reminders", indices = [Index(value = ["task_id"], name = "idx_reminders_task")])
data class ReminderRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "task_id") val taskId: Long,
    val at: Long?,
    @ColumnInfo(name = "offset_min") val offsetMin: Int?,
)

@Entity(tableName = "activity")
data class ActivityRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    @ColumnInfo(name = "task_id") val taskId: Long,
    val title: String,
    val at: Long,
    val priority: Int,
    @ColumnInfo(name = "project_id") val projectId: Long,
)

/** A (note, label name) pair read back for a batch of notes. */
data class NoteLabelName(
    @ColumnInfo(name = "note_id") val noteId: Long,
    val name: String,
)

// ---- meetings (1.0): their own tables; nothing older refers to them ----

@Entity(tableName = "meetings", indices = [Index("uid", unique = true), Index(value = ["created_at"], name = "idx_meetings_created")])
data class MeetingRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    val origin: String,
    val app: String?,
    val language: String,
    @ColumnInfo(name = "audio_path") val audioPath: String?,
    val status: String,
    val step: String,
    val tries: Int,
    val error: String?,
    @ColumnInfo(name = "speech_model") val speechModel: String?,
    /** JSON of [app.talkto.model.MeetingSummary]. */
    val summary: String?,
    @ColumnInfo(name = "summary_edited") val summaryEdited: Boolean,
    val offer: String?,
    /** The statements of the parts already read, a JSON list per part, so a stopped summary goes on where it was. */
    val parts: String?,
    val notes: String,
)

@Entity(
    tableName = "meeting_speakers", primaryKeys = ["meeting_id", "speaker"],
    foreignKeys = [ForeignKey(MeetingRow::class, parentColumns = ["id"], childColumns = ["meeting_id"], onDelete = ForeignKey.CASCADE)],
)
data class MeetingSpeakerRow(@ColumnInfo(name = "meeting_id") val meetingId: Long, val speaker: Int, val name: String)

@Entity(
    tableName = "meeting_segments",
    foreignKeys = [ForeignKey(MeetingRow::class, parentColumns = ["id"], childColumns = ["meeting_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["meeting_id", "start_ms"])],
)
data class MeetingSegmentRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "meeting_id") val meetingId: Long,
    @ColumnInfo(name = "start_ms") val startMs: Long,
    @ColumnInfo(name = "end_ms") val endMs: Long,
    val speaker: Int,
    /** Null until it was heard. */
    val text: String?,
    val language: String?,
    val mark: String?,
)

@Entity(
    tableName = "meeting_marks",
    foreignKeys = [ForeignKey(MeetingRow::class, parentColumns = ["id"], childColumns = ["meeting_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("meeting_id")],
)
data class MeetingMarkRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, @ColumnInfo(name = "meeting_id") val meetingId: Long, @ColumnInfo(name = "at_ms") val atMs: Long, val note: String?)
