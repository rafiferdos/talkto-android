package app.talkto.ui.editor

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.talkto.data.NoteRepository
import app.talkto.model.FileStore
import app.talkto.model.Note
import app.talkto.model.NoteItem
import app.talkto.model.NoteKind
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import app.talkto.voice.VoiceState
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class EditItem(val key: Long, val text: String, val checked: Boolean)

data class EditorState(
    val loaded: Boolean = false,
    val id: Long = 0,
    val kind: NoteKind = NoteKind.Text,
    val title: String = "",
    val body: String = "",
    /** The body with its formatting as HTML (null until the note is first formatted or edited in the rich editor). */
    val bodyHtml: String? = null,
    /** Counts changes that did not come from typing (Refine, text/list switch), so the rich editor reloads its content. */
    val bodyRev: Int = 0,
    val items: List<EditItem> = emptyList(),
    val color: String = "Default",
    val labels: List<String> = emptyList(),
    val images: List<String> = emptyList(),
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val allLabels: List<String> = emptyList(),
    /** A voice note keeps its recording and its annotated transcript; both are read-only here. */
    val audioPath: String? = null,
    val enrichText: String? = null,
    /** The speech model that heard the recording and the language it was asked for; they decide whether the tone lens is offered and which models can hear it again. */
    val model: String? = null,
    val language: String? = null,
    /** Key of the checklist row that should take the keyboard focus next. */
    val focusKey: Long? = null,
    /** A voice recording is adding words to this note: it is read-only until they are saved. */
    val recording: Boolean = false,
) {
    val isEmpty get() = title.isBlank() && body.isBlank() && items.all { it.text.isBlank() } && images.isEmpty()
}

/**
 * Edits one note. Every change is saved 600 ms after the last one (and at once on [flush]). A new note that is still empty is never
 * stored; an existing note emptied by the user goes to the trash. Rules carried over from the desktop editor.
 */
