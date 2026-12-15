package app.talkto.ui.models

import androidx.compose.foundation.layout.Arrangement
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

data class ModelRow(val info: ModelInfo, val installed: Boolean, val progress: Float?, val selected: Boolean, val error: String?, val supported: Boolean, val partial: Boolean)

@HiltViewModel
class ModelsViewModel @Inject constructor(private val store: ModelStore, private val downloads: ModelDownloads) : ViewModel() {
    private val selection = MutableStateFlow(store.selected)
    val rows: StateFlow<List<ModelRow>> = combine(downloads.progress, downloads.errors, downloads.changes, selection) { prog, err, _, sel ->
        ModelCatalog.all.map { m ->
            ModelRow(m, store.isInstalled(m.id), prog[m.id], sel == m.id, err[m.id], ModelCatalog.isSupported(m), store.packDir(m.id)?.let { d -> d.exists() && !store.isInstalled(m.id) } ?: false)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun download(id: String) = downloads.start(id)
    fun cancel(id: String) = downloads.cancel(id)
    fun remove(id: String) { downloads.remove(id); if (selection.value == id) selection.value = store.selected }
    fun use(id: String) { store.selected = id; selection.value = id }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(onBack: () -> Unit, vm: ModelsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<ModelInfo?>(null) }
    TalktoScreen(stringResource(R.string.models_title), stringResource(R.string.navigate_back), onBack) { slot ->
        LazyColumn(slot.source.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = slot.topPad + 8.dp, bottom = 32.dp)) {
            item { Text(stringResource(R.string.models_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(rows, key = { it.info.id }) { r -> ModelCard(r, vm, onRemove = { removing = r.info }) }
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

@Composable
private fun ModelCard(r: ModelRow, vm: ModelsViewModel, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("model-${r.info.id}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(r.info.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(if (r.info.tones) R.string.models_tone_yes else R.string.models_tone_no), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(r.info.blurb, style = MaterialTheme.typography.bodyMedium)
            Text(r.info.license, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Button({ vm.download(r.info.id) }, Modifier.testTag("download-${r.info.id}")) { Text(stringResource(R.string.models_download, sizeText(r.info.downloadMb))) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

private fun sizeText(mib: Int) = if (mib >= 1024) "%.2f GB".format(mib / 1024.0) else "$mib MB"
