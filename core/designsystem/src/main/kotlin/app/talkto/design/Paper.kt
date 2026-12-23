package app.talkto.design

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.FontStyle
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The pen: Caveat for Latin, and Atma, which has real Bangla letters, for what Caveat lacks (both OFL). One typeface, so a mixed heading is one line of writing. */
private var pen: FontFamily? = null
private fun penOf(context: Context): FontFamily = pen ?: run {
    fun font(id: Int, wght: Int) = android.graphics.fonts.Font.Builder(context.resources, id).setWeight(wght).also { if (id == R.font.caveat) it.setFontVariationSettings("'wght' $wght") }.build()
    val caveat = android.graphics.fonts.FontFamily.Builder(font(R.font.caveat, 700)).build()
    val atma = android.graphics.fonts.FontFamily.Builder(font(R.font.atma_semibold, 600)).build()
    FontFamily(Typeface.CustomFallbackBuilder(caveat).addCustomFallback(atma).setSystemFallback("cursive").setStyle(FontStyle(700, FontStyle.FONT_SLANT_UPRIGHT)).build())
}.also { pen = it }

/** A sheet of ruled paper. Everything on it is a whole number of lines high ([ruled], [wholeLines]), so the rules can be drawn once behind a whole list. */
@Immutable
data class Paper(/** Between two rules, in pixels; it grows with the font size. */ val line: Int, val sheet: Color, val desk: Color, val rule: Color, val margin: Color, val ring: Color)

/** Where the margin line stands, and where the words begin. */
val PaperMargin: Dp = 58.dp
val PaperText: Dp = 68.dp

@Composable
fun rememberPaper(): Paper {
    val s = MaterialTheme.colorScheme; val dark = LocalIsDark.current
    val line = with(LocalDensity.current) { 29.sp.toPx().roundToInt() }
    return remember(s, dark, line) {
        Paper(line, if (dark) s.surfaceContainerLow else s.surfaceContainerLowest, if (dark) s.surfaceContainerLowest else s.surfaceDim, if (dark) s.outlineVariant.copy(alpha = 0.8f) else s.outlineVariant,
            // the one line of a notepad that has always been red
            Color(0xFFE5484D).copy(alpha = if (dark) 0.42f else 0.45f), s.outline)
    }
}

/** [style] with its lines as far apart as the rules, or [every] rules. */
@Composable
fun Paper.printed(style: TextStyle, every: Int = 1): TextStyle = style.copy(
    // in em, not sp: with large text Android scales sp unevenly and a height in sp would no longer be the distance of the rules. A hair less, or rounding up makes every line a pixel too high.
    lineHeight = with(LocalDensity.current) { ((line * every - 0.02f) / style.fontSize.toPx()).em },
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None), platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/** Titles and headings: written by hand. */
@Composable
fun Paper.written(size: TextUnit, every: Int = 1): TextStyle {
    val context = LocalContext.current
    return printed(TextStyle(fontFamily = remember { penOf(context) }, fontWeight = FontWeight.Bold, fontSize = size, color = MaterialTheme.colorScheme.onSurface), every)
}

/**
 * Puts a text on the rules: its first line stands on the first rule it fits above, whatever its font or size, and it takes whole lines, ending on the rule under its
 * last line. [more] keeps that many lines free above it; a script that stands taller (Bangla by hand) uses them, so its title stays level with its time in the margin.
 */
fun Modifier.ruled(paper: Paper, more: Int = 0): Modifier = layout { m, c ->
    val p = m.measure(c.copy(minHeight = 0))
    val first = p[FirstBaseline]
    if (first == AlignmentLine.Unspecified) return@layout whole(p, paper, c.maxHeight)
    val lift = (paper.line * LIFT).roundToInt()
    val rule = ceil((first + lift) / paper.line.toDouble()).toInt().coerceAtLeast(1 + more)
    val y = rule * paper.line - lift - first
    val height = ceil((y + p[LastBaseline] + lift - 1).toDouble() / paper.line).toInt() * paper.line
    layout(p.width, height, mapOf(FirstBaseline to y + first, LastBaseline to y + p[LastBaseline])) { p.placeRelative(0, y) }
}
/** Words stand a hair above the rule, as a pen writes. */
private const val LIFT = 0.10f

