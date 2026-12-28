package app.talkto.rn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import app.talkto.model.FileStore
import app.talkto.model.Mood
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.WavPeaks
import app.talkto.ui.home.HomeEffect
import app.talkto.ui.home.HomeUiState
import app.talkto.ui.home.HomeViewModel
import app.talkto.ui.home.Section
import app.talkto.ui.home.dayLabel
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Home for React Native: [HomeViewModel] as it is, its state as plain values. */
class HomeModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun files(): FileStore }

    private val context: Context get() = checkNotNull(appContext.reactContext)
    private val files by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).files() }
    private val vms = Vms(this)
    private var vm: HomeViewModel? = null
    private var watching: Job? = null
    private val undos = HashMap<Int, suspend () -> Unit>()
    private var serial = 0

    override fun definition() = ModuleDefinition {
        Name("TalktoHome")
        Events("state", "snack")
        /** Begins (or begins again) to send the page. */
        AsyncFunction("open") {
            val m = vm ?: vms.open("home", HomeViewModel::class.java).also { vm = it }
            watching?.cancel()
            watching = m.viewModelScope.launch {
                launch { combine(m.state, m.tasksToday, ::page).flowOn(Dispatchers.Default).collect { sendEvent("state", it) } }
                launch { m.effects.collect(::effect) }
            }
        }.runOnQueue(Queues.MAIN)
        AsyncFunction("section") { name: String -> vm?.openSection(Section.valueOf(name)) }.runOnQueue(Queues.MAIN)
        AsyncFunction("label") { name: String -> vm?.openLabel(name) }.runOnQueue(Queues.MAIN)
        AsyncFunction("compact") { vm?.toggleListView() }.runOnQueue(Queues.MAIN)
        AsyncFunction("select") { id: Long -> vm?.toggleSelect(id) }.runOnQueue(Queues.MAIN)
        /** Something done to the selected notes. */
        AsyncFunction("act") { what: String ->
            vm?.run { when (what) { "none" -> clearSelection(); "all" -> selectAll(); "pin" -> pinSelected(); "archive" -> archiveSelected(); "trash" -> trashSelected(); "restore" -> restoreSelected(); "forever" -> deleteSelectedForever(); "copy" -> copySelectedText(); "duplicate" -> duplicateSelected(); "emptyTrash" -> emptyTrash(); else -> error(what) } }
            Unit
        }.runOnQueue(Queues.MAIN)
        /** A swipe on one card. */
        AsyncFunction("one") { id: Long, what: String -> vm?.run { when (what) { "pin" -> pin(id); "archive" -> archive(id); "trash" -> trash(id); else -> error(what) } }; Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("colour") { name: String -> vm?.colourSelected(name); Unit }.runOnQueue(Queues.MAIN)
        AsyncFunction("undo") Coroutine { id: Int -> undos.remove(id)?.invoke(); Unit }
        /** The shape and length of a recording, for the small waveform. Null when the file is gone. */
        AsyncFunction("clip") Coroutine { path: String -> withContext(Dispatchers.IO) { runCatching { WavPeaks.read(files.resolve(path), 28) }.getOrNull()?.let { mapOf("bars" to it.bars.map { b -> b.toFloat() }, "seconds" to it.seconds) } } }
        // as in the old app: a window that is gone takes the section and the selection with it
        OnActivityDestroys { watching?.cancel(); vm = null; undos.clear(); vms.clear() }
        OnDestroy { appContext.mainQueue.launch { vms.clear() } }
    }

    private fun effect(e: HomeEffect) = when (e) {
        is HomeEffect.Snack -> { val id = ++serial; undos.clear(); e.undo?.let { undos[id] = it }; sendEvent("snack", mapOf("id" to id, "kind" to e.kind.name, "count" to e.count, "undo" to (e.undo != null))) }
        is HomeEffect.CopyText -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("talkto", e.text))
    }

    private fun page(s: HomeUiState, today: Int): Map<String, Any?> {
        val zone = ZoneId.systemDefault(); val now = LocalDate.now(zone)
        fun group(key: String, title: String, notes: List<Note>) = mapOf("key" to key, "title" to title, "rows" to notes.map { row(it, zone) })
        val sections = listOfNotNull(s.pinned.takeIf { it.isNotEmpty() }?.let { group("pinned", context.getString(app.talkto.R.string.section_pinned), it) }) +
            s.others.groupBy { it.updatedAt.atZone(zone).toLocalDate() }.map { (day, notes) -> group(day.toString(), dayLabel(context, day, now), notes) }
        return mapOf("section" to s.section.name, "label" to s.label, "narrowed" to s.narrowed, "loaded" to s.loaded, "compact" to s.listView, "labels" to s.labels, "selected" to s.selected.toList(), "tasksToday" to today, "sections" to sections)
    }

    private fun row(n: Note, zone: ZoneId): Map<String, Any?> = mapOf(
        "id" to n.id, "title" to n.title, "text" to n.body.take(240), "time" to n.updatedAt.atZone(zone).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }, "pinned" to n.pinned, "tone" to n.tone, "color" to n.color,
        "mood" to Mood.of(n.enrichText).takeIf { Mood.hasTone(it) }?.map { mapOf("tone" to it.tone, "words" to it.words) },
        "items" to if (n.kind == NoteKind.List) n.items.filter { !it.checked && it.text.isNotBlank() }.map { it.text }.let { open -> mapOf("open" to open.take(4), "more" to (open.size - 4).coerceAtLeast(0), "done" to n.items.count { it.checked && it.text.isNotBlank() }) } else null,
        "labels" to n.labels.take(3), "image" to n.images.firstOrNull()?.let { p -> runCatching { Uri.fromFile(files.resolve(p)).toString() }.getOrNull() }, "audio" to n.audioPath,
    )
}
