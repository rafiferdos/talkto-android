package app.talkto.ui.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import app.talkto.model.ModelFilter
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.speech.CleanupPacks
import app.talkto.model.ModelRanking
import app.talkto.model.RankBy
import app.talkto.design.TalktoScreen
import app.talkto.design.ruleColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.talkto.R
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelInfo
import app.talkto.speech.ModelStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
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
        errors.value = errors.value - id
        jobs[id] = scope.launch {
            try {
                progress.value = progress.value + (id to -1f)
                store.download(id).collect { p -> progress.value = progress.value + (id to if (p.total > 0) p.done.toFloat() / p.total else -1f) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.value = errors.value + (id to (e.message ?: "unknown error")) }
            finally { progress.value = progress.value - id; changes.value++ }
        }
    }

    @Synchronized fun cancel(id: String) { jobs[id]?.cancel() }
    fun remove(id: String) { cancel(id); store.remove(id); changes.value++ }
}

data class CleanupRow(val model: CleanupModel, val installed: Boolean, val progress: Float?, val error: String?, val chosen: Boolean, val auto: Boolean)

/** One card on the Models page: the model, where it stands, and the numbers behind its rank (each says whether it was measured on this phone or on the PC). */
data class ModelRow(
    val info: ModelInfo, val installed: Boolean, val progress: Float?, val selected: Boolean, val error: String?, val supported: Boolean, val partial: Boolean,
    val position: Int = 0, val total: Int = 0, val crowns: List<String> = emptyList(),
    val rtfx: Double? = null, val rtfxOnPhone: Boolean = false, val memoryMb: Int? = null, val memoryOnPhone: Boolean = false,
)