@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class EditorViewModel @Inject constructor(
    private val notes: NoteRepository,
    private val files: FileStore,
    @ApplicationContext private val context: Context,
    saved: SavedStateHandle,
    private val voice: app.talkto.voice.VoiceController,
) : ViewModel() {
    private val argId: Long = saved["id"] ?: 0L
    private val argKind: String = saved["kind"] ?: "Text"
    private val argLabel: String = saved["label"] ?: ""

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state
    private var original: Note? = null
    private var nextKey = 1L
    private var saveJob: Job? = null
    private val lock = Mutex()
    @Volatile private var deleted = false
    /** True once the user left with an emptied existing note and it was trashed (the screen shows the message). */
    val trashedEmpty = MutableStateFlow(false)

    /** Something the person did is not saved yet. A change that came from the database (a voice recording added words) is not one. */
    @Volatile private var dirty = false
    private var edits = 0
    private var lockRev: Long? = null
    private var sawDone = false

    init {
        viewModelScope.launch {
            val existing = if (argId != 0L) notes.get(argId) else null
            original = existing
            val kind = existing?.kind ?: if (argKind == "List") NoteKind.List else NoteKind.Text
            _state.value = EditorState(
                loaded = true, id = existing?.id ?: 0, kind = kind, title = existing?.title.orEmpty(), body = existing?.body.orEmpty(), bodyHtml = existing?.bodyHtml,
                items = existing?.items?.map { EditItem(nextKey++, it.text, it.checked) } ?: if (kind == NoteKind.List) listOf(EditItem(nextKey++, "", false)) else emptyList(),
                color = existing?.color ?: "Default", labels = existing?.labels ?: listOfNotNull(argLabel.ifBlank { null }),
                images = existing?.images.orEmpty(), audioPath = existing?.audioPath, enrichText = existing?.enrichText, model = existing?.model, language = existing?.language, pinned = existing?.pinned ?: false, archived = existing?.archived ?: false,
            )
            launch { notes.observeLabels().collect { l -> _state.value = _state.value.copy(allLabels = l) } }
            // Follow the stored note: while a voice recording adds to it the editor is read-only, and when it has saved the new words they are shown here
            // (otherwise the next keystroke here would write the old text over them).
            _state.map { it.id }.distinctUntilChanged().filter { it != 0L }.flatMapLatest { id ->
                combine(notes.observe(id), voice.appendingTo, voice.state) { n, target, vs -> Triple(n, target == id && (vs is VoiceState.Recording || vs is VoiceState.Transcribing), vs) }
            }.collect { (n, active, vs) ->
                // Locked from the moment a recording starts into this note until the stored note has changed and is shown here (or the recording
                // ended without saving): a keystroke between "saved" and "shown" would make this editor write the old text over the new words.
                if (active && lockRev == null) { lockRev = original?.rev ?: -1; sawDone = false }
                if (vs is VoiceState.Done && vs.appended && vs.noteId == _state.value.id) sawDone = true
                val have = original
                if (n != null && have != null && n.rev != have.rev && !dirty && saveJob?.isActive != true) { original = n; _state.value = fromNote(n, _state.value) }
                val shown = original?.rev
                val unlock = lockRev != null && !active && (shown != lockRev || (!sawDone && (vs is VoiceState.Failed || vs == VoiceState.Idle || vs == VoiceState.NoModel)))
                if (unlock) lockRev = null
                val locked = lockRev != null
                if (_state.value.recording != locked) _state.value = _state.value.copy(recording = locked)
            }
        }
    }

    /** The editor's state for [n] as stored; the rich editor is told to reload. */
    private fun fromNote(n: Note, old: EditorState) = old.copy(
        kind = n.kind, title = n.title, body = n.body, bodyHtml = n.bodyHtml, bodyRev = old.bodyRev + 1,
        items = n.items.map { EditItem(nextKey++, it.text, it.checked) }, color = n.color, labels = n.labels, images = n.images,
        audioPath = n.audioPath, enrichText = n.enrichText, model = n.model, language = n.language, pinned = n.pinned, archived = n.archived, focusKey = null,
    )

    private fun change(f: (EditorState) -> EditorState) { if (_state.value.recording) return; dirty = true; edits++; _state.value = f(_state.value); scheduleSave() }

    fun setTitle(t: String) = change { it.copy(title = t) }
    fun setBody(t: String) { dropModelUndo(); change { it.copy(body = t, bodyHtml = null) } }
    /** The rich editor changed: the words as plain text (what search, export and cleanup read) and with their formatting. */
    fun setRichBody(plain: String, html: String) { dropModelUndo(); change { it.copy(body = plain, bodyHtml = html) } }
    private var refineBefore: EditorState? = null

    /**
     * Applies what the Refine sheet gave. Text goes to the body of a text note (plain, formatting reset: `body` and `body_html` always change together);
     * a checklist keeps its rows. The note's tone tags are untouched, so the tone lens matches them to the new words again. An undo puts back the whole
     * earlier text, formatting included.
     */
    fun applyRefinement(r: app.talkto.refine.Refinement) {
        if (r.undo) {
            val b = refineBefore ?: return
            refineBefore = null
            change { it.copy(title = b.title, body = b.body, bodyHtml = b.bodyHtml, bodyRev = it.bodyRev + 1) }
            return
        }
        refineBefore = _state.value
        change { s ->
            val text = r.text?.takeIf { s.kind == NoteKind.Text }
            s.copy(
                title = r.title ?: s.title,
                body = text ?: s.body,
                bodyHtml = if (text != null) app.talkto.model.RichHtml.ofPlain(text) else s.bodyHtml,
                bodyRev = if (text != null) s.bodyRev + 1 else s.bodyRev,
                enrichText = r.enrich?.takeIf { it.isNotEmpty() } ?: s.enrichText,
                model = r.model ?: s.model,
            )
        }
    }

    private var modelBefore: EditorState? = null
    /** Typing after a "hear again" makes its undo unsafe (it would erase the typing), so the undo is gone. */
    private fun dropModelUndo() { modelBefore = null; refineBefore = null; modelUndoable.value = false }
    /** True while the last "hear again with another model" can be taken back. */
    val modelUndoable = MutableStateFlow(false)

    /**
     * The words another model heard replace the note's text: plain body, no formatting, the new tone tags and the new model. [undoModel] puts back what was there.
     * Only the text and its tags are replaced; title, labels and pictures stay.
     */
    fun applyModel(modelId: String, heard: app.talkto.refine.Heard) {
        if (_state.value.recording) return
        modelBefore = _state.value; modelUndoable.value = true
        change { it.copy(body = heard.text, bodyHtml = app.talkto.model.RichHtml.ofPlain(heard.text), bodyRev = it.bodyRev + 1, enrichText = heard.enrich, model = modelId) }
    }

    fun undoModel() {
        val b = modelBefore ?: return
        modelBefore = null; modelUndoable.value = false
        change { it.copy(body = b.body, bodyHtml = b.bodyHtml, bodyRev = it.bodyRev + 1, enrichText = b.enrichText, model = b.model) }
    }

    fun setColor(c: String) = change { it.copy(color = c) }
    fun togglePin() = change { it.copy(pinned = !it.pinned, archived = false) }
    fun toggleArchive() = change { it.copy(archived = !it.archived, pinned = false) }
    fun toggleLabel(name: String) = change { it.copy(labels = if (name in it.labels) it.labels - name else it.labels + name) }
    fun removeImage(path: String) = change { it.copy(images = it.images - path) }

    fun setItemText(key: Long, text: String) = change { s -> s.copy(items = s.items.map { if (it.key == key) it.copy(text = text) else it }) }

    /** Ticking moves an item to the end of the completed ones; unticking puts it back among the open ones, last. */
    fun toggleItem(key: Long) = change { s ->
        val item = s.items.firstOrNull { it.key == key } ?: return@change s
        val rest = s.items - item
        s.copy(items = rest + item.copy(checked = !item.checked))
    }

    /** An open item dragged to [to], its place among the open ones; the completed ones keep their order after them. */
    fun moveItem(key: Long, to: Int) = change { s ->
        val item = s.items.firstOrNull { it.key == key && !it.checked } ?: return@change s
        val open = s.items.filter { !it.checked && it.key != key }.toMutableList()
        open.add(to.coerceIn(0, open.size), item)
        s.copy(items = open + s.items.filter { it.checked })
    }

    /** Enter in a row: a new empty row right after it, which takes the focus. */
    fun addItemAfter(key: Long?) = change { s ->
        val k = nextKey++
        val at = if (key == null) s.items.indexOfLast { !it.checked } else s.items.indexOfFirst { it.key == key }
        val items = s.items.toMutableList().also { it.add((at + 1).coerceAtMost(it.size), EditItem(k, "", false)) }
        s.copy(items = items, focusKey = k)
    }

    /** Backspace on an empty row removes it and moves the focus to the row above. */
    fun removeItem(key: Long) = change { s ->
        val i = s.items.indexOfFirst { it.key == key }
        val above = s.items.getOrNull(i - 1)?.key
        s.copy(items = s.items.filter { it.key != key }, focusKey = above)
    }

    fun focusHandled() { _state.value = _state.value.copy(focusKey = null) }

    /** Text to checklist: one row per line. Checklist to text: the rows joined by newlines. */
    fun toggleKind() = change { s ->
        if (s.kind == NoteKind.Text) {
            val rows = s.body.lines().filter { it.isNotBlank() }.map { EditItem(nextKey++, it.trim(), false) }
            s.copy(kind = NoteKind.List, items = rows.ifEmpty { listOf(EditItem(nextKey++, "", false)) }, body = "", bodyHtml = null)
        } else s.copy(kind = NoteKind.Text, body = s.items.filter { it.text.isNotBlank() }.joinToString("\n") { it.text }, bodyHtml = null, bodyRev = s.bodyRev + 1, items = emptyList())
    }

    fun addImage(uri: Uri) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val type = context.contentResolver.getType(uri).orEmpty()
                    val rel = files.imagePath(if (type.endsWith("png")) "png" else if (type.endsWith("webp")) "webp" else "jpg")
                    context.contentResolver.openInputStream(uri)!!.use { i -> files.file(rel).outputStream().use { o -> i.copyTo(o) } }
                    rel
                }.getOrNull()
            }
            if (path != null) change { it.copy(images = it.images + path) }
        }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(600); save() }
    }

    /** Saves now (leaving the screen, going to the background). */
    suspend fun flush() { saveJob?.cancel(); save(final = true) }

    private suspend fun save(final: Boolean = false): Unit = lock.withLock {
        val s = _state.value
        if (!s.loaded || deleted || !dirty) return@withLock   // nothing changed here: leaving or pausing must not write the old text over a newer stored note
        val seen = edits
        if (s.isEmpty) {
            if (s.id != 0L && final) { notes.trash(s.id); trashedEmpty.value = true }
            return@withLock
        }
        val base = original ?: Note.blank(s.kind)
        // The mood follows the words: after the text or the tags changed, the dominant tone is the one covering most of the words as they stand now.
        val tone = if (s.kind == NoteKind.Text && s.enrichText != null && (s.body != base.body || s.enrichText != base.enrichText)) app.talkto.model.ToneAnchor.dominant(app.talkto.model.ToneAnchor.anchor(s.enrichText, s.body)) else base.tone
        // Not cancellable: a keystroke cancels the pending save job, and one cancelled after its insert committed but before the new id was
        // remembered made the next save insert the same note again.
        withContext(NonCancellable) {
            val saved = notes.upsert(
                base.copy(
                    id = s.id, title = s.title, body = if (s.kind == NoteKind.Text) s.body else "", bodyHtml = if (s.kind == NoteKind.Text) s.bodyHtml else null, kind = s.kind, color = s.color, pinned = s.pinned, archived = s.archived,
                    items = if (s.kind == NoteKind.List) s.items.map { NoteItem(0, it.text, it.checked) } else emptyList(), labels = s.labels, images = s.images,
                    trashedAt = null, audioPath = s.audioPath ?: base.audioPath, enrichText = s.enrichText ?: base.enrichText, tone = tone, model = s.model ?: base.model,
                ),
            )
            original = saved
            if (edits == seen) dirty = false
            if (s.id == 0L) _state.value = _state.value.copy(id = saved.id)
        }
    }

    fun trashNote(): Job { deleted = true; saveJob?.cancel(); return viewModelScope.launch { lock.withLock { _state.value.id.takeIf { it != 0L }?.let { notes.trash(it) } } } }   // after any save that is already writing
}
