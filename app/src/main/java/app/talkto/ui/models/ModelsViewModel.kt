package app.talkto.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.talkto.model.AutoProfile
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.model.HardwareProfile
import app.talkto.model.Meter
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelInfo
import app.talkto.model.ModelLanguage
import app.talkto.model.ModelMeters
import app.talkto.model.ModelSection
import app.talkto.model.ModelSections
import app.talkto.speech.CleanupPacks
import app.talkto.speech.ModelStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Downloads run in the app's own scope so leaving the screen does not stop them; killing the process pauses them (the `.part` files stay). */
@Singleton
class ModelDownloads @Inject constructor(private val store: ModelStore, private val measuring: app.talkto.speech.ModelMeasuring) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()
    /** 0..1 per model being downloaded; -1 while the size is unknown. */
    val progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val changes = MutableStateFlow(0)

    @Synchronized fun start(id: String) {
        if (jobs[id]?.isActive == true) return
        errors.update { it - id }
        jobs[id] = scope.launch {
            try {
                progress.update { it + (id to -1f) }
                store.download(id).collect { p -> progress.update { it + (id to if (p.total > 0) p.done.toFloat() / p.total else -1f) } }
                // first use on this phone: find out once whether the GPU path gives the same words
                launch(Dispatchers.Default) { runCatching { measuring.checkGpu(id) } }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.update { it + (id to (e.message ?: "unknown error")) } }
            finally { progress.update { it - id }; changes.update { it + 1 }; store.touch() }
        }
    }

    @Synchronized fun cancel(id: String) { jobs[id]?.cancel() }
    fun remove(id: String) { cancel(id); store.remove(id); changes.update { it + 1 } }
}

data class CleanupRow(val model: CleanupModel, val installed: Boolean, val progress: Float?, val error: String?, val chosen: Boolean, val auto: Boolean)

/** One model of the Notetaker and what it does there ([job] is a string resource). */
data class MeetingModelRow(val job: Int, val packId: String, val name: String, val mb: Int, val installed: Boolean, val progress: Float?, val error: String?, val tooBig: Boolean)

/** One card on the Models page: the model, where it stands, and its three meters (accuracy, speed, size) for the language the page is showing. */
data class ModelRow(
    val info: ModelInfo, val installed: Boolean, val progress: Float?, val inUse: Boolean, val error: String?, val supported: Boolean, val partial: Boolean,
    val accuracy: Meter, val speed: Meter, val size: Meter, val revision: String?,
    /** "Score 82 on vivo X200, GPU", once benchmarked on this phone. */
    val score: String? = null,
)

/** Auto is on: [profile] is "quality" or "speed", [choosing] the downloaded model it picks for the next recording (null when none is downloaded). */
data class AutoBanner(val profile: String, val choosing: String?)

/** The page: the model in use now (null = none), the other downloaded models it can be switched to, and the sections in order. [auto] is set while Auto picks instead of the user. */
data class ModelsPage(val inUse: ModelRow?, val switchTo: List<ModelRow>, val sections: List<Pair<ModelSection, List<ModelRow>>>, val auto: AutoBanner? = null)

