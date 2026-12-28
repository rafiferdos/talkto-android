package app.talkto.rn

import android.content.Context
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.GradientWaves
import app.talkto.model.ToneColors
import app.talkto.design.ToneSentences
import app.talkto.model.ModelCatalog
import app.talkto.model.ToneSpan
import app.talkto.ui.editor.paintEmoji
import app.talkto.ui.editor.paintTone
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher

private val Paper = Color(0xFFF2F4F8)
private val Night = Color(0xFF0B0D12)

/** The waves behind the words. A view, not a shader in JavaScript: it is the same picture, and it reads the microphone where it draws. */
class WavesView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    // a property, not a local of init: the Compose compiler cannot lift a lambda that captures such a local
    private val voice = deps().voice()

    init {
        val shade = Brush.verticalGradient(0f to Night.copy(alpha = 0.94f), 0.55f to Night.copy(alpha = 0.84f), 1f to Night.copy(alpha = 0.62f))
        show {
            Dressed(dark = true) {
                val live by voice.live.collectAsStateWithLifecycle()
                GradientWaves({ voice.micLevel() }, Modifier.fillMaxSize(), tint = ToneColors.rgb(live.segments.lastOrNull()?.tone), shade = shade)
            }
        }
    }
}

/** The words being spoken, for the recording page. It reads the controller itself, so a word is on screen without a detour through JavaScript. */
class LiveWordsView(context: Context, appContext: AppContext) : ComposePart(context, appContext) {
    private var words by mutableFloatStateOf(38f)
    var editing by mutableStateOf(false)
    val onSize by EventDispatcher()
    val onModels by EventDispatcher()

    /** A new size from the page; a pinch changes it here first. */
    fun textSize(sp: Float) { words = sp }

    init {
        val deps = deps(); val voice = deps.voice(); val engine = deps.engine()
        show {
            Dressed(dark = true) {   // this page is dark in every theme
                val live by voice.live.collectAsStateWithLifecycle(); val ink by voice.ink.collectAsStateWithLifecycle()
                // the model this recording uses (pinned when it started), not what Auto would pick now
                val sensesTone = remember(live.segments.size) { voice.activeModel().let { m -> engine.isDemo(m) || ModelCatalog.find(m)?.tones != false } }
                Box(
                    Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.fadeEdges(24.dp).pointerInput(Unit) {
                        detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) { words = (words * zoom).coerceIn(28f, 64f); onSize(mapOf("size" to words)) } }
                    },
                ) {
                    if (editing) {
                        val field = remember { TextFieldState().apply { setTextAndPlaceCursorAtEnd(voice.live.value.noteText()) } }
                        LaunchedEffect(Unit) { snapshotFlow { field.text.toString() }.collect { voice.editHead(it) } }
                        EditField(field, remember(live.head, live.segments) { live.tones() }, words, Modifier.fillMaxSize())
                    } else if (live.isEmpty && live.partial.isEmpty() && ink.strokes.isEmpty()) {
                        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
                            Text(stringResource(R.string.live_speak_hint), color = Paper.copy(alpha = 0.45f), fontSize = words.sp, lineHeight = (words * 1.2f).sp, fontWeight = FontWeight.Medium)
                            if (!sensesTone) ToneHint { onModels(emptyMap<String, Any>()) }
                        }
                    } else {
                        ToneSentences(live, words.sp, Paper, Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp).testTag("live-text"), fadeTop = false, ink = ink.strokes)
                    }
                }
            }
        }
    }
}

/** The finished text as an editable field, with each tone as an underlay (a caret on a solid block would lose its contrast). */
@Composable
internal fun EditField(state: TextFieldState, spans: List<ToneSpan>, textSp: Float, modifier: Modifier) {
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
internal fun ToneHint(onModels: () -> Unit) {
    Surface(Modifier.padding(top = 20.dp), shape = MaterialTheme.shapes.medium, color = Color.White.copy(alpha = 0.10f)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.live_tone_hint), Modifier.weight(1f, fill = false).padding(vertical = 8.dp), color = Paper.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            TextButton(onModels) { Text(stringResource(R.string.live_tone_action), color = Color(0xFF8FD3FF)) }
        }
    }
}

/** Fades the top and bottom edge of a scrolling area to transparent, so text does not end in a hard line. */
internal fun Modifier.fadeEdges(height: androidx.compose.ui.unit.Dp): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = height.toPx().coerceAtMost(size.height / 2)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - h, endY = size.height), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }
