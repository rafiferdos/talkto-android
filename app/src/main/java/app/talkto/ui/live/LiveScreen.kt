package app.talkto.ui.live

import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Type
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import app.talkto.design.LocalReducedMotion
import app.talkto.model.ToneAnchor
import app.talkto.model.ToneSpan
import app.talkto.ui.editor.paintEmoji
import app.talkto.ui.editor.paintTone
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.GradientWaves
import app.talkto.design.TalktoOrb
import app.talkto.design.ToneSentences
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.LiveTranscript
import app.talkto.model.ModelCatalog
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.model.Rgb
import app.talkto.model.ToneColors
import app.talkto.model.ToneKind
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.speech.SpeechEngine
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LiveViewModel @Inject constructor(
    private val controller: VoiceController,
    private val settings: SettingsRepository,
    private val store: ModelStore,
    private val engine: SpeechEngine,
) : ViewModel() {
    val state = controller.state
    val live = controller.live
    val pending = controller.pendingCount
    val modelNote = controller.modelNote
    val ink = controller.ink
    val micLevel = controller.micLevel
    var textSp by mutableStateOf(settings.liveTextSp); private set
    val palette get() = OrbLook.paletteOf(settings.orbPalette)

    /** The demo engine writes toned sentences; a real model that does not sense tone (Tiny) gets a hint about it. */
    val sensesTone get() = controller.activeModel().let { m -> engine.isDemo(m) || ModelCatalog.find(m)?.tones != false }   // the model this recording uses (pinned when it started), not what Auto would pick now

    fun changeTextSp(v: Float) { textSp = v.coerceIn(28f, 64f); settings.liveTextSp = textSp }
    fun stop() = controller.stop()
    fun pause() = controller.pause()
    fun resume() = controller.resume()
    suspend fun beginEdit() = controller.beginEdit()
    fun edit(text: String) = controller.editHead(text)
    fun discard() = controller.discard()
    fun acknowledge() = controller.acknowledge()
}

/** The full-screen page you are taken to while speaking: waves behind, your words in big type, coloured by tone. */
@Composable
fun LiveScreen(onClose: () -> Unit, onOpenNote: (Long, Boolean) -> Unit, onModels: () -> Unit, vm: LiveViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val modelNote by vm.modelNote.collectAsStateWithLifecycle()
    val ink by vm.ink.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val copyScope = androidx.compose.runtime.rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        when (val s = state) {
            is VoiceState.Done -> { onOpenNote(s.noteId, s.appended); vm.acknowledge() }
            is VoiceState.Failed, VoiceState.NoModel, VoiceState.Idle -> onClose()   // the message is shown by the host on the screen behind
            else -> Unit
        }
    }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1500); copied = false } }
    LiveContent(
        state = state, live = live, textSp = vm.textSp, onTextSp = vm::changeTextSp, palette = vm.palette, showToneHint = !vm.sensesTone,
        copied = copied,
        onDone = vm::stop, onPause = vm::pause, onResume = vm::resume, onDiscard = vm::discard, onMinimize = onClose, onModels = onModels,
        onCopy = {
            copyScope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("talkto", live.noteText()))) }
            copied = true
        },
        pending = pending, onEditStart = vm::beginEdit, onEdit = { vm.edit(it) }, modelNote = modelNote, level = vm.micLevel, ink = ink.strokes,
    )
}

private val Ink = Color(0xFF0B0D12)
private val Paper = Color(0xFFF2F4F8)

