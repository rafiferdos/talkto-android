package app.talkto.ui.live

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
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
import app.talkto.design.StrandsOrb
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
    engine: SpeechEngine,
) : ViewModel() {
    val state = controller.state
    val live = controller.live
    var textSp by mutableStateOf(settings.liveTextSp); private set
    val palette get() = OrbLook.paletteOf(settings.orbPalette)

    /** The demo engine writes toned sentences; a real model that does not sense tone (Tiny) gets a hint about it. */
    val sensesTone = engine is FakeSpeechEngine || ModelCatalog.find(store.selected)?.tones != false

    fun changeTextSp(v: Float) { textSp = v.coerceIn(28f, 64f); settings.liveTextSp = textSp }
    fun stop() = controller.stop()
    fun pause() = controller.pause()
    fun resume() = controller.resume()
    fun discard() = controller.discard()
    fun acknowledge() = controller.acknowledge()
}

/** The full-screen page you are taken to while speaking: waves behind, your words in big type, coloured by tone. */
@Composable
fun LiveScreen(onClose: () -> Unit, onOpenNote: (Long, Boolean) -> Unit, onModels: () -> Unit, vm: LiveViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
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
) {
    val recording = state as? VoiceState.Recording
    val transcribing = state is VoiceState.Transcribing
    val paused = recording?.paused == true
    val level = recording?.level ?: 0f
    val newestTone = live.segments.lastOrNull()?.tone
    var confirmDiscard by remember { mutableStateOf(false) }
    var sizeNow by remember { mutableStateOf(textSp) }
    LaunchedEffect(textSp) { sizeNow = textSp }

    LightIconsOnDarkPage()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(live.segments.size) { if (live.segments.isNotEmpty()) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    BackHandler(onBack = onMinimize)

    Box(Modifier.fillMaxSize().background(Ink).testTag("live-page")) {
        GradientWaves(if (paused) 0f else level, Modifier.fillMaxSize(), tint = ToneColors.rgb(newestTone))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Ink.copy(alpha = 0.86f), 0.55f to Ink.copy(alpha = 0.62f), 1f to Ink.copy(alpha = 0.05f))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onMinimize, Modifier.testTag("live-minimize")) { Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.live_minimize), tint = Paper) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        stringResource(when { transcribing -> R.string.voice_transcribing; paused -> R.string.live_paused; else -> R.string.live_listening }),
                        color = Paper, style = MaterialTheme.typography.titleMedium,
                    )
                    val secs = recording?.seconds ?: 0
                    Text("%d:%02d".format(secs / 60, secs % 60), color = if (secs >= 570) Color(0xFFFFB454) else Paper.copy(alpha = 0.65f), style = MaterialTheme.typography.labelLarge)
                }
                IconButton({ sizeNow = nextSize(sizeNow); onTextSp(sizeNow) }, Modifier.testTag("live-size")) { Icon(Icons.Filled.TextFields, stringResource(R.string.live_text_size), tint = Paper) }
                IconButton(onCopy, enabled = !live.isEmpty, modifier = Modifier.testTag("live-copy")) {
                    Icon(Icons.Filled.ContentCopy, stringResource(R.string.live_copy), tint = if (copied) ToneColors.rgb("Happy")!!.toColor() else Paper.copy(alpha = if (live.isEmpty) 0.35f else 1f))
                }
            }

            val scroll = rememberScrollState()
            val text = liveText(live)
            LaunchedEffect(text) { scroll.animateScrollTo(scroll.maxValue) }
            Box(
                Modifier.weight(1f).fillMaxWidth().fadeEdges(24.dp).pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) { sizeNow = (sizeNow * zoom).coerceIn(28f, 64f); onTextSp(sizeNow) } }
                },
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 8.dp)) {
                    if (text.isEmpty()) {
                        Text(stringResource(R.string.live_speak_hint), color = Paper.copy(alpha = 0.45f), fontSize = sizeNow.sp, lineHeight = (sizeNow * 1.2f).sp, fontWeight = FontWeight.Medium)
                    } else {
                        Text(text, Modifier.testTag("live-text"), color = Paper, fontSize = sizeNow.sp, lineHeight = (sizeNow * 1.22f).sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp)
                    }
                    if (showToneHint) ToneHint(onModels)
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                RoundButton(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, stringResource(if (paused) R.string.live_resume else R.string.live_pause), "live-pause", enabled = recording != null, onClick = if (paused) onResume else onPause)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val doneDesc = stringResource(R.string.live_done_desc)
                    Box(
                        Modifier.size(104.dp).clip(CircleShape).testTag("live-done")
                            .semantics { contentDescription = doneDesc; role = Role.Button }
                            .clickable(enabled = recording != null, onClick = onDone),
                    ) {
                        StrandsOrb(level, Modifier.fillMaxSize(), mode = when { transcribing -> OrbMode.Thinking; paused -> OrbMode.Idle; else -> OrbMode.Listening }, tone = newestTone, palette = palette, pulse = live.segments.size)
                    }
                    Text(stringResource(R.string.live_done), color = Paper.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                }
                RoundButton(Icons.Filled.DeleteOutline, stringResource(R.string.live_discard), "live-discard", enabled = recording != null) { confirmDiscard = true }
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

/** The sentences as one big paragraph: each word in the colour of its tone, emphasis in weight, the sentence still being spoken pale and italic. */
@Composable
private fun liveText(t: LiveTranscript): AnnotatedString {
    val committed = remember(t.segments) { committedText(t) }
    return remember(committed, t.partial) {
        if (t.partial.isBlank()) committed
        else buildAnnotatedString {
            append(committed)
            if (committed.isNotEmpty()) append(' ')
            withStyle(SpanStyle(color = Paper.copy(alpha = 0.55f), fontStyle = FontStyle.Italic)) { append(t.partial.trim()) }
        }
    }
}

internal fun committedText(t: LiveTranscript): AnnotatedString = buildAnnotatedString {
    t.segments.forEachIndexed { i, seg ->
        if (i > 0) append(' ')
        for (tok in AnnotatedTranscript.parse(seg.enrich).tokens) when (tok.kind) {
            ToneKind.Text -> {
                val tone = ToneColors.rgb(tok.emotion ?: tok.delivery)?.toColor()
                val weight = when (tok.emphasis) { 0 -> null; 1 -> FontWeight.SemiBold; 2 -> FontWeight.Bold; else -> FontWeight.ExtraBold }
                withStyle(SpanStyle(color = tone ?: Color.Unspecified, background = tone?.copy(alpha = 0.20f) ?: Color.Unspecified, fontWeight = weight)) { append(tok.text) }
            }
            ToneKind.Pause -> append(if (tok.text == "long") "  " else " ")
            ToneKind.Event -> Unit
        }
    }
}
