package app.talkto.ui.editor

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

/** Colours for text and for the highlighter: mid tones that read on both the dark and the light page. */
internal val TextColours = listOf(Color(0xFFE5484D), Color(0xFFF76B15), Color(0xFF30A46C), Color(0xFF3E8FE8), Color(0xFF8E4EC6), Color(0xFF8B8D98))
internal val Highlights = listOf(Color(0xFFFFD43B), Color(0xFF7EE0A0), Color(0xFF7CC4FF), Color(0xFFFF9DC9), Color(0xFFFFB27A))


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
internal fun RichBody(state: RichTextState, hint: String, text: Color, hintColor: Color, modifier: Modifier = Modifier, readOnly: Boolean = false, spans: List<ToneSpan> = emptyList(), lens: Boolean = false) {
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
            BasicRichTextEditor(state, Modifier.fillMaxWidth().testTag("editor-body"), textStyle = style.copy(color = text), cursorBrush = SolidColor(text), readOnly = readOnly, onTextLayout = { layout = it })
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintTone(l: TextLayoutResult, spans: List<ToneSpan>, t: Float, textPx: Float) {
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintEmoji(l: TextLayoutResult, spans: List<ToneSpan>, t: Float, textPx: Float, measurer: androidx.compose.ui.text.TextMeasurer) {
    val len = l.layoutInput.text.length
    val size = textPx * 0.5f
    for (s in spans) {
        val start = s.start.coerceIn(0, len)
        if (start >= len || s.end <= s.start) continue
        val look = ToneStyle.of(s.tone) ?: continue
        val a = spanAlpha(t, start / len.coerceAtLeast(1).toFloat())
        val box = l.getBoundingBox(start)
        drawText(measurer, look.emoji, Offset(box.left - size * 0.35f, box.top - size * 0.45f), TextStyle(fontSize = (size / density).sp, color = Color.Black.copy(alpha = a)))
    }
}

/** A row of formatting buttons for the body: style, colour, highlight, headings, lists, clear, undo. */
@Composable
internal fun FormatBar(state: RichTextState, modifier: Modifier = Modifier) {
    val tint = MaterialTheme.colorScheme.onSurface
    val on = MaterialTheme.colorScheme.primary
    val cur = state.currentSpanStyle
    val bold = cur.fontWeight == FontWeight.Bold
    val italic = cur.fontStyle == FontStyle.Italic
    val under = cur.textDecoration?.contains(TextDecoration.Underline) == true
    val strike = cur.textDecoration?.contains(TextDecoration.LineThrough) == true
    var colours by remember { mutableStateOf(false) }
    var marks by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        FormatButton(Lucide.Bold, R.string.fmt_bold, bold, "fmt-bold") { state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) }
        FormatButton(Lucide.Italic, R.string.fmt_italic, italic, "fmt-italic") { state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic)) }
        FormatButton(Lucide.Underline, R.string.fmt_underline, under, "fmt-underline") { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline)) }
        FormatButton(Lucide.Strikethrough, R.string.fmt_strike, strike, "fmt-strike") { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) }
        Box {
            FormatButton(Lucide.Palette, R.string.fmt_colour, cur.color != Color.Unspecified, "fmt-colour") { colours = true }
            DropdownMenu(colours, { colours = false }) {
                Swatches(TextColours, none = stringResource(R.string.fmt_none), onNone = { colours = false; clearColour(state) }) { colours = false; state.addSpanStyle(SpanStyle(color = it)) }
            }
        }
        Box {
            FormatButton(Lucide.Highlighter, R.string.fmt_highlight, cur.background != Color.Unspecified, "fmt-highlight") { marks = true }
            DropdownMenu(marks, { marks = false }) {
                Swatches(Highlights, none = stringResource(R.string.fmt_none), onNone = { marks = false; clearHighlight(state) }) { marks = false; state.addSpanStyle(SpanStyle(background = it.copy(alpha = 0.55f))) }
            }
        }
        FormatButton(Lucide.Heading1, R.string.fmt_h1, state.currentParagraphStyle.let { false }, "fmt-h1") { state.setHeadingStyle(HeadingStyle.H1) }
        FormatButton(Lucide.Heading2, R.string.fmt_h2, false, "fmt-h2") { state.setHeadingStyle(HeadingStyle.H2) }
        FormatButton(Lucide.List, R.string.fmt_bullets, state.isUnorderedList, "fmt-bullets") { state.toggleUnorderedList() }
        FormatButton(Lucide.ListOrdered, R.string.fmt_numbers, state.isOrderedList, "fmt-numbers") { state.toggleOrderedList() }
        FormatButton(Lucide.RemoveFormatting, R.string.fmt_clear, false, "fmt-clear") { clearAll(state) }
        FormatButton(Lucide.Undo2, R.string.fmt_undo, false, "fmt-undo", enabled = state.history.canUndo) { state.history.undo() }
        FormatButton(Lucide.Redo2, R.string.fmt_redo, false, "fmt-redo", enabled = state.history.canRedo) { state.history.redo() }
    }
}

private fun clearColour(state: RichTextState) { val c = state.currentSpanStyle.color; if (c != Color.Unspecified) state.removeSpanStyle(SpanStyle(color = c)) }
private fun clearHighlight(state: RichTextState) { val b = state.currentSpanStyle.background; if (b != Color.Unspecified) state.removeSpanStyle(SpanStyle(background = b)) }
private fun clearAll(state: RichTextState) {
    clearColour(state); clearHighlight(state)
    val s = state.currentSpanStyle
    if (s.fontWeight == FontWeight.Bold) state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
    if (s.fontStyle == FontStyle.Italic) state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
    if (s.textDecoration?.contains(TextDecoration.Underline) == true) state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline))
    if (s.textDecoration?.contains(TextDecoration.LineThrough) == true) state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
    state.setHeadingStyle(HeadingStyle.Normal)
}

@Composable
private fun FormatButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, active: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(44.dp).testTag(tag), enabled = enabled) {
        Icon(icon, stringResource(label), Modifier.size(20.dp), tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f))
    }
}

@Composable
private fun Swatches(colours: List<Color>, none: String, onNone: () -> Unit, onPick: (Color) -> Unit) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        colours.forEachIndexed { i, c ->
            Box(Modifier.size(28.dp).background(c, CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable { onPick(c) }.testTag("swatch-$i"))
        }
        Text(none, Modifier.clickable(onClick = onNone).padding(8.dp), style = MaterialTheme.typography.labelLarge)
    }
}