/** Rounds the height of something that is not a line of text (a button, a card) up to whole lines and centres it there. */
fun Modifier.wholeLines(paper: Paper): Modifier = layout { m, c -> whole(m.measure(c.copy(minHeight = 0)), paper, c.maxHeight) }
private fun androidx.compose.ui.layout.MeasureScope.whole(p: androidx.compose.ui.layout.Placeable, paper: Paper, most: Int): androidx.compose.ui.layout.MeasureResult {
    val h = ceil(p.height / paper.line.toDouble()).toInt() * paper.line
    return layout(p.width, h.coerceAtMost(maxOf(most, p.height))) { p.placeRelative(0, (h - p.height) / 2) }
}

fun Modifier.lines(paper: Paper, n: Int): Modifier = layout { m, c -> val h = paper.line * n; val p = m.measure(c.copy(minHeight = h, maxHeight = h)); layout(p.width, h) { p.placeRelative(0, 0) } }

/** The sheet behind a list whose items are all whole lines high: the rules move with the words. The first item is the [Binding]. */
fun Modifier.notepad(list: LazyListState, paper: Paper, margin: Boolean = true): Modifier = drawBehind {
    val info = list.layoutInfo; val first = info.visibleItemsInfo.firstOrNull()
    val y = ((first?.offset ?: 0) - info.viewportStartOffset).toFloat()
    val head = first != null && first.index == 0
    val top = if (head) y + paper.line * SHEET_TOP else 0f
    if (head) {
        drawRect(paper.desk, size = Size(size.width, (top + 24.dp.toPx()).coerceAtLeast(0f)))
        val r = CornerRadius(14.dp.toPx())
        drawPath(Path().apply { addRoundRect(RoundRect(Rect(0f, top, size.width, size.height + r.y), topLeft = r, topRight = r)) }, paper.sheet)
    } else drawRect(paper.sheet)
    var rule = if (head) y + first!!.size else y % paper.line
    val hair = 1.dp.toPx()
    while (rule < size.height) { drawLine(paper.rule, Offset(0f, rule), Offset(size.width, rule), hair); rule += paper.line }
    if (margin) PaperMargin.toPx().let { drawLine(paper.margin, Offset(it, top), Offset(it, size.height), hair * 1.2f) }
}
private const val SHEET_TOP = 0.55f

/** The top of the pad: a row of holes in the sheet, and the wire that holds it going over the edge. */
@Composable
fun Binding(paper: Paper, modifier: Modifier = Modifier) {
    val shine = paper.sheet
    Canvas(modifier.fillMaxWidth().lines(paper, 2)) {
        val top = paper.line * SHEET_TOP; val gap = 30.dp.toPx(); val n = ((size.width - gap / 2) / gap).toInt(); val from = (size.width - (n - 1) * gap) / 2
        val hole = top + 13.dp.toPx(); val r = 4.6.dp.toPx(); val wire = 2.6.dp.toPx()
        for (i in 0 until n) {
            val x = from + i * gap
            drawCircle(paper.desk, r, Offset(x, hole)); drawCircle(paper.ring.copy(alpha = 0.35f), r, Offset(x, hole), style = Stroke(1.dp.toPx() * 0.7f))
            for (d in listOf(-1.7f, 1.7f)) {
                val a = Offset(x + d.dp.toPx(), hole); val b = Offset(x + d.dp.toPx(), top - 9.dp.toPx())
                drawLine(paper.ring, a, b, wire, StrokeCap.Round)
                drawLine(shine.copy(alpha = 0.45f), a.copy(x = a.x - wire * 0.18f), b.copy(x = b.x - wire * 0.18f), wire * 0.3f, StrokeCap.Round)
            }
        }
    }
}

