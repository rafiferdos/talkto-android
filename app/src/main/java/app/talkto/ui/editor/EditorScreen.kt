package app.talkto.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.design.NoteColorTokens
import app.talkto.model.NoteColors
import app.talkto.model.NoteKind
import app.talkto.ui.LocalFileStore
import app.talkto.ui.home.ColourPicker
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(onBack: () -> Unit, onVoice: ((Long) -> Unit)? = null, vm: EditorViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val c = NoteColorTokens.of(s.color, LocalIsDark.current)
    val leave: () -> Unit = { scope.launch { vm.flush(); onBack() } }
    BackHandler(onBack = leave)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { scope.launch { vm.flush() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::addImage) }
    var colours by remember { mutableStateOf(false) }
    var labels by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val files = LocalFileStore.current

    Scaffold(
        containerColor = c.fill,
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.fill),
                navigationIcon = { IconButton(leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.navigate_back), tint = c.text) } },
                actions = {
                    IconButton(vm::togglePin) { Icon(if (s.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, stringResource(if (s.pinned) R.string.action_unpin else R.string.action_pin), tint = c.text) }
                    IconButton(vm::toggleArchive) { Icon(if (s.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, stringResource(if (s.archived) R.string.action_unarchive else R.string.action_archive), tint = c.text) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more), tint = c.text) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (s.kind == NoteKind.Text) R.string.editor_to_list else R.string.editor_to_text)) },
                                onClick = { menu = false; vm.toggleKind() },
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.action_trash)) }, onClick = { menu = false; vm.trashNote(); onBack() })
                        }
                    }
                },
            )
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton({ colours = true }) { Icon(Icons.Outlined.Palette, stringResource(R.string.action_colour), tint = c.text) }
                    DropdownMenu(colours, { colours = false }) { ColourPicker(selected = s.color, onPick = { colours = false; vm.setColor(it) }) }
                }
                if (onVoice != null && s.id != 0L) IconButton({ scope.launch { vm.flush(); onVoice(s.id) } }, Modifier.testTag("editor-voice")) { Icon(Icons.Outlined.Mic, stringResource(R.string.editor_continue_voice), tint = c.text) }
                IconButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Outlined.Image, stringResource(R.string.editor_add_image), tint = c.text) }
                Box {
                    IconButton({ labels = true }) { Icon(Icons.AutoMirrored.Outlined.Label, stringResource(R.string.editor_labels), tint = c.text) }
                    DropdownMenu(labels, { labels = false }) {
                        if (s.allLabels.isEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.editor_no_labels)) }, onClick = { labels = false })
                        s.allLabels.forEach { l ->
                            DropdownMenuItem(
                                text = { Text(if (l in s.labels) "✓ $l" else l) }, onClick = { vm.toggleLabel(l) },
                                modifier = Modifier.testTag("editor-label-$l"),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (!s.loaded) return@Scaffold
        LazyColumn(Modifier.padding(padding).fillMaxSize().imePadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            items(s.images, key = { it }) { path ->
                val f = remember(path) { runCatching { files.resolve(path) }.getOrNull() }
                Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    if (f != null) AsyncImage(f, null, Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.FillWidth)
                    IconButton({ vm.removeImage(path) }, Modifier.align(Alignment.TopEnd)) {
                        Icon(Icons.Filled.Close, stringResource(R.string.editor_remove_image), Modifier.background(c.fill.copy(alpha = 0.8f), CircleShape).padding(4.dp), tint = c.text)
                    }
                }
            }
            item(key = "title") {
                Field(s.title, vm::setTitle, stringResource(R.string.editor_title_hint), MaterialTheme.typography.titleLarge, c.text, c.secondary, Modifier, tag = "editor-title")
            }
            if (s.audioPath != null || s.enrichText != null) item(key = "voice") {
                VoiceNotePanel(s.audioPath, s.enrichText, s.body, c.text, c.secondary)
            }
            if (s.labels.isNotEmpty()) item(key = "labels") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    s.labels.forEach { l -> Text(l, Modifier.border(1.dp, c.secondary.copy(alpha = 0.6f), CircleShape).clickable { vm.toggleLabel(l) }.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = c.secondary) }
                }
            }
            if (s.kind == NoteKind.Text) item(key = "body") {
                Field(s.body, vm::setBody, stringResource(R.string.editor_body_hint), MaterialTheme.typography.bodyLarge, c.text, c.secondary, Modifier.fillMaxWidth().heightIn(min = 160.dp), tag = "editor-body", singleLine = false)
            } else {
                items(s.items.filter { !it.checked }, key = { it.key }) { item -> Row(item, vm, s.focusKey, c.text, c.secondary) }
                item(key = "add") {
                    Row(Modifier.fillMaxWidth().clickable { vm.addItemAfter(null) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Add, null, Modifier.padding(horizontal = 12.dp), tint = c.secondary)
                        Text(stringResource(R.string.editor_add_item), color = c.secondary)
                    }
                }
                val done = s.items.filter { it.checked }
                if (done.isNotEmpty()) {
                    item(key = "done-h") { Text(stringResource(R.string.editor_show_completed) + " (${done.size})", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = c.secondary) }
                    items(done, key = { it.key }) { item -> Row(item, vm, s.focusKey, c.text, c.secondary) }
                }
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, style: androidx.compose.ui.text.TextStyle, text: androidx.compose.ui.graphics.Color, hintColor: androidx.compose.ui.graphics.Color, modifier: Modifier, tag: String, singleLine: Boolean = false) {
    Box(modifier.padding(vertical = 4.dp)) {
        if (value.isEmpty()) Text(hint, style = style, color = hintColor)
        BasicTextField(value, onChange, Modifier.fillMaxWidth().testTag(tag), textStyle = style.copy(color = text), cursorBrush = SolidColor(text), singleLine = singleLine)
    }
}

@Composable
private fun Row(item: EditItem, vm: EditorViewModel, focusKey: Long?, text: androidx.compose.ui.graphics.Color, secondary: androidx.compose.ui.graphics.Color) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusKey) { if (focusKey == item.key) { runCatching { focus.requestFocus() }; vm.focusHandled() } }
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(item.checked, { vm.toggleItem(item.key) }, Modifier.testTag("check-${item.key}"))
        BasicTextField(
            value = item.text, onValueChange = { vm.setItemText(item.key, it) },
            modifier = Modifier.weight(1f).focusRequester(focus).testTag("item-${item.key}").onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.Backspace && item.text.isEmpty()) { vm.removeItem(item.key); true } else false
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (item.checked) secondary else text, textDecoration = if (item.checked) TextDecoration.LineThrough else null),
            cursorBrush = SolidColor(text), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { vm.addItemAfter(item.key) }),
        )
        IconButton({ vm.removeItem(item.key) }) { Icon(Icons.Filled.Close, stringResource(R.string.editor_remove_item), tint = secondary) }
    }
}
