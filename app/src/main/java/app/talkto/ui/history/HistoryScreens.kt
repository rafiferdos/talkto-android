package app.talkto.ui.history

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import app.talkto.design.TalktoScreen
import app.talkto.design.TalktoMono
import app.talkto.design.ruleColor
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.FilePlus
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Trash2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.talkto.R
import app.talkto.data.DictationRepository
import app.talkto.data.NoteRepository
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.DictationRecord
import app.talkto.model.Note
import app.talkto.model.WordEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(private val dictations: DictationRepository, private val notes: NoteRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val items: StateFlow<List<DictationRecord>> = query.flatMapLatest { dictations.observe(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val saved = MutableStateFlow(false)
    fun delete(id: Long) = viewModelScope.launch { dictations.delete(id) }

    /** "Save as note": a new note with the text and its tone marks (the recording stays with the history row). */
    fun saveAsNote(r: DictationRecord) = viewModelScope.launch {
        val enrich = AnnotatedTranscript.parse(r.rawText)
        notes.upsert(Note.blank().copy(body = r.text, tone = enrich.dominantTone))
        saved.value = true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onBack: () -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val fmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    TalktoScreen(stringResource(R.string.history_title), stringResource(R.string.navigate_back), onBack) { slot ->
        LazyColumn(slot.source.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = slot.topPad + 8.dp, bottom = 32.dp)) {
            item {
                OutlinedTextField(q, { vm.query.value = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("history-search"), singleLine = true, shape = androidx.compose.foundation.shape.CircleShape, placeholder = { Text(stringResource(R.string.history_search)) })
                if (saved) Text(stringResource(R.string.history_saved), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.primary)
                if (items.isEmpty()) Text(stringResource(R.string.history_empty), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(items, key = { it.id }) { r ->
                Column(Modifier.fillMaxWidth().testTag("history-${r.id}")) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(fmt.format(r.createdAt.atZone(ZoneId.systemDefault())) + " · " + app.talkto.model.EngineModels.displayName(r.model) + " · ${r.durationMs / 1000}s", fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(r.text.ifBlank { r.error ?: "" }, style = MaterialTheme.typography.bodyLarge)
                        if (r.tags.isNotEmpty()) Text(r.tags.filterNot { it.startsWith("emphasis:") }.joinToString(" · "), fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Row {
                            IconButton({ context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("dictation", r.text)) }) { Icon(Lucide.Copy, stringResource(R.string.action_copy_text)) }
                            IconButton({ vm.saveAsNote(r) }) { Icon(Lucide.FilePlus, stringResource(R.string.history_save_note)) }
                            IconButton({ vm.delete(r.id) }) { Icon(Lucide.Trash2, stringResource(R.string.editor_delete)) }
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
                }
            }
        }
    }
}

@HiltViewModel
class WordListViewModel @Inject constructor(private val dictations: DictationRepository) : ViewModel() {
    val words: StateFlow<List<WordEntry>> = dictations.observeWords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val error = MutableStateFlow<String?>(null)

    fun save(id: Long, find: String, replace: String, done: () -> Unit) = viewModelScope.launch {
        runCatching { if (id == 0L) dictations.addWord(find, replace) else dictations.updateWord(id, find, replace) }
            .onSuccess { error.value = null; done() }.onFailure { error.value = it.message }
    }
    fun delete(id: Long) = viewModelScope.launch { dictations.deleteWord(id) }
    fun clearError() { error.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordListScreen(onBack: () -> Unit, vm: WordListViewModel = hiltViewModel()) {
    val words by vm.words.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<WordEntry?>(null) }
    TalktoScreen(
        stringResource(R.string.words_title), stringResource(R.string.navigate_back), onBack,
        floating = {
            FloatingActionButton({ vm.clearError(); editing = WordEntry("", "") }, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp).testTag("word-add")) { Icon(Lucide.Plus, stringResource(R.string.words_add)) }
        },
    ) { slot ->
        LazyColumn(slot.source.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = slot.topPad + 8.dp, bottom = 96.dp)) {
            item {
                Text(stringResource(R.string.words_intro), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (words.isEmpty()) Text(stringResource(R.string.words_empty), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(words, key = { it.id }) { w ->
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("word-${w.find}"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(w.find, style = MaterialTheme.typography.bodyLarge); Text("→ " + w.replace.ifEmpty { stringResource(R.string.words_removed) }, fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary) }
                        IconButton({ vm.clearError(); editing = w }) { Icon(Lucide.Pencil, stringResource(R.string.labels_rename) + " " + w.find) }
                        IconButton({ vm.delete(w.id) }) { Icon(Lucide.Trash2, stringResource(R.string.editor_delete) + " " + w.find) }
                    }
                    HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
                }
            }
        }
    }
    editing?.let { w ->
        var find by remember(w) { mutableStateOf(w.find) }
        var replace by remember(w) { mutableStateOf(w.replace) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (w.id == 0L) R.string.words_add else R.string.words_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(find, { find = it }, label = { Text(stringResource(R.string.words_find)) }, singleLine = true, modifier = Modifier.testTag("word-find"), isError = error != null, supportingText = error?.let { { Text(it) } })
                    OutlinedTextField(replace, { replace = it }, label = { Text(stringResource(R.string.words_replace)) }, singleLine = true, modifier = Modifier.testTag("word-replace"))
                }
            },
            confirmButton = { TextButton({ vm.save(w.id, find, replace) { editing = null } }, Modifier.testTag("word-save")) { Text(stringResource(R.string.words_save)) } },
            dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}