/** A highlighter's stroke behind the words of [t]: one per line, slanted at the ends, never quite straight, and a little lower than the letters. */
fun DrawScope.highlight(t: TextLayoutResult, ink: Color, path: Path) {
    for (i in 0 until t.lineCount) {
        val l = t.getLineLeft(i) - 4.dp.toPx(); val r = t.getLineRight(i) + 5.dp.toPx(); if (r - l < 12.dp.toPx()) continue
        val base = t.getLineBaseline(i); val top = base - t.layoutInput.style.fontSize.toPx() * 0.92f; val low = base + t.layoutInput.style.fontSize.toPx() * 0.24f
        val s = 3.dp.toPx(); val wob = 1.2.dp.toPx() * if (i % 2 == 0) 1 else -1
        path.reset()
        path.moveTo(l + s, top + wob); path.quadraticTo((l + r) / 2, top - wob, r + s * 0.6f, top + wob * 0.5f)
        path.lineTo(r - s * 0.5f, low - wob * 0.4f); path.quadraticTo((l + r) / 2, low + wob, l - s * 0.4f, low); path.close()
        drawPath(path, ink)
    }
}

/** A quick line of a pen under a heading, [width] wide. */
fun DrawScope.swash(color: Color, x: Float, y: Float, width: Float, path: Path) {
    path.reset(); path.moveTo(x, y + 1.dp.toPx()); path.cubicTo(x + width * 0.3f, y - 2.5.dp.toPx(), x + width * 0.7f, y + 2.dp.toPx(), x + width, y - 1.dp.toPx())
    drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}