@Composable
fun LiveContent(
    state: VoiceState,
    live: LiveTranscript,
    textSp: Float,
    onTextSp: (Float) -> Unit,
    palette: app.talkto.model.OrbPalette,
    showToneHint: Boolean,
    copied: Boolean = false,
    onDone: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
    onMinimize: () -> Unit,
    onModels: () -> Unit,
    onCopy: () -> Unit,
    /** Sentences still being heard: the pencil waits for 0. */
    pending: Int = 0,
    /** Asked when the pencil is pressed; true opens the editor. */
    onEditStart: suspend () -> Boolean = { true },
    /** The text as the user has it now; called on every change, so a stop or a close never loses an edit. */
    onEdit: (String) -> Unit = {},
    /** Set when the model is not the user's own pick (a language fallback, or the demo voice); shown under the timer. */
    modelNote: app.talkto.voice.VoiceController.ModelNote? = null,
    /** The microphone level, read while drawing. */
    level: () -> Float = { 0f },
    /** What was said and is not read yet, as pen strokes after the last word. */
    ink: List<app.talkto.model.InkStroke> = emptyList(),
) {
    val recording = state as? VoiceState.Recording
    val transcribing = state is VoiceState.Transcribing
    val paused = recording?.paused == true
    val newestTone = live.segments.lastOrNull()?.tone
    var confirmDiscard by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var hintShown by remember { mutableStateOf(false) }
    val field = remember { TextFieldState() }
    val editScope = androidx.compose.runtime.rememberCoroutineScope()
    val liveNow by androidx.compose.runtime.rememberUpdatedState(live)   // beginEdit may hear a failed sentence again: read the text after it, not the one the click started with
    val reduced = LocalReducedMotion.current
    LaunchedEffect(paused) { if (!paused) editing = false }   // stopped, discarded or resumed from elsewhere: the edit is already in the controller
    LaunchedEffect(editing) {
        if (editing) snapshotFlow { field.text.toString() }.collect { onEdit(it) }
    }
    LaunchedEffect(editing) { if (editing && !hintShown) { kotlinx.coroutines.delay(4000); hintShown = true } }   // the hint shows once
    val resumeNow = { if (editing) { onEdit(field.text.toString()); editing = false }; onResume() }
    var sizeNow by remember { mutableStateOf(textSp) }
    LaunchedEffect(textSp) { sizeNow = textSp }

    LightIconsOnDarkPage()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(live.segments.size) { if (live.segments.isNotEmpty()) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    BackHandler(onBack = onMinimize)

    val shade = remember { Brush.verticalGradient(0f to Ink.copy(alpha = 0.94f), 0.55f to Ink.copy(alpha = 0.84f), 1f to Ink.copy(alpha = 0.62f)) }
    // the waves cover the page and carry the shade themselves: one full-screen layer a frame, not three
    Box(Modifier.fillMaxSize().then(if (editing) Modifier.background(Ink) else Modifier).testTag("live-page")) {
        GradientWaves(level, Modifier.fillMaxSize().graphicsLayer { alpha = if (editing) 0.35f else 1f }, tint = ToneColors.rgb(newestTone), shade = shade)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onMinimize, Modifier.testTag("live-minimize")) { Icon(Lucide.ChevronDown, stringResource(R.string.live_minimize), tint = Paper) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        stringResource(when { transcribing -> R.string.voice_transcribing; editing -> R.string.live_editing; paused -> R.string.live_paused; else -> R.string.live_listening }),
                        color = Paper, style = MaterialTheme.typography.titleMedium,
                    )
                    val secs = recording?.seconds ?: 0
                    Text("%d:%02d".format(secs / 60, secs % 60), color = if (secs >= 570) Color(0xFFFFB454) else Paper.copy(alpha = 0.65f), style = MaterialTheme.typography.labelLarge)
                    app.talkto.ui.voice.VoiceModelChip(modelNote, Paper.copy(alpha = 0.65f))
                }
                AnimatedVisibility(
                    paused && !editing,
                    enter = if (reduced) EnterTransition.None else fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.92f), exit = if (reduced) ExitTransition.None else fadeOut(tween(100)),
                ) {
                    IconButton(
                        { editScope.launch { if (onEditStart()) { field.setTextAndPlaceCursorAtEnd(liveNow.noteText()); editing = true } } },
                        Modifier.testTag("live-edit"), enabled = pending == 0,
                    ) {
                        if (pending > 0) {
                            val wait = stringResource(R.string.live_pending)
                            CircularProgressIndicator(Modifier.size(16.dp).testTag("live-pending").semantics { contentDescription = wait }, color = Paper, strokeWidth = 2.dp)
                        } else Icon(Lucide.Pencil, stringResource(R.string.live_edit), tint = Paper)
                    }
                }
                if (editing) IconButton({ onEdit(field.text.toString()); editing = false }, Modifier.testTag("live-edit-done")) { Icon(Lucide.Check, stringResource(R.string.live_edit_done), tint = Paper) }
                IconButton({ sizeNow = nextSize(sizeNow); onTextSp(sizeNow) }, Modifier.testTag("live-size")) { Icon(Lucide.Type, stringResource(R.string.live_text_size), tint = Paper) }
                IconButton(onCopy, enabled = !live.isEmpty, modifier = Modifier.testTag("live-copy")) {
                    Icon(Lucide.Copy, stringResource(R.string.live_copy), tint = if (copied) ToneColors.rgb("Happy")!!.toColor() else Paper.copy(alpha = if (live.isEmpty) 0.35f else 1f))
                }
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().fadeEdges(24.dp).pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) { sizeNow = (sizeNow * zoom).coerceIn(28f, 64f); onTextSp(sizeNow) } }
                },
            ) {
                if (editing) {
                    EditField(field, remember(live.head, live.segments, editing) { live.tones() }, sizeNow, Modifier.fillMaxSize())
                } else if (live.isEmpty && live.partial.isEmpty() && ink.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.live_speak_hint), color = Paper.copy(alpha = 0.45f), fontSize = sizeNow.sp, lineHeight = (sizeNow * 1.2f).sp, fontWeight = FontWeight.Medium)
                        if (showToneHint) ToneHint(onModels)
                    }
                } else {
                    ToneSentences(live, sizeNow.sp, Paper, Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp).testTag("live-text"), fadeTop = false, ink = ink)
                }
            }

            if (editing && !hintShown) Text(stringResource(R.string.live_edit_hint), Modifier.fillMaxWidth().padding(horizontal = 24.dp), color = Paper.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                RoundButton(if (paused) Lucide.Play else Lucide.Pause, stringResource(if (paused) R.string.live_resume else R.string.live_pause), "live-pause", enabled = recording != null, onClick = if (paused) resumeNow else onPause)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val doneDesc = stringResource(if (editing) R.string.live_resume else R.string.live_done_desc)
                    Box(
                        Modifier.size(104.dp).clip(CircleShape).testTag(if (editing) "live-resume" else "live-done")
                            .semantics { contentDescription = doneDesc; role = Role.Button }
                            .clickable(enabled = recording != null, onClick = if (editing) resumeNow else onDone),
                    ) {
                        TalktoOrb(level, Modifier.fillMaxSize(), mode = when { transcribing -> OrbMode.Thinking; paused -> OrbMode.Idle; else -> OrbMode.Listening }, tone = newestTone, palette = palette, pulse = live.segments.size)
                    }
                    Text(stringResource(if (editing) R.string.live_resume else R.string.live_done), color = Paper.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                }
                RoundButton(Lucide.Trash2, stringResource(R.string.live_discard), "live-discard", enabled = recording != null) { confirmDiscard = true }
            }
        }
    }

    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text(stringResource(R.string.live_discard_q)) },
        text = { Text(stringResource(R.string.live_discard_text)) },
        confirmButton = { TextButton({ confirmDiscard = false; onDiscard() }, Modifier.testTag("live-discard-confirm")) { Text(stringResource(R.string.live_discard)) } },
        dismissButton = { TextButton({ confirmDiscard = false }) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

/** The finished text as an editable field, with each tone as an underlay (a caret on a solid block would lose its contrast). */
@Composable
private fun EditField(state: TextFieldState, spans: List<ToneSpan>, textSp: Float, modifier: Modifier) {
    var layout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { textSp.sp.toPx() }
    Box(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
        BasicTextField(
            state,
            Modifier.fillMaxWidth().focusRequester(focus).testTag("live-edit-field").drawWithContent {
                val l = layout?.invoke()
                if (l != null && spans.isNotEmpty()) paintTone(l, spans, 1f, px)
                drawContent()
                if (l != null && spans.isNotEmpty()) paintEmoji(l, spans, 1f, px, measurer)
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Paper, fontSize = textSp.sp, lineHeight = (textSp * 1.42f).sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(Paper),
            onTextLayout = { get -> layout = get },
        )
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick, Modifier.size(56.dp).testTag(tag), enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.10f), contentColor = Paper, disabledContainerColor = Color.White.copy(alpha = 0.05f), disabledContentColor = Paper.copy(alpha = 0.35f)),
    ) { Icon(icon, label) }
}

@Composable
private fun ToneHint(onModels: () -> Unit) {
    Surface(Modifier.padding(top = 20.dp), shape = MaterialTheme.shapes.medium, color = Color.White.copy(alpha = 0.10f)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.live_tone_hint), Modifier.weight(1f, fill = false).padding(vertical = 8.dp), color = Paper.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            TextButton(onModels) { Text(stringResource(R.string.live_tone_action), color = Color(0xFF8FD3FF)) }
        }
    }
}

/** The page is always dark: its status bar icons must be light whatever the app theme is. */
@Composable
private fun LightIconsOnDarkPage() {
    val view = LocalView.current
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        view.keepScreenOn = true
        onDispose { if (before != null) controller.isAppearanceLightStatusBars = before; view.keepScreenOn = false }
    }
}

/** Fades the top and bottom edge of a scrolling area to transparent, so text does not end in a hard line. */
private fun Modifier.fadeEdges(height: androidx.compose.ui.unit.Dp): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = height.toPx().coerceAtMost(size.height / 2)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - h, endY = size.height), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }

private fun nextSize(now: Float): Float = listOf(32f, 44f, 56f, 64f).firstOrNull { it > now + 1f } ?: 32f

private fun Rgb.toColor() = Color(r, g, b)