@HiltViewModel
class ModelsViewModel @Inject constructor(
    private val store: ModelStore, private val downloads: ModelDownloads,
    private val settings: app.talkto.ui.settings.SettingsRepository, private val measuring: app.talkto.speech.ModelMeasuring,
) : ViewModel() {
    /** The speech model Auto would pick for this phone and the language in Settings (it gets the filled download button). */
    val recommendedId: String = app.talkto.model.AutoPick.speech(HardwareProfile(CleanupHardware.totalMb, 0), true, settings.language)
    /** 0 = speech models, 1 = cleanup models. */
    val tab = MutableStateFlow(0)
    val language = MutableStateFlow(ModelLanguage.of(settings.language))
    val query = MutableStateFlow("")

    private val cleanupChoice = MutableStateFlow(settings.cleanupModel)
    val cleanupRows: StateFlow<List<CleanupRow>> = combine(downloads.progress, downloads.errors, downloads.changes, cleanupChoice) { prog, err, _, choice ->
        val auto = CleanupModels.pick(CleanupHardware.totalMb, settings.language).id
        CleanupModels.all.filter { it.offered(CleanupHardware.totalMb) || choice == it.id }.map { m -> val id = CleanupPacks.idOf(m); CleanupRow(m, store.isInstalled(id), prog[id], err[id], choice == m.id, m.id == auto) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val meeting = app.talkto.meeting.MeetingModels(store, settings)
    /** What the Notetaker uses, one row per job. */
    val meetingRows: StateFlow<List<MeetingModelRow>> = combine(downloads.progress, downloads.errors, downloads.changes, store.changes) { prog, err, _, _ ->
        meeting.jobs().map { j -> MeetingModelRow(j.job, j.packId, j.name, j.mb, store.isInstalled(j.packId), prog[j.packId], err[j.packId], j.tooBig) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun downloadCleanup(m: CleanupModel) = downloads.start(CleanupPacks.idOf(m))
    fun cancelCleanup(m: CleanupModel) = downloads.cancel(CleanupPacks.idOf(m))
    fun removeCleanup(m: CleanupModel) { downloads.remove(CleanupPacks.idOf(m)); if (settings.cleanupModel == m.id) { settings.cleanupModel = "auto"; cleanupChoice.value = "auto" } }
    fun useCleanup(m: CleanupModel) { settings.cleanupModel = m.id; cleanupChoice.value = m.id }

    private val phone = MutableStateFlow(store.measures())
    /** The model being measured on this phone right now, if any. */
    val measuringId = MutableStateFlow<String?>(null)

    val page: StateFlow<ModelsPage> = combine(downloads.progress, downloads.errors, downloads.changes, store.changes, combine(language, phone, query) { l, p, q -> Triple(l, p, q) }) { prog, err, _, _, (lang, ph, q) ->
        val installed = ModelCatalog.all.filter { store.isInstalled(it.id) }.map { it.id }.toSet()
        // "In use" is the model the next recording uses, so it follows the language in Settings, not the chip: whatever the page is showing.
        val heroLang = ModelLanguage.of(settings.language)
        val activeId = store.active(settings.language)
        fun row(m: ModelInfo, l: ModelLanguage) = ModelRow(
            m, m.id in installed, prog[m.id], m.id == activeId, err[m.id], ModelCatalog.isSupported(m), store.packDir(m.id)?.let { d -> d.exists() && m.id !in installed } ?: false,
            ModelMeters.accuracy(m, l), ModelMeters.speed(m, l, ph), ModelMeters.size(m), store.revisionOf(m.id), ph[m.id]?.let { scoreText(it) },
        )
        val sections = ModelSections.of(ModelSections.search(ModelCatalog.all, q), lang, store.hardware(), ph).map { (s, ms) -> s to ms.map { row(it, lang) } }
        val inUse = ModelCatalog.find(activeId)?.takeIf { it.id in installed }?.let { row(it, heroLang) }
        val others = ModelCatalog.all.filter { it.id in installed && it.id != inUse?.info?.id && ModelCatalog.isSupported(it) && it.hears(settings.language) }.map { row(it, heroLang) }
        val auto = AutoProfile.of(store.autoProfile).takeIf { it != AutoProfile.Manual }?.let { AutoBanner(store.autoProfile, (store.resolve(settings.language) as? app.talkto.speech.ModelStore.Pick.Auto)?.id?.let { id -> ModelCatalog.find(id)?.name }) }
        ModelsPage(inUse, others, sections, auto)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelsPage(null, emptyList(), emptyList()))

    private fun scoreText(m: app.talkto.model.ModelMeasure): String {
        val s = app.talkto.model.PhoneScore.of(m, store.hardware().totalMb)
        return "Score ${s.value} on ${store.deviceName}, ${if (m.backend == "cpu") "CPU" else "GPU"}" + if (s.accuracyMeasured) "" else " (speed only)"
    }

    /** Benchmarks one downloaded model. */
    fun benchmark(id: String) = run(listOf(id))

    /** Runs the bundled clips through every downloaded model that can run for real here, one after another, and keeps the numbers. */
    fun measureAll() = run(ModelCatalog.all.map { it.id }.filter { store.isInstalled(it) })

    /** How far a "Benchmark all" is: done and total. */
    val measuringProgress = MutableStateFlow(0 to 0)

    private fun run(ids: List<String>) {
        if (measuringId.value != null || ids.isEmpty()) return
        measuringId.value = ids.first()
        viewModelScope.launch(Dispatchers.Default) {
            try {
                ids.forEachIndexed { i, id ->
                    measuringId.value = id; measuringProgress.value = (i + 1) to ids.size
                    runCatching { measuring.measure(id) }.getOrNull()?.let { phone.value = store.measures() }
                }
            } finally { measuringId.value = null }
        }
    }
    fun hasInstalled(): Boolean = ModelCatalog.all.any { store.isInstalled(it.id) }

    fun download(id: String) = downloads.start(id)
    fun cancel(id: String) = downloads.cancel(id)
    fun remove(id: String) { downloads.remove(id) }
    /** Choosing a model turns Auto off: with Auto on the pick would be ignored and the page would say one thing while recordings did another. */
    fun use(id: String) { store.autoProfile = "manual"; store.selected = id }
    /** The banner's action: stop letting Auto choose. If nothing of the user's own was ever chosen, the model Auto is using becomes the choice. */
    fun useOwnChoice() {
        val now = (store.resolve(settings.language) as? app.talkto.speech.ModelStore.Pick.Auto)?.id
        val own = store.selected
        if (own == null || !store.isInstalled(own)) now?.let { store.selected = it }
        store.autoProfile = "manual"
    }
}