@HiltViewModel
class ModelsViewModel @Inject constructor(private val store: ModelStore, private val downloads: ModelDownloads, private val settings: app.talkto.ui.settings.SettingsRepository, private val measuring: app.talkto.speech.ModelMeasuring) : ViewModel() {
    /** The speech model Auto would pick for this phone. */
    val recommendedId: String = app.talkto.model.AutoPick.speech(app.talkto.model.HardwareProfile(CleanupHardware.totalMb, 0), true, settings.language)
    /** 0 = speech models, 1 = cleanup models. */
    val tab = MutableStateFlow(0)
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
    val rank = MutableStateFlow(RankBy.Recommended)
    val filter = MutableStateFlow(ModelFilter.All)
    private val phone = MutableStateFlow(store.measures())
    /** The model being measured on this phone right now, if any. */
    val measuringId = MutableStateFlow<String?>(null)
    val rows: StateFlow<List<ModelRow>> = combine(downloads.progress, downloads.errors, downloads.changes, selection, combine(rank, filter, phone) { r, f, p -> Triple(r, f, p) }) { prog, err, _, sel, (by, flt, ph) ->
        val installed = ModelCatalog.all.filter { store.isInstalled(it.id) }.map { it.id }.toSet()
        val language = settings.language
        val ordered = ModelRanking.order(ModelCatalog.all, by, language = language, phone = ph)
        ordered.filter { ModelRanking.matches(it, flt, installed) }.map { m ->
            ModelRow(
                m, m.id in installed, prog[m.id], sel == m.id, err[m.id], ModelCatalog.isSupported(m), store.packDir(m.id)?.let { d -> d.exists() && m.id !in installed } ?: false,
                position = ordered.indexOf(m) + 1, total = ordered.size, crowns = ModelRanking.crowns(m, ModelCatalog.all, ph),
                rtfx = ModelRanking.speedOf(m, ph), rtfxOnPhone = m.id in ph, memoryMb = ModelRanking.memoryOf(m, ph), memoryOnPhone = m.id in ph,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(onBack: () -> Unit, vm: ModelsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val cleanupRows by vm.cleanupRows.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<ModelInfo?>(null) }
    TalktoScreen(stringResource(R.string.models_title), stringResource(R.string.navigate_back), onBack) { slot ->
        LazyColumn(slot.source.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = slot.topPad + 8.dp, bottom = 32.dp)) {
            item { Tabs(tab, vm) }
            if (tab == 0) {
                item { Text(stringResource(R.string.models_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { SortAndFilter(vm) }
                item { MeasureRow(vm) }
                if (rows.isEmpty()) item { Text(stringResource(R.string.models_no_match), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(rows, key = { it.info.id }) { r -> Box(Modifier.animateItem()) { ModelCard(r, vm, onRemove = { removing = r.info }) } }
            } else {
                item { Text(stringResource(R.string.cleanup_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { Text(stringResource(R.string.cleanup_engine_note), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                items(cleanupRows, key = { it.model.id }) { r -> Box(Modifier.animateItem()) { CleanupCard(r, vm) } }
            }
        }
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text(stringResource(R.string.models_remove_q, m.name)) }, text = { Text(stringResource(R.string.models_remove_text)) },
            confirmButton = { TextButton({ vm.remove(m.id); removing = null }) { Text(stringResource(R.string.models_remove, m.name)) } },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SortAndFilter(vm: ModelsViewModel) {
    val by by vm.rank.collectAsStateWithLifecycle()
    val flt by vm.filter.collectAsStateWithLifecycle()
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RankBy.entries.forEach { r -> FilterChip(by == r, { vm.rank.value = r }, { Text(stringResource(when (r) { RankBy.Recommended -> R.string.sort_recommended; RankBy.Speed -> R.string.sort_speed; RankBy.Accuracy -> R.string.sort_accuracy; RankBy.Memory -> R.string.sort_memory; RankBy.Size -> R.string.sort_size; RankBy.Languages -> R.string.sort_languages })) }, Modifier.testTag("sort-${r.name}")) }
        }
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { item {
            ModelFilter.entries.filter { it != ModelFilter.All }.forEach { f ->
                FilterChip(flt == f, { vm.filter.value = if (flt == f) ModelFilter.All else f }, {
                    Text(stringResource(when (f) { ModelFilter.Downloaded -> R.string.filter_downloaded; ModelFilter.EnglishOnly -> R.string.filter_english; ModelFilter.ManyLanguages -> R.string.filter_many; ModelFilter.SensesTone -> R.string.filter_senses_tone; ModelFilter.Under500Mb -> R.string.filter_under_500; ModelFilter.Bangla -> R.string.filter_bangla; ModelFilter.All -> R.string.filter_all }))
                }, Modifier.testTag("filter-${f.name}"))
            }
        } }
    }
}

@Composable
private fun Tabs(tab: Int, vm: ModelsViewModel) {
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        listOf(R.string.models_tab_speech, R.string.models_tab_cleanup).forEachIndexed { i, label ->
            SegmentedButton(tab == i, { vm.tab.value = i }, androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, 2), modifier = Modifier.testTag("models-tab-$i")) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun CleanupCard(r: CleanupRow, vm: ModelsViewModel) {
    val m = r.model
    Column(Modifier.fillMaxWidth().testTag("cleanup-model-${m.id}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                if (r.auto) Text(stringResource(R.string.cleanup_auto_pick), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(m.does, style = MaterialTheme.typography.bodyMedium)
            Text(m.license + " · " + sizeText(m.downloadMb) + " · " + stringResource(R.string.cleanup_needs, "%.1f GB".format(m.needMb / 1024.0)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                r.progress != null -> {
                    if (r.progress >= 0) LinearProgressIndicator(progress = { r.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton({ vm.cancelCleanup(m) }) { Text(stringResource(R.string.models_cancel)) }
                }
                r.installed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.chosen) Text(stringResource(R.string.cleanup_in_use), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.primary)
                    else Button({ vm.useCleanup(m) }) { Text(stringResource(R.string.cleanup_use)) }
                    TextButton({ vm.removeCleanup(m) }) { Text(stringResource(R.string.models_remove, m.name)) }
                }
                else -> {
                    r.error?.let { Text(stringResource(R.string.models_failed, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button({ vm.downloadCleanup(m) }, Modifier.testTag("download-cleanup-${m.id}")) { Text(stringResource(R.string.models_download, sizeText(m.downloadMb))) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

@Composable
private fun ModelCard(r: ModelRow, vm: ModelsViewModel, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("model-${r.info.id}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(r.info.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(if (r.info.tones) R.string.models_tone_yes else R.string.models_tone_no), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(r.info.blurb, style = MaterialTheme.typography.bodyMedium)
            if (r.crowns.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                r.crowns.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 2.dp)) }
            }
            Text(facts(r), Modifier.testTag("facts-${r.info.id}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!r.info.phoneTested) Text(stringResource(R.string.models_phone_untested), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                !r.supported -> Text(stringResource(R.string.models_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
                r.progress != null -> {
                    if (r.progress >= 0) LinearProgressIndicator(progress = { r.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton({ vm.cancel(r.info.id) }) { Text(stringResource(R.string.models_cancel)) }
                }
                r.installed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.selected) Text(stringResource(R.string.models_in_use), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.primary)
                    else Button({ vm.use(r.info.id) }) { Text(stringResource(R.string.models_use)) }
                    TextButton(onRemove) { Text(stringResource(R.string.models_remove, r.info.name)) }
                }
                else -> {
                    if (r.partial) Text(stringResource(R.string.models_paused), style = MaterialTheme.typography.bodySmall)
                    r.error?.let { Text(stringResource(R.string.models_failed, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    val label = stringResource(R.string.models_download, sizeText(r.info.downloadMb))
                    // Only the model this phone would pick gets the filled button; the others are quieter.
                    if (r.info.id == vm.recommendedId) Button({ vm.download(r.info.id) }, Modifier.testTag("download-${r.info.id}")) { Text(label) }
                    else androidx.compose.material3.FilledTonalButton({ vm.download(r.info.id) }, Modifier.testTag("download-${r.info.id}")) { Text(label) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

/** "#2 of 17 · 3.5 % word errors (PC, English) · 4.1× real time (this phone) · 1.1 GB (this phone) · CC-BY-4.0" */
@Composable
private fun facts(r: ModelRow): String {
    val parts = ArrayList<String>()
    if (r.total > 0) parts += stringResource(R.string.models_rank, r.position, r.total)
    r.info.wer?.let { parts += stringResource(R.string.models_wer, "%.1f".format(it)) }
    r.rtfx?.let { parts += stringResource(if (r.rtfxOnPhone) R.string.models_speed_phone else R.string.models_speed_pc, "%.1f".format(it)) }
    r.memoryMb?.let { parts += stringResource(if (r.memoryOnPhone) R.string.models_memory_phone else R.string.models_memory_pc, "%.1f GB".format(it / 1024.0)) }
    parts += r.info.license
    return parts.joinToString(" · ")
}

@Composable
private fun MeasureRow(vm: ModelsViewModel) {
    val measuringId by vm.measuringId.collectAsStateWithLifecycle()
    if (!vm.hasInstalled()) return
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ vm.measureAll() }, enabled = measuringId == null, modifier = Modifier.testTag("models-measure")) {
            Text(if (measuringId == null) stringResource(R.string.models_measure) else stringResource(R.string.models_measuring, androidx.compose.runtime.remember(measuringId) { ModelCatalog.find(measuringId)?.name ?: "" }))
        }
        Text(stringResource(R.string.models_measure_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun sizeText(mib: Int) = if (mib >= 1024) "%.2f GB".format(mib / 1024.0) else "$mib MB"
