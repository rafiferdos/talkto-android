package app.talkto.ui.models

import app.talkto.model.CleanupModels
import app.talkto.model.ModelCatalog
import app.talkto.speech.CleanupPacks
import app.talkto.speech.DownloadException
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeakerPacks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The name and size in MB of anything that can be downloaded. */
fun packInfo(id: String): Pair<String, Int> = ModelCatalog.find(id)?.let { it.name to it.downloadMb }
    ?: CleanupModels.all.firstOrNull { CleanupPacks.idOf(it) == id }?.let { it.name to it.downloadMb }
    ?: if (id == SpeakerPacks.ID) "Nemotron 3 Diarization" to 65 else id to 0

/**
 * Model downloads, one after another, in the app's own scope: leaving the page does not stop them. [DownloadJob] keeps them going when talkto is left,
 * and a download that is cut off continues from its `.part` file.
 */
@Singleton
class ModelDownloads @Inject constructor(private val store: ModelStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** 0..1 per model being downloaded; -1 while it waits for its turn or its size is unknown. */
    val progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val changes = MutableStateFlow(0)

    /** Everything asked for since the last time nothing was left to do, with what is done, so that one bar can only go forward. */
    private data class Run(val ids: List<String> = emptyList(), val done: Set<String> = emptySet(), val current: String? = null)
    private val run = MutableStateFlow(Run())
    /** [at] is the share of all of it, 0..1; [name] is what is being fetched now, the [index]th of [count]. */
    data class Batch(val ids: List<String>, val name: String, val index: Int, val count: Int, val at: Float, val mb: Int)
    val batch: StateFlow<Batch?> = combine(run, progress) { r, p ->
        val now = r.current ?: r.ids.firstOrNull { it !in r.done } ?: return@combine null
        val mb = r.ids.sumOf { packInfo(it).second }.coerceAtLeast(1)
        Batch(r.ids, packInfo(now).first, r.ids.indexOf(now) + 1, r.ids.size, (r.ids.sumOf { packInfo(it).second * (if (it in r.done) 1.0 else (p[it] ?: 0f).coerceAtLeast(0f).toDouble()) } / mb).toFloat().coerceIn(0f, 1f), mb)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Set by the app: keeps the process alive while something is downloaded. */
    var keepAlive: () -> Unit = {}
    /** The waits before another try when the connection breaks; after the last one the error is shown. */
    internal var retryMs = listOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L)

    private val queue = ArrayList<String>()
    private var worker: Job? = null
    private var current: Job? = null

    fun start(id: String) = start(listOf(id))

    /** Fetches [ids] in this order, after what is already waiting. They are only begun when all of it fits on the phone. */
    @Synchronized fun start(ids: List<String>) {
        val add = ids.distinct().filter { it !in queue && !store.isInstalled(it) }
        if (add.isEmpty()) return
        errors.update { it - add.toSet() }
        val need = (queue + add).sumOf { store.bytesLeft(it, packInfo(it).second) } + SPARE
        val free = store.bytesFree()
        if (free < need) { errors.update { it + (add.first() to "Not enough free space: it needs %.1f GB, the phone has %.1f GB".format(need / 1e9, free / 1e9)) }; return }
        queue += add
        run.update { r -> if (worker?.isActive == true) r.copy(ids = (r.ids - add.toSet()) + add, done = r.done - add.toSet()) else Run(queue.toList()) }
        progress.update { it + add.associateWith { -1f } }
        store.queue = queue.toList()
        if (worker?.isActive != true) worker = scope.launch { work() }
        keepAlive()
    }

    private suspend fun work() {
        while (true) {
            val job = synchronized(this) {
                val id = queue.firstOrNull()
                if (id == null) { worker = null; run.value = Run(); return }
                run.update { it.copy(current = id) }
                scope.launch(start = CoroutineStart.LAZY) { fetch(id) }.also { current = it }
            }
            job.join()
        }
    }

    private suspend fun fetch(id: String) {
        var ok = false; var paused = false
        try {
            for (wait in retryMs + null) try {
                store.download(id).collect { p -> progress.update { it + (id to if (p.total > 0) p.done.toFloat() / p.total else -1f) } }
                ok = true; break
            } catch (e: IOException) { if (e is DownloadException || wait == null) throw e; delay(wait) }
        } catch (e: CancellationException) { paused = e is Paused; throw e } catch (e: Exception) { errors.update { it + (id to (e.message ?: "unknown error")) } }
        finally {
            synchronized(this) {
                if (!paused) { queue -= id; store.queue = queue.toList() }
                run.update { r -> if (ok) r.copy(done = r.done + id, current = null) else r.copy(ids = r.ids - id, current = null) }
            }
            progress.update { it - id }; changes.update { it + 1 }; store.touch()
        }
    }

    @Synchronized fun cancel(id: String) {
        if (queue.firstOrNull() == id && current?.isActive == true) { current?.cancel(); return }
        if (!queue.remove(id)) return
        store.queue = queue.toList(); run.update { it.copy(ids = it.ids - id) }; progress.update { it - id }
    }
    @Synchronized fun cancelAll() { queue.drop(1).forEach(::cancel); queue.firstOrNull()?.let(::cancel) }

    private class Paused : CancellationException("paused")
    /** Android takes the network or the time away: stops, and keeps the list for [resume]. */
    fun pause() {
        val left = synchronized(this) { val l = queue.toList(); worker?.cancel(); current?.cancel(Paused()); worker = null; queue.clear(); run.value = Run(); progress.value = emptyMap(); l }
        store.queue = left
    }
    fun resume() = start(store.queue)
    val idle: Boolean @Synchronized get() = queue.isEmpty()

    /** Deletes a model; one that is being downloaded is stopped first, or its last bytes would be written after the folder is gone. */
    fun remove(id: String) {
        val running = synchronized(this) { if (queue.firstOrNull() == id) current else null }
        cancel(id)
        if (running == null) { store.remove(id); changes.update { it + 1 } }
        else scope.launch { running.join(); store.remove(id); changes.update { it + 1 } }
    }

    private companion object { const val SPARE = 200L * 1_048_576 }
}
