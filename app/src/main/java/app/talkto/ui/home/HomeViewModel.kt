package app.talkto.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.talkto.data.NoteRepository
import app.talkto.data.TaskRepository
import app.talkto.model.FileStore
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.TaskGroups
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

/**
 * The notes home: what is shown (section, label, search, chips), what is selected, and every action on notes.
 * Undo rules (from the desktop): archive, unarchive and trash can be undone for six seconds; pin, colour, copy and restore cannot.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val notes: NoteRepository,
    private val files: FileStore,
    tasks: TaskRepository,
) : ViewModel() {

    private val section = MutableStateFlow(Section.Notes)
    private val label = MutableStateFlow<String?>(null)
    private val searchText = MutableStateFlow("")
    private val chips = MutableStateFlow(Chips())
    private val selection = MutableStateFlow<Set<Long>>(emptySet())
    private val listView = MutableStateFlow(false)
    private val effectChannel = Channel<HomeEffect>(Channel.BUFFERED)

    val effects: Flow<HomeEffect> = effectChannel.receiveAsFlow()

    /** The query runs 200 ms after the last keystroke (immediately when the box is cleared); the text field itself updates at once. */
    private val queryFilter: Flow<HomeFilter> =
        combine(section, label, searchText.debounce { if (it.isEmpty()) 0L else 200L }, chips) { s, l, q, c -> HomeFilter(s, l, q.trim(), c) }

    /** The notes, and what they were looked up with: the list on screen is narrowed only from the moment the narrowed notes are there. */
    private class Results(val notes: List<Note>, val by: HomeFilter)

    private val results: Flow<Results> = queryFilter.flatMapLatest { f -> notes.observe(f.toNoteFilter()).map { Results(it, f) } }

    /** The tasks for today and the late ones: what the Tasks page shows in its first two parts. Looked at again every half minute, so it follows the clock. */
    val tasksToday: StateFlow<Int> = combine(tasks.observeOpen(), tasks.observeArchivedProjects(), flow { while (true) { emit(System.currentTimeMillis()); delay(30_000) } }) { open, archived, now ->
        TaskGroups.page(open, archived, now, ZoneId.systemDefault()).let { it.overdue.size + it.today.size }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private data class Controls(val section: Section, val label: String?, val search: String, val chips: Chips, val listView: Boolean)

    private val controls: Flow<Controls> = combine(section, label, searchText, chips, listView, ::Controls)

    val state: StateFlow<HomeUiState> = combine(controls, results, notes.observeLabels(), selection) { c, found, labels, selected ->
        val list = found.notes
        val visible = list.map { it.id }.toSet()
        HomeUiState(
            section = c.section, label = c.label, search = c.search, chips = c.chips,
            pinned = if (c.section == Section.Notes) list.filter { it.pinned } else emptyList(),
            others = if (c.section == Section.Notes) list.filterNot { it.pinned } else list,
            labels = labels, selected = selected.filter { it in visible }.toSet(), listView = c.listView, narrowed = found.by.narrowed, loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(listView = false))

    init {
        // Keep empties the trash after seven days: do it whenever the home opens (a daily worker joins in M10).
        viewModelScope.launch { files.delete(notes.purgeTrash()) }
    }

    // ---- what is shown ----------------------------------------------------------------------------

    fun openSection(s: Section) { section.value = s; label.value = null; selection.value = emptySet() }

    fun openLabel(name: String) { section.value = Section.Notes; label.value = name; selection.value = emptySet() }

    fun setSearch(text: String) { searchText.value = text }
    /** Leaves the search: no words, no filter. */
    fun endSearch() { searchText.value = ""; chips.value = Chips() }
    fun toggleLists() = chips.update { it.copy(lists = !it.lists) }
    fun toggleImages() = chips.update { it.copy(images = !it.images) }
    fun toggleVoice() = chips.update { it.copy(voice = !it.voice) }
    fun setColourFilter(color: String?) = chips.update { it.copy(color = color) }
    fun setToneFilter(tone: String?) = chips.update { it.copy(tone = tone) }
    fun toggleListView() { listView.value = !listView.value }

    // ---- selection --------------------------------------------------------------------------------

    fun toggleSelect(id: Long) { selection.value = selection.value.let { if (id in it) it - id else it + id } }
    fun clearSelection() { selection.value = emptySet() }
    fun selectAll() { selection.value = state.value.let { s -> (s.pinned + s.others).map { it.id }.toSet() } }

    // ---- actions on the selection -----------------------------------------------------------------

    private fun selectedNotes(): List<Note> = state.value.let { s -> (s.pinned + s.others).filter { it.id in s.selected } }

    private fun only(id: Long) = state.value.let { s -> (s.pinned + s.others).filter { it.id == id } }
    /** A swipe on one card: the same actions, without selecting it first. */
    fun pin(id: Long) = pin(only(id))
    fun archive(id: Long) = archive(only(id))
    fun trash(id: Long) = trash(only(id))

    /** Pins them all, or unpins them all when every one is already pinned. */
    fun pinSelected() = pin(selectedNotes())

    private fun pin(sel: List<Note>) = launch {
        val pin = !sel.all { it.pinned }
        sel.forEach { notes.setPinned(it.id, pin) }
        clearSelection()
    }

    fun colourSelected(color: String) = launch {
        selectedNotes().forEach { notes.setColor(it.id, color) }
        clearSelection()
    }

    /** Archives them (or unarchives, in the Archive view). Undoable. */
    fun archiveSelected() = archive(selectedNotes())

    private fun archive(sel: List<Note>) = launch {
        val unarchive = state.value.section == Section.Archive
        val before = sel.map { Prev(it.id, it.pinned, it.archived) }
        sel.forEach { notes.setArchived(it.id, !unarchive) }
        clearSelection()
        effectChannel.send(HomeEffect.Snack(if (unarchive) SnackKind.Unarchived else SnackKind.Archived, sel.size) { before.forEach { putBack(it, fromTrash = false) } })
    }

    /** Moves them to the trash. Undoable: a pinned or archived note comes back pinned or archived. */
    fun trashSelected() = trash(selectedNotes())

    private fun trash(sel: List<Note>) = launch {
        val before = sel.map { Prev(it.id, it.pinned, it.archived) }
        sel.forEach { notes.trash(it.id) }
        clearSelection()
        effectChannel.send(HomeEffect.Snack(SnackKind.Trashed, sel.size) { before.forEach { putBack(it, fromTrash = true) } })
    }

    fun restoreSelected() = launch {
        val sel = selectedNotes()
        sel.forEach { notes.restore(it.id) }
        clearSelection()
        effectChannel.send(HomeEffect.Snack(SnackKind.Restored, sel.size))
    }

    /** Deletes the selected notes for good (the screen asks first) and removes the files nothing else uses. */
    fun deleteSelectedForever() = launch {
        val ids = state.value.selected.toList()
        ids.forEach { files.delete(notes.deletePermanently(it)) }
        clearSelection()
        effectChannel.send(HomeEffect.Snack(SnackKind.Deleted, ids.size))
    }

    fun emptyTrash() = launch {
        files.delete(notes.emptyTrash())
        clearSelection()
        effectChannel.send(HomeEffect.Snack(SnackKind.TrashEmptied))
    }

    /** One selected note: a copy titled "... (copy)", formatting, tones and pictures copied, no recording (a recording belongs to the original). */
    fun duplicateSelected() = launch {
        val n = selectedNotes().singleOrNull() ?: return@launch
        val copiedImages = n.images.mapNotNull { path ->
            runCatching {
                val dst = files.imagePath(path.substringAfterLast('.', "jpg"))
                files.resolve(path).copyTo(files.file(dst))
                dst
            }.getOrNull()
        }
        notes.upsert(
            Note.blank(n.kind).copy(
                title = n.title + " (copy)", body = n.body, bodyHtml = n.bodyHtml, enrichText = n.enrichText, tone = n.tone, model = n.model, language = n.language, color = n.color, items = n.items.map { it.copy(id = 0) },
                labels = n.labels, images = copiedImages,
            ),
        )
        clearSelection()
        effectChannel.send(HomeEffect.Snack(SnackKind.Duplicated))
    }

    fun copySelectedText() = launch {
        val n = selectedNotes().singleOrNull() ?: return@launch
        clearSelection()
        effectChannel.send(HomeEffect.CopyText(plainText(n)))
        effectChannel.send(HomeEffect.Snack(SnackKind.Copied))
    }

    // ---- plumbing ---------------------------------------------------------------------------------

    private data class Prev(val id: Long, val pinned: Boolean, val archived: Boolean)

    /** Back to the state before archive/trash: restore from the trash if that is where it went, then re-archive or re-pin. */
    private suspend fun putBack(p: Prev, fromTrash: Boolean) {
        if (fromTrash) notes.restore(p.id)
        notes.setArchived(p.id, p.archived)
        if (p.pinned) notes.setPinned(p.id, true)
    }

    private fun launch(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    private fun <T> MutableStateFlow<T>.update(f: (T) -> T) { value = f(value) }

    companion object {
        /** A note as plain text for the clipboard: title, then the body or the checklist with ☐ and ☑. */
        fun plainText(n: Note): String = buildString {
            if (n.title.isNotBlank()) append(n.title.trim()).append('\n')
            if (n.kind == NoteKind.List) n.items.filter { it.text.isNotBlank() }.joinTo(this, "\n") { (if (it.checked) "☑ " else "☐ ") + it.text.trim() }
            else append(n.body.trim())
        }.trim()
    }
}