/** A quick line of the pen under each of [places] in the words of [t]: how a search marks what it found. The highlighter is not used: its colours say what kind of line it is. */
fun DrawScope.penUnder(t: TextLayoutResult, places: List<IntRange>, ink: Color, path: Path) {
    val end = t.getLineEnd(t.lineCount - 1, visibleEnd = true)
    for (p in places) for (i in 0 until t.lineCount) {
        val a = maxOf(p.first, t.getLineStart(i)); val b = minOf(p.last + 1, t.getLineEnd(i, visibleEnd = true), end); if (a >= b) continue
        val l = t.getHorizontalPosition(a, true); val r = t.getHorizontalPosition(b, true); val y = t.getLineBaseline(i) + 3.5.dp.toPx()
        path.reset(); path.moveTo(minOf(l, r) - 1.dp.toPx(), y + 0.8.dp.toPx()); path.quadraticTo((l + r) / 2, y - 1.2.dp.toPx(), maxOf(l, r) + 2.dp.toPx(), y)
        drawPath(path, ink, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** A text on the paper with the pen under the [places] a search found in it. */
@Composable
fun FoundText(text: String, places: List<IntRange>, modifier: Modifier, style: TextStyle, color: Color = Color.Unspecified, maxLines: Int = Int.MAX_VALUE) {
    var t by remember { mutableStateOf<TextLayoutResult?>(null) }; val path = remember { Path() }; val ink = MaterialTheme.colorScheme.onSurface
    Text(text, if (places.isEmpty()) modifier else modifier.drawBehind { t?.takeIf { it.layoutInput.text.text == text }?.let { penUnder(it, places, ink, path) } }, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { if (places.isNotEmpty()) t = it })
}

/**
 * Searching on the paper: two lines of the sheet, a magnifier drawn in the margin, the words standing on the rule, which gets darker while you write, and a cross drawn
 * with the pen. [note] (how many were found) stands before the cross. The field owns its words.
 */
@Composable
fun PaperSearch(paper: Paper, query: String, onQuery: (String) -> Unit, hint: String, clear: String, tag: String, modifier: Modifier = Modifier, note: String? = null, focused: Boolean = false) {
    val scheme = MaterialTheme.colorScheme; val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf(query) }; var here by remember { mutableStateOf(false) }
    fun write(t: String) { text = t; onQuery(t) }
    LaunchedEffect(Unit) { if (focused) focus.requestFocus() }
    val rule by animateColorAsState(if (here || text.isNotEmpty()) scheme.onSurface else paper.rule, Motion.fade(), label = "rule")
    val style = paper.printed(MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp))
    Row(
        modifier.fillMaxWidth().lines(paper, 2).drawBehind { val w = 1.6.dp.toPx(); drawLine(rule, Offset(PaperText.toPx(), size.height), Offset(size.width - 20.dp.toPx(), size.height), w, StrokeCap.Round) }
            .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } },
    ) {
        Canvas(Modifier.width(PaperText).fillMaxHeight()) {
            val c = Offset(PaperMargin.toPx() - 25.dp.toPx(), size.height - 17.dp.toPx()); val r = 7.5.dp.toPx(); val s = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            // a circle closed a little past its start, as a hand draws one, and the handle
            drawPath(Path().apply { arcTo(Rect(c, r), -60f, 350f, true); quadraticTo(c.x + r * 0.3f, c.y - r * 1.15f, c.x + r * 0.75f, c.y - r * 0.8f) }, scheme.onSurfaceVariant, style = s)
            drawLine(scheme.onSurfaceVariant, Offset(c.x + r * 0.72f, c.y + r * 0.78f), Offset(c.x + r * 1.7f, c.y + r * 1.75f), 2.6.dp.toPx(), StrokeCap.Round)
        }
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text(hint, Modifier.ruled(paper, more = 1), style = style, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                text, ::write, Modifier.fillMaxWidth().ruled(paper, more = 1).focusRequester(focus).onFocusChanged { here = it.isFocused }.testTag(tag),
                singleLine = true, textStyle = style.copy(color = scheme.onSurface), cursorBrush = SolidColor(scheme.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (note != null && text.isNotBlank()) Text(note, Modifier.padding(start = 8.dp).ruled(paper, more = 1).testTag("$tag-count"), style = paper.printed(MaterialTheme.typography.bodySmall), color = scheme.onSurfaceVariant, maxLines = 1)
        if (text.isNotEmpty()) Canvas(Modifier.width(56.dp).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { write("") }.semantics { contentDescription = clear }) {
            val c = Offset(size.width - 34.dp.toPx(), size.height - 15.dp.toPx()); val a = 6.dp.toPx(); val w = 2.2.dp.toPx()
            drawPath(Path().apply { moveTo(c.x - a, c.y - a * 0.9f); quadraticTo(c.x + a * 0.2f, c.y - a * 0.1f, c.x + a, c.y + a) }, scheme.onSurface, style = Stroke(w, cap = StrokeCap.Round))
            drawPath(Path().apply { moveTo(c.x + a * 0.9f, c.y - a); quadraticTo(c.x, c.y + a * 0.2f, c.x - a, c.y + a * 0.9f) }, scheme.onSurface, style = Stroke(w, cap = StrokeCap.Round))
        } else Spacer(Modifier.width(20.dp))
    }
}

/** A box ticked by hand, or still open. */
@Composable
fun PenBox(done: Boolean, color: Color, tick: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.width; val s = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
    drawPath(Path().apply { moveTo(w * 0.10f, w * 0.17f); lineTo(w * 0.86f, w * 0.12f); lineTo(w * 0.90f, w * 0.88f); lineTo(w * 0.14f, w * 0.90f); lineTo(w * 0.09f, w * 0.13f) }, color, style = s)
    if (done) drawPath(Path().apply { moveTo(w * 0.24f, w * 0.48f); lineTo(w * 0.46f, w * 0.74f); quadraticTo(w * 0.66f, w * 0.26f, w * 1.06f, -w * 0.04f) }, tick, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
}
