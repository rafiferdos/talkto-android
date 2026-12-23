package app.talkto.ui.home

import app.talkto.model.Note
import app.talkto.model.NoteFilter
import app.talkto.model.NoteKind
import app.talkto.model.NoteView
import app.talkto.model.TapeNote

enum class Section { Notes, Archive, Trash }

/** The filter chips under the search bar (Keep's "types"). Colour is a stored colour name. */
data class Chips(val lists: Boolean = false, val images: Boolean = false, val voice: Boolean = false, val color: String? = null, val tone: String? = null) {
    val any get() = lists || images || voice || color != null || tone != null
}

data class HomeFilter(val section: Section = Section.Notes, val label: String? = null, val search: String = "", val chips: Chips = Chips()) {
    val narrowed get() = search.isNotBlank() || chips.any

    fun toNoteFilter() = NoteFilter(
        view = when (section) { Section.Notes -> NoteView.Notes; Section.Archive -> NoteView.Archive; Section.Trash -> NoteView.Trash },
        search = search.ifBlank { null }, label = label, color = chips.color, tone = chips.tone,
        hasImages = chips.images.takeIf { it }, hasAudio = chips.voice.takeIf { it }, kind = if (chips.lists) NoteKind.List else null,
    )
}

data class HomeUiState(
    val section: Section = Section.Notes,
    val label: String? = null,
    val search: String = "",
    val chips: Chips = Chips(),
    val pinned: List<Note> = emptyList(),
    val others: List<Note> = emptyList(),
    val labels: List<String> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val listView: Boolean = false,
    /** Every note of this section or label, also those a search or a chip hides: the strip above the list. */
    val tape: List<TapeNote> = emptyList(),
    val loaded: Boolean = false,
) {
    val selecting get() = selected.isNotEmpty()
    val isEmpty get() = loaded && pinned.isEmpty() && others.isEmpty()
    /** True when what the user sees is narrowed by a search or a chip, so "nothing" means "no match", not "no notes". */
    val narrowed get() = search.isNotBlank() || chips.any
}

enum class SnackKind { Archived, Unarchived, Trashed, Restored, Deleted, Copied, Duplicated, TrashEmptied }

/** One-shot things the screen must do. */
sealed interface HomeEffect {
    /** [undo], when present, puts things back; the screen offers it for six seconds. */
    data class Snack(val kind: SnackKind, val count: Int = 1, val undo: (suspend () -> Unit)? = null) : HomeEffect
    data class CopyText(val text: String) : HomeEffect
}
