package app.talkto.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.talkto.R
import app.talkto.data.NoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LabelsViewModel @Inject constructor(private val notes: NoteRepository) : ViewModel() {
    val labels: StateFlow<List<String>> = notes.observeLabels().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** True after a create or rename was refused because the name is taken; cleared by the next edit. */
    val clash = MutableStateFlow(false)

    fun create(name: String) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isEmpty()) return@launch
        if (labels.value.any { it.equals(clean, ignoreCase = true) }) clash.value = true else { clash.value = false; notes.createLabel(clean) }
    }

    fun rename(old: String, new: String) = viewModelScope.launch {
        runCatching { notes.renameLabel(old, new) }.onSuccess { clash.value = false }.onFailure { clash.value = true }
    }

    fun delete(name: String) = viewModelScope.launch { notes.deleteLabel(name) }
    fun dismissClash() { clash.value = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditLabelsScreen(onBack: () -> Unit, vm: LabelsViewModel = hiltViewModel()) {
    val labels by vm.labels.collectAsStateWithLifecycle()
    val clash by vm.clash.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.labels_title)) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.navigate_back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it; vm.dismissClash() }, singleLine = true, modifier = Modifier.weight(1f).testTag("label-draft"),
                    placeholder = { Text(stringResource(R.string.labels_create_hint)) }, isError = clash,
                    supportingText = if (clash) { { Text(stringResource(R.string.labels_exists)) } } else null,
                )
                IconButton({ vm.create(draft); if (draft.isNotBlank() && labels.none { it.equals(draft.trim(), true) }) draft = "" }, Modifier.testTag("label-create")) {
                    Icon(Icons.Filled.Add, stringResource(R.string.labels_create))
                }
            }
            if (labels.isEmpty()) Text(stringResource(R.string.labels_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn {
                items(labels, key = { it }) { name ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("label-$name"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Label, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        IconButton({ renaming = name }) { Icon(Icons.Outlined.Edit, stringResource(R.string.labels_rename) + " " + name) }
                        IconButton({ deleting = name }) { Icon(Icons.Outlined.Delete, stringResource(R.string.labels_delete) + " " + name) }
                    }
                }
            }
        }
    }

    renaming?.let { old ->
        var text by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renaming = null; vm.dismissClash() },
            title = { Text(stringResource(R.string.labels_rename)) },
            text = {
                OutlinedTextField(text, { text = it; vm.dismissClash() }, singleLine = true, isError = clash, modifier = Modifier.testTag("label-rename"),
                    supportingText = if (clash) { { Text(stringResource(R.string.labels_exists)) } } else null)
            },
            confirmButton = { TextButton({ vm.rename(old, text); if (text.isNotBlank() && (text.equals(old, true) || labels.none { it.equals(text.trim(), true) })) renaming = null }) { Text(stringResource(R.string.labels_rename)) } },
            dismissButton = { TextButton({ renaming = null; vm.dismissClash() }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.labels_delete)) }, text = { Text(name) },
            confirmButton = { TextButton({ vm.delete(name); deleting = null }) { Text(stringResource(R.string.labels_delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}
