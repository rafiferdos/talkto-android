package app.talkto.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
class ModelDownloads @Inject constructor(private val store: ModelStore) {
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
            } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.update { it + (id to (e.message ?: "unknown error")) } }
            finally { progress.update { it - id }; changes.update { it + 1 } }
        }
    }

    @Synchronized fun cancel(id: String) { jobs[id]?.cancel() }
    fun remove(id: String) { cancel(id); store.remove(id); changes.update { it + 1 } }
}

data class CleanupRow(val model: CleanupModel, val installed: Boolean, val progress: Float?, val error: String?, val chosen: Boolean, val auto: Boolean)

/** One card on the Models page: the model, where it stands, and its three meters (accuracy, speed, size) for the language the page is showing. */
data class ModelRow(
    val info: ModelInfo, val installed: Boolean, val progress: Float?, val inUse: Boolean, val error: String?, val supported: Boolean, val partial: Boolean,
    val accuracy: Meter, val speed: Meter, val size: Meter, val revision: String?,
)

/** The page: the model in use now (null = none), the other downloaded models it can be switched to, and the sections in order. */
data class ModelsPage(val inUse: ModelRow?, val switchTo: List<ModelRow>, val sections: List<Pair<ModelSection, List<ModelRow>>>)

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

    private val cleanupChoice = MutableStateFlow(settings.cleanupModel)
    val cleanupRows: StateFlow<List<CleanupRow>> = combine(downloads.progress, downloads.errors, downloads.changes, cleanupChoice) { prog, err, _, choice ->
        val auto = CleanupModels.pick(CleanupHardware.totalMb, settings.language).id
        CleanupModels.all.map { m -> val id = CleanupPacks.idOf(m); CleanupRow(m, store.isInstalled(id), prog[id], err[id], choice == m.id, m.id == auto) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun downloadCleanup(m: CleanupModel) = downloads.start(CleanupPacks.idOf(m))
    fun cancelCleanup(m: CleanupModel) = downloads.cancel(CleanupPacks.idOf(m))
    fun removeCleanup(m: CleanupModel) { downloads.remove(CleanupPacks.idOf(m)); if (settings.cleanupModel == m.id) { settings.cleanupModel = "auto"; cleanupChoice.value = "auto" } }
    fun useCleanup(m: CleanupModel) { settings.cleanupModel = m.id; cleanupChoice.value = m.id }

    private val selection = MutableStateFlow(store.selected)
    private val phone = MutableStateFlow(store.measures())
    /** The model being measured on this phone right now, if any. */
    val measuringId = MutableStateFlow<String?>(null)

    val page: StateFlow<ModelsPage> = combine(downloads.progress, downloads.errors, downloads.changes, selection, combine(language, phone) { l, p -> l to p }) { prog, err, _, _, (lang, ph) ->
        val installed = ModelCatalog.all.filter { store.isInstalled(it.id) }.map { it.id }.toSet()
        // "In use" is the model the next recording uses, so it follows the language in Settings, not the chip: whatever the page is showing.
        val heroLang = ModelLanguage.of(settings.language)
        val activeId = store.active(settings.language)
        fun row(m: ModelInfo, l: ModelLanguage) = ModelRow(
            m, m.id in installed, prog[m.id], m.id == activeId, err[m.id], ModelCatalog.isSupported(m), store.packDir(m.id)?.let { d -> d.exists() && m.id !in installed } ?: false,
            ModelMeters.accuracy(m, l), ModelMeters.speed(m, l, ph), ModelMeters.size(m), store.revisionOf(m.id),
        )
        val sections = ModelSections.of(ModelCatalog.all, lang, store.hardware(), ph).map { (s, ms) -> s to ms.map { row(it, lang) } }
        val inUse = ModelCatalog.find(activeId)?.takeIf { it.id in installed }?.let { row(it, heroLang) }
        val others = ModelCatalog.all.filter { it.id in installed && it.id != inUse?.info?.id && ModelCatalog.isSupported(it) && it.hears(settings.language) }.map { row(it, heroLang) }
        ModelsPage(inUse, others, sections)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelsPage(null, emptyList(), emptyList()))

    /** Runs the test clip through every downloaded model that can run for real here, one after another, and keeps the numbers. */
    fun measureAll() {
        if (measuringId.value != null) return
        viewModelScope.launch(Dispatchers.Default) {
            try {
                for (m in ModelCatalog.all.filter { store.isInstalled(it.id) }) {
                    measuringId.value = m.id
                    runCatching { measuring.measure(m.id) }.getOrNull()?.let { phone.value = store.measures() }
                }
            } finally { measuringId.value = null }
        }
    }
    fun hasInstalled(): Boolean = ModelCatalog.all.any { store.isInstalled(it.id) }

    fun download(id: String) = downloads.start(id)
    fun cancel(id: String) = downloads.cancel(id)
    fun remove(id: String) { downloads.remove(id); if (selection.value == id) selection.value = store.selected }
    fun use(id: String) { store.selected = id; selection.value = id }
}
