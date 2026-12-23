package app.talkto.ui.editor

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.talkto.design.glass
import app.talkto.design.glassSource
import app.talkto.design.rememberGlass
import app.talkto.design.ruleColor
import com.composables.icons.lucide.Archive
import com.composables.icons.lucide.ArchiveRestore
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Pin
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.PinOff
import androidx.compose.material3.SegmentedButton
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Type
import com.composables.icons.lucide.Tag
import com.composables.icons.lucide.X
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
import androidx.compose.runtime.withFrameNanos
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
import app.talkto.model.ModelCatalog
import app.talkto.model.ToneAnchor
import app.talkto.model.ToneSpan
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.produceState
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.composables.icons.lucide.AudioWaveform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(onBack: () -> Unit, onVoice: ((Long) -> Unit)? = null, onSettings: (() -> Unit)? = null, vm: EditorViewModel = hiltViewModel(), onMakeTasks: ((String) -> Unit)? = null) {
    val s by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val text = scheme.onSurface
    val secondary = scheme.onSurfaceVariant
    val tape = if (s.color != "Default") NoteColorTokens.of(s.color, false).fill else scheme.outlineVariant
    val leave: () -> Unit = { scope.launch { vm.flush(); onBack() } }
    BackHandler(onBack = leave)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { scope.launch { vm.flush() } }
    val body = rememberBodyState(s.loaded, s.bodyHtml, s.body, s.bodyRev, vm::setRichBody)
    val toneTheme = app.talkto.design.LocalToneTheme.current
    // One text: the tone is a lens over it. The spans follow the words as they stand (typed words have none), so they are worked out from the live text, off the main thread.
    val liveText = body.annotatedString.text
    val toneModel = s.model == null || ModelCatalog.find(s.model)?.tones != false
    val spans by produceState(emptyList<ToneSpan>(), s.enrichText, liveText, toneModel, s.kind) {
        value = if (toneModel && s.kind == NoteKind.Text) withContext(Dispatchers.Default) { ToneAnchor.anchor(s.enrichText, liveText) } else emptyList()
    }
    val hasLens = spans.isNotEmpty()
    var lensChosen by remember { mutableStateOf(true) }
    val lens = hasLens && lensChosen
    var format by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val copyNote = {
        val (plain, html) = when {
            lens -> liveText.let { t -> spans.filter { it.end <= t.length }.let { sp -> CopyText.tonedPlain(t, sp) to CopyText.tonedHtml(t, sp, toneTheme) } }
            s.kind == NoteKind.Text -> body.annotatedString.text to body.toHtml()
            else -> s.items.filter { it.text.isNotBlank() }.joinToString("\n") { (if (it.checked) "[x] " else "[ ] ") + it.text }.let { t -> t to app.talkto.model.RichHtml.ofPlain(t) }
        }
        CopyText.put(context, plain, html)
        android.widget.Toast.makeText(context, R.string.editor_copied, android.widget.Toast.LENGTH_SHORT).show()
    }
    var refine by remember { mutableStateOf(false) }
    var modelSheet by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val undoable by vm.modelUndoable.collectAsStateWithLifecycle()
    val appliedLabel = stringResource(R.string.model_applied, ModelCatalog.find(s.model)?.name ?: s.model.orEmpty())
    val undoLabel = stringResource(R.string.model_undo)
    LaunchedEffect(undoable, s.model) {
        if (undoable && s.model != null) {
            val r = snackbar.showSnackbar(appliedLabel, undoLabel, duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) vm.undoModel()
        }
    }
    if (modelSheet && s.audioPath != null) ModelSheet(s.audioPath!!, s.language, s.model, onApply = vm::applyModel, onDismiss = { modelSheet = false })
    if (refine) app.talkto.refine.RefineSheet(
        text = if (s.kind == NoteKind.Text) s.body else s.items.joinToString("\n") { it.text },
        audioPath = s.audioPath, title = s.title, canTitle = true, canRewrite = s.kind == NoteKind.Text,
        onApply = vm::applyRefinement, onDismiss = { refine = false }, onHearAgain = { modelSheet = true }, onOpenSettings = onSettings, onMakeTasks = onMakeTasks,
    )
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::addImage) }
    var colours by remember { mutableStateOf(false) }
    var labels by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val files = LocalFileStore.current
    val glass = rememberGlass()
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val list = rememberLazyListState()
    val bodyFocus = remember { FocusRequester() }
    // a new note is opened to be written: the cursor is there and the keyboard comes up
    LaunchedEffect(s.loaded) { if (s.loaded && s.id == 0L && s.kind == NoteKind.Text && s.title.isBlank() && s.body.isBlank()) { withFrameNanos { }; runCatching { bodyFocus.requestFocus() } } }
    var topPx by remember { mutableIntStateOf(0) }
    var bottomPx by remember { mutableIntStateOf(0) }
    // While typing the list ends above the bar: the field scrolls its cursor into the list, and a list that runs under the bar hid the line being typed.
    val typing by remember(density) { androidx.compose.runtime.derivedStateOf { ime.getBottom(density) > 0 } }
    val barDp = with(density) { bottomPx.toDp() }

    Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = text) { Box(Modifier.fillMaxSize()) {
        if (s.loaded) LazyColumn(
            // the empty paper under a short note is part of the note: a tap there puts the cursor after the last word
            Modifier.fillMaxSize().glassSource(glass).padding(bottom = if (typing) barDp else 0.dp).pointerInput(s.kind, s.recording) {
                if (s.kind == NoteKind.Text && !s.recording) detectTapGestures { at ->
                    val info = list.layoutInfo
                    val item = info.visibleItemsInfo.firstOrNull { it.key == "body" } ?: return@detectTapGestures
                    if (at.y > info.beforeContentPadding + item.offset) { body.selection = TextRange(body.annotatedString.text.length); bodyFocus.requestFocus() }
                }
            },
            list,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = with(density) { topPx.toDp() } + 8.dp, bottom = if (typing) 24.dp else barDp + 24.dp),
        ) {
            items(s.images, key = { it }) { path ->
                val f = remember(path) { runCatching { files.resolve(path) }.getOrNull() }
                Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    if (f != null) AsyncImage(f, null, Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.FillWidth)
                    IconButton({ vm.removeImage(path) }, Modifier.align(Alignment.TopEnd)) {
                        Icon(Lucide.X, stringResource(R.string.editor_remove_image), Modifier.background(scheme.surface.copy(alpha = 0.8f), CircleShape).padding(6.dp), tint = text)
                    }
                }
            }
            if (s.recording) item(key = "recording") {
                Text(stringResource(R.string.editor_recording_into), Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("editor-recording"), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
            }
            item(key = "title") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.color != "Default") { Box(Modifier.width(5.dp).height(34.dp).background(tape, RoundedCornerShape(3.dp))); Spacer(Modifier.width(14.dp)) }
                    Field(s.title, vm::setTitle, stringResource(R.string.editor_title_hint), MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), text, secondary, Modifier.weight(1f), tag = "editor-title", readOnly = s.recording)
                }
            }
            if (s.audioPath != null || s.enrichText != null) item(key = "voice") { Box(Modifier.padding(top = 12.dp)) { VoiceNotePanel(s.audioPath, s.enrichText) } }
            if (s.audioPath != null || hasLens) item(key = "voice-header") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (s.audioPath != null) ModelChip(s.model, { modelSheet = true })
                    Spacer(Modifier.weight(1f))
                    if (hasLens) LensToggle(lens) { lensChosen = !lens }
                }
            }
            if (s.labels.isNotEmpty()) item(key = "labels") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    s.labels.forEach { l -> Text("#$l", Modifier.clickable { vm.toggleLabel(l) }.padding(vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = secondary) }
                }
            }
            if (s.kind == NoteKind.Text) item(key = "body") {
                RichBody(body, stringResource(R.string.editor_body_hint), text, secondary, Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(top = 12.dp), readOnly = s.recording, spans = spans, lens = lens, focus = bodyFocus)
            } else {
                items(s.items.filter { !it.checked }, key = { it.key }) { item -> Row(item, vm, s.focusKey, text, secondary) }
                item(key = "add") {
                    Row(Modifier.fillMaxWidth().clickable { vm.addItemAfter(null) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Lucide.Plus, null, Modifier.padding(horizontal = 12.dp).size(18.dp), tint = secondary)
                        Text(stringResource(R.string.editor_add_item), color = secondary)
                    }
                }
                val done = s.items.filter { it.checked }
                if (done.isNotEmpty()) {
                    item(key = "done-h") { Text(stringResource(R.string.editor_show_completed) + " (${done.size})", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = secondary) }
                    items(done, key = { it.key }) { item -> Row(item, vm, s.focusKey, text, secondary) }
                }
            }
        }
        // top bar
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().glass(glass, strength = 0.98f).onSizeChanged { topPx = it.height }) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(leave) { Icon(Lucide.ArrowLeft, stringResource(R.string.navigate_back), tint = text) }
                Spacer(Modifier.weight(1f))
                IconButton(copyNote, Modifier.testTag("editor-copy")) { Icon(Lucide.Copy, stringResource(R.string.editor_copy), tint = text) }
                IconButton(vm::togglePin) { Icon(if (s.pinned) Lucide.PinOff else Lucide.Pin, stringResource(if (s.pinned) R.string.action_unpin else R.string.action_pin), tint = if (s.pinned) scheme.primary else text) }
                IconButton(vm::toggleArchive) { Icon(if (s.archived) Lucide.ArchiveRestore else Lucide.Archive, stringResource(if (s.archived) R.string.action_unarchive else R.string.action_archive), tint = text) }
                Box {
                    IconButton({ menu = true }) { Icon(Lucide.EllipsisVertical, stringResource(R.string.action_more), tint = text) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (s.kind == NoteKind.Text) R.string.editor_to_list else R.string.editor_to_text)) },
                            onClick = { menu = false; vm.toggleKind() },
                        )
                        if (onMakeTasks != null) DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_make_tasks)) },
                            modifier = Modifier.testTag("editor-make-tasks"),
                            onClick = { menu = false; onMakeTasks(if (s.kind == NoteKind.Text) s.body else s.items.joinToString("\n") { it.text }) },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_trash)) }, onClick = { menu = false; vm.trashNote(); onBack() })
                    }
                }
            }
        }
        app.talkto.design.GlassEdge(Modifier.align(Alignment.TopCenter).offset { androidx.compose.ui.unit.IntOffset(0, topPx) })
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { bottomPx.toDp() }))
        // bottom bar
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().glass(glass, strength = 0.98f).onSizeChanged { bottomPx = it.height }) {
            HorizontalDivider(color = ruleColor())
            val reducedMotion = app.talkto.design.LocalReducedMotion.current
            val shift = with(density) { 12.dp.roundToPx() }
            androidx.compose.animation.AnimatedVisibility(
                (format || !body.selection.collapsed) && s.kind == NoteKind.Text,
                enter = androidx.compose.animation.fadeIn(tween(220)) + (if (reducedMotion) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.slideInVertically(tween(220)) { shift }),
                exit = androidx.compose.animation.fadeOut(tween(140)),
            ) { FormatBar(body, Modifier.testTag("format-bar")) }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton({ colours = true }) { Icon(Lucide.Palette, stringResource(R.string.action_colour), tint = text) }
                    DropdownMenu(colours, { colours = false }) { ColourPicker(selected = s.color, onPick = { colours = false; vm.setColor(it) }) }
                }
                if (s.kind == NoteKind.Text) IconButton({ format = !format }, Modifier.testTag("editor-format")) { Icon(Lucide.Type, stringResource(R.string.fmt_open), tint = if (format) scheme.primary else text) }
                IconButton({ refine = true }, Modifier.testTag("editor-refine")) { Icon(Lucide.Sparkles, stringResource(R.string.refine_open), tint = text) }
                if (onVoice != null && s.id != 0L) IconButton({ scope.launch { vm.flush(); onVoice(s.id) } }, Modifier.testTag("editor-voice"), enabled = !s.recording) { Icon(Lucide.Mic, stringResource(R.string.editor_continue_voice), tint = text) }
                IconButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Lucide.Image, stringResource(R.string.editor_add_image), tint = text) }
                Box {
                    IconButton({ labels = true }) { Icon(Lucide.Tag, stringResource(R.string.editor_labels), tint = text) }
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
        }
    } }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, style: androidx.compose.ui.text.TextStyle, text: androidx.compose.ui.graphics.Color, hintColor: androidx.compose.ui.graphics.Color, modifier: Modifier, tag: String, singleLine: Boolean = false, readOnly: Boolean = false) {
    Box(modifier.padding(vertical = 4.dp)) {
        if (value.isEmpty()) Text(hint, style = style, color = hintColor)
        BasicTextField(value, onChange, Modifier.fillMaxWidth().testTag(tag), textStyle = style.copy(color = text), cursorBrush = SolidColor(text), singleLine = singleLine, readOnly = readOnly)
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
        IconButton({ vm.removeItem(item.key) }) { Icon(Lucide.X, stringResource(R.string.editor_remove_item), Modifier.size(18.dp), tint = secondary) }
    }
}

/**
 * The tone lens: one button over one text. With the lens on the model's tone is painted over the words; off, the same words show without it.
 * Its test tag moves with the state: `editor-view-tones` while the lens is on, `editor-view-plain` while it is off.
 */
@Composable
private fun LensToggle(on: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(if (on) R.string.editor_lens_hide else R.string.editor_lens_show)
    val state = stringResource(if (on) R.string.editor_lens_on else R.string.editor_lens_off)
    val reduced = app.talkto.design.LocalReducedMotion.current
    IconButton(
        onToggle,
        Modifier.testTag(if (on) "editor-view-tones" else "editor-view-plain").semantics { stateDescription = state; selected = on },
    ) {
        androidx.compose.animation.Crossfade(on, animationSpec = if (reduced) snap() else tween(220), label = "lens") { v ->
            Icon(if (v) Lucide.AudioWaveform else Lucide.Type, label, Modifier.size(22.dp), tint = if (v) scheme.primary else scheme.onSurfaceVariant)
        }
    }
}
