package app.talkto.model

import java.time.Instant
import java.util.UUID

enum class NoteKind { Text, List }

/** Which notes a query returns (Keep's Notes / Archive / Trash). */
enum class NoteView { Notes, Archive, Trash }

data class NoteItem(val id: Long, val text: String, val checked: Boolean)

/**
 * A note as the desktop stores it (schema 2) plus three Android-only fields a later sync needs:
 * [uid] (stable across devices, integer ids are not), [sortOrder] (drag reorder; 0 keeps the desktop order) and [rev].
 */
data class Note(
    val id: Long,
    val title: String,
    val body: String,
    val kind: NoteKind,
    val color: String,
    val pinned: Boolean,
    val archived: Boolean,
    val trashedAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val sourceDictationId: Long?,
    val audioPath: String?,
    val enrichText: String?,
    val tone: String?,
    val items: List<NoteItem>,
    val labels: List<String>,
    val images: List<String>,
    val uid: String = UUID.randomUUID().toString(),
    val sortOrder: Int = 0,
    val rev: Long = 0,
    /** The body with its formatting (colour, highlight, bold...) as HTML; [body] is always the same words as plain text, so search, export and cleanup never read this. Null for a note never formatted. */
    val bodyHtml: String? = null,
    /** The speech model whose tone marks [enrichText] holds (null for a typed note); the editor shows the tone lens only when that model senses tone. */
    val model: String? = null,
    /** The language the note was spoken in ("en", "bn"...). */
    val language: String? = null,
) {
    val isEmpty: Boolean
        get() = title.isBlank() && body.isBlank() && items.all { it.text.isBlank() } && images.isEmpty() && audioPath == null

    companion object {
        /** A new, empty, unsaved note (id 0). */
        fun blank(kind: NoteKind = NoteKind.Text, now: Instant = Instant.now()) = Note(
            0, "", "", kind, NoteColors.DEFAULT, false, false, null, now, now,
            null, null, null, null, emptyList(), emptyList(), emptyList(),
        )
    }
}

data class NoteFilter(
    val view: NoteView = NoteView.Notes,
    val search: String? = null,
    val label: String? = null,
    val color: String? = null,
    val hasImages: Boolean? = null,
    val hasAudio: Boolean? = null,
    val kind: NoteKind? = null,
    /** The note's dominant tone ("Angry", "Happy"...), for voice notes. */
    val tone: String? = null,
)

/** Keep empties the trash after seven days. */
object TrashPolicy {
    const val RETENTION_DAYS = 7
    private const val RETENTION_SECONDS = RETENTION_DAYS * 86_400L

    fun cutoff(now: Instant): Instant = now.minusSeconds(RETENTION_SECONDS)

    /** Strictly older than the retention: a note trashed exactly seven days ago stays one more moment (desktop `trashed_utc < now - age`). */
    fun isExpired(trashedAt: Instant, now: Instant): Boolean = trashedAt.isBefore(cutoff(now))
}
