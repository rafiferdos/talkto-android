package app.talkto.ui.editor

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.model.RichHtml
import com.composables.icons.lucide.Bold
import com.composables.icons.lucide.Heading1
import com.composables.icons.lucide.Heading2
import com.composables.icons.lucide.Highlighter
import com.composables.icons.lucide.Italic
import com.composables.icons.lucide.List
import com.composables.icons.lucide.ListOrdered
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Redo2
import com.composables.icons.lucide.RemoveFormatting
import com.composables.icons.lucide.Strikethrough
import com.composables.icons.lucide.Underline
import com.composables.icons.lucide.Undo2
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.model.HeadingStyle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import app.talkto.design.LocalReducedMotion
import app.talkto.model.ToneSpan
import app.talkto.model.ToneStyle
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import kotlinx.coroutines.flow.drop

/**
 * The state of the note body's rich editor, loaded from [html] (or the plain [body] when the note was never formatted). It is loaded again only when
 * [rev] changes (Refine or a text/list switch put new words in), and never writes back until the person changes something, so opening a note does not touch it.
 */
@Composable
internal fun rememberBodyState(loaded: Boolean, html: String?, body: String, rev: Int, onChange: (plain: String, html: String) -> Unit): RichTextState {
    val state = rememberRichTextState()
    var baseline by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(loaded, rev) {   // not the note id: a new note gets its id on the first save, and that must not reload what is being typed
        if (!loaded) return@LaunchedEffect
        state.setHtml(html ?: RichHtml.ofPlain(body))
        baseline = state.toHtml()
    }
    LaunchedEffect(state) {
        snapshotFlow { state.annotatedString }.drop(1).collect {   // no extra delay: the view model already waits 600 ms before saving, and a quick back press must not lose a change
            val now = state.toHtml()
            if (baseline != null && now != baseline) { baseline = now; onChange(state.annotatedString.text, now) }
        }
    }
    return state
}

/**
 * The editable body: a rich text field with a hint while empty. Its test tag is "editor-body". With [lens] the tone of each of [spans] is painted
 * over the text layout (a translucent underlay and an emoji at the span's start); the layer is only drawn, never written into the note's HTML.
 */
@Composable
internal fun RichBody(state: RichTextState, hint: String, text: Color, hintColor: Color, modifier: Modifier = Modifier, readOnly: Boolean = false, spans: List<ToneSpan> = emptyList(), lens: Boolean = false, focus: FocusRequester = remember { FocusRequester() }) {
    val style = MaterialTheme.typography.bodyLarge
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = rememberTextMeasurer()
    val reduced = LocalReducedMotion.current
    val wash = remember { Animatable(if (lens) 1f else 0f) }
    LaunchedEffect(lens, reduced) { if (reduced) wash.snapTo(if (lens) 1f else 0f) else wash.animateTo(if (lens) 1f else 0f, tween(WASH_MS, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
    val textPx = with(LocalDensity.current) { style.fontSize.toPx() }
    Box(modifier.padding(vertical = 4.dp)) {
        if (state.annotatedString.text.isEmpty()) Text(hint, style = style, color = hintColor)
        Box(
            Modifier.then(if (lens) Modifier.testTag("editor-tone-layer") else Modifier).drawWithContent {
                val l = layout
                val t = wash.value
                if (l != null && t > 0f && spans.isNotEmpty()) paintTone(l, spans, t, textPx)
                drawContent()
                if (l != null && t > 0f && spans.isNotEmpty()) paintEmoji(l, spans, t, textPx, measurer)
            },
        ) {
            BasicRichTextEditor(state, Modifier.fillMaxWidth().focusRequester(focus).testTag("editor-body"), textStyle = style.copy(color = text), cursorBrush = SolidColor(text), readOnly = readOnly, onTextLayout = { layout = it })
        }
    }
}

private const val WASH_MS = 220

/** How far one span's wash has got when the whole lens is at [t] (0 to 1): spans further along the text start a little later, so the colour sweeps across. */
private fun spanAlpha(t: Float, startFraction: Float): Float {
    val ms = t * WASH_MS
    val delay = 60f * startFraction
    return ((ms - delay) / (WASH_MS - 60f)).coerceIn(0f, 1f)
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.paintTone(l: TextLayoutResult, spans: List<ToneSpan>, t: Float, textPx: Float) {
    val len = l.layoutInput.text.length
    for (s in spans) {
        val start = s.start.coerceIn(0, len); val end = s.end.coerceIn(0, len)
        if (end <= start) continue
        val look = ToneStyle.of(s.tone) ?: continue
        val color = Color(look.bg.r, look.bg.g, look.bg.b).copy(alpha = ToneStyle.UNDERLAY_ALPHA * spanAlpha(t, start / len.coerceAtLeast(1).toFloat()))
        val first = l.getLineForOffset(start); val last = l.getLineForOffset(end - 1)
        for (line in first..last) {
            val left = if (line == first) l.getBoundingBox(start).left else l.getLineLeft(line)
            val right = if (line == last) l.getBoundingBox(end - 1).right else l.getLineRight(line)
            val top = l.getLineTop(line); val height = l.getLineBottom(line) - top
            drawRoundRect(color, Offset(minOf(left, right), top), Size(kotlin.math.abs(right - left), height), CornerRadius(minOf(textPx * 0.55f, height / 2f)))
        }
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.paintEmoji(l: TextLayoutResult, spans: List<ToneSpan>, t: Float, textPx: Float, measurer: androidx.compose.ui.text.TextMeasurer) {
    val len = l.layoutInput.text.length
    val size = textPx * 0.5f
    for (s in spans) {
        val start = s.start.coerceIn(0, len)
        if (start >= len || s.end <= s.start) continue
        val look = ToneStyle.of(s.tone) ?: continue
        val a = spanAlpha(t, start / len.coerceAtLeast(1).toFloat())
        val box = l.getBoundingBox(start)
        // alpha goes to the draw, not into the style: the measurer keeps the colour it first measured with, and an emoji first drawn mid-fade stayed faint
        drawText(measurer.measure(look.emoji, TextStyle(fontSize = (size / density).sp)), topLeft = Offset(box.left - size * 0.35f, box.top - size * 0.45f), alpha = a)
    }
}
