package app.talkto.rn

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import app.talkto.refine.Heard
import app.talkto.refine.Refinement
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.FileStore
import app.talkto.model.ModelCatalog
import app.talkto.model.NoteKind
import app.talkto.model.RichHtml
import app.talkto.model.ToneAnchor
import app.talkto.ui.editor.CopyText
import app.talkto.ui.editor.EditorState
import app.talkto.ui.editor.EditorViewModel
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The editor's view model, one for each open note page. JavaScript shows what it says and asks it for changes; it saves. */
class EditorModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun files(): FileStore; fun settings(): SettingsRepository }

    private val context get() = checkNotNull(appContext.reactContext)
    private val deps by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java) }
    private val vms = Vms(this)
    private class Page(val vm: EditorViewModel, val job: Job)
    private val pages = java.util.concurrent.ConcurrentHashMap<String, Page>()
    private var serial = 0

    private fun vm(key: String) = pages[key]?.vm

    override fun definition() = ModuleDefinition {
        Name("TalktoEditor")
        Events("note")

        AsyncFunction("open") { id: Long, kind: String, label: String ->
            val key = "note-${++serial}"
            val vm = vms.open(key, EditorViewModel::class.java, bundleOf("id" to id, "kind" to kind, "label" to label))
            pages[key] = Page(vm, appContext.mainQueue.launch {
                combine(vm.state, vm.modelUndoable) { s, undo -> s to undo }.distinctUntilChanged().collect { (s, undo) -> if (s.loaded) sendEvent("note", mapOf("key" to key, "note" to map(s, undo))) }
            })
            key
        }.runOnQueue(Queues.MAIN)

        AsyncFunction("title") { key: String, t: String -> vm(key)?.setTitle(t); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("words") { key: String, body: String, html: String -> vm(key)?.setRichBody(body, html); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("item") { key: String, what: String, row: Long, text: String? ->
            vm(key)?.run { when (what) { "text" -> setItemText(row, text.orEmpty()); "toggle" -> toggleItem(row); "after" -> addItemAfter(row.takeIf { it >= 0 }); "remove" -> removeItem(row); "focused" -> focusHandled(); "move" -> moveItem(row, text!!.toInt()); else -> error(what) } }; Unit
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("set") { key: String, what: String, value: String? ->
            vm(key)?.run { when (what) { "colour" -> setColor(value!!); "label" -> toggleLabel(value!!); "pin" -> togglePin(); "archive" -> toggleArchive(); "kind" -> toggleKind(); "removeImage" -> removeImage(value!!); else -> error(what) } }; Unit
        }.runOnQueue(Queues.MAIN)
        /** What the Refine sheet gave, or what was there before it (`undo`). */
        AsyncFunction("apply") { key: String, text: String?, title: String? -> vm(key)?.applyRefinement(Refinement(text = text, title = title)); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("undoRefine") { key: String -> vm(key)?.applyRefinement(Refinement(undo = true)); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("applyModel") { key: String, model: String, text: String, enrich: String -> vm(key)?.applyModel(model, Heard(text, enrich, text)); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("undoModel") { key: String -> vm(key)?.undoModel(); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("addImage") { key: String ->
            val vm = vm(key) ?: return@AsyncFunction
            val registry = (appContext.currentActivity as ComponentActivity).activityResultRegistry
            var launcher: androidx.activity.result.ActivityResultLauncher<PickVisualMediaRequest>? = null
            launcher = registry.register("talkto-picture-${++serial}", ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> uri?.let(vm::addImage); launcher?.unregister() }
            launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("copy") Coroutine { key: String, lens: Boolean ->
            val s = vm(key)?.state?.value ?: return@Coroutine
            val (plain, html) = when {
                s.kind == NoteKind.List -> s.items.filter { it.text.isNotBlank() }.joinToString("\n") { (if (it.checked) "[x] " else "[ ] ") + it.text }.let { t -> t to RichHtml.ofPlain(t) }
                lens -> withContext(Dispatchers.Default) { ToneAnchor.anchor(s.enrichText, s.body).let { sp -> CopyText.tonedPlain(s.body, sp) to CopyText.tonedHtml(s.body, sp, deps.settings().toneTheme.value) } }
                else -> s.body to (s.bodyHtml ?: RichHtml.ofPlain(s.body))
            }
            withContext(Dispatchers.Main) {
                CopyText.put(context, plain, html)
                android.widget.Toast.makeText(context, app.talkto.R.string.editor_copied, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        /** Saved when it answers. */
        AsyncFunction("flush") Coroutine { key: String ->
            withContext(Dispatchers.Main) { vm(key)?.let { it.flush(); mapOf("trashedEmpty" to it.trashedEmpty.value) } ?: mapOf("trashedEmpty" to false) }
        }
        AsyncFunction("trash") Coroutine { key: String -> withContext(Dispatchers.Main) { vm(key)?.trashNote()?.join() }; Unit }
        AsyncFunction("close") Coroutine { key: String ->
            withContext(Dispatchers.Main) {
                val page = pages[key] ?: return@withContext
                page.vm.flush()
                pages.remove(key); page.job.cancel(); vms.close(key)
            }
        }
        Function("palette") { palette(context) }

        // leaving the app must not lose the last words
        OnActivityEntersBackground { appContext.mainQueue.launch { pages.values.toList().forEach { it.vm.flush() } } }
        OnActivityDestroys { pages.values.forEach { it.job.cancel() }; pages.clear(); vms.clear() }

        View(NoteBodyView::class) {
            Events("onWords", "onFormat", "onScroll", "onHasLens")
            Prop("html") { v: NoteBodyView, x: String? -> v.html = x }
            Prop("body") { v: NoteBodyView, x: String -> v.body = x }
            Prop("rev") { v: NoteBodyView, x: Int -> v.rev = x }
            Prop("enrich") { v: NoteBodyView, x: String? -> v.enrich = x }
            Prop("lens") { v: NoteBodyView, x: Boolean -> v.lens = x }
            Prop("readOnly") { v: NoteBodyView, x: Boolean -> v.readOnly = x }
            Prop("hint") { v: NoteBodyView, x: String -> v.hint = x }
            Prop("clear") { v: NoteBodyView, x: Float -> v.clear = x }
            OnViewDidUpdateProps { v: NoteBodyView -> v.loaded = true }
            AsyncFunction("format") { v: NoteBodyView, what: String, value: String? -> v.format(what, value) }
            AsyncFunction("focusEnd") { v: NoteBodyView -> v.focusEnd() }
            OnViewDestroys { v: NoteBodyView -> v.dispose() }
        }
    }

    private fun map(s: EditorState, modelUndo: Boolean): Map<String, Any?> {
        val model = s.model?.let { id -> val m = ModelCatalog.find(id); mapOf("id" to id, "name" to (m?.name ?: id), "tones" to (m?.tones != false)) }
        return mapOf(
            "loaded" to true, "id" to s.id, "kind" to s.kind.name, "title" to s.title, "html" to s.bodyHtml, "body" to s.body, "rev" to s.bodyRev, "enrich" to s.enrichText,
            "items" to s.items.map { mapOf("key" to it.key, "text" to it.text, "checked" to it.checked) }, "focus" to s.focusKey,
            "color" to s.color, "labels" to s.labels, "allLabels" to s.allLabels,
            "images" to s.images.map { mapOf("path" to it, "uri" to Uri.fromFile(deps.files().file(it)).toString()) },
            "pinned" to s.pinned, "archived" to s.archived, "audio" to s.audioPath, "model" to model, "accent" to s.enrichText?.let { AnnotatedTranscript.parse(it).accent }, "language" to s.language,
            "recording" to s.recording, "modelUndo" to modelUndo,
        )
    }
}
