package app.talkto.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.talkto.model.InkStroke
import app.talkto.model.LiveTranscript
import app.talkto.model.Rgb
import app.talkto.model.ToneRun
import app.talkto.model.ToneStyle

private fun Rgb.toColor() = Color(r, g, b)

/** One stretch of the paragraph: [tone] null is plain; [open] is the sentence still being spoken (pale italic, no highlight). */
data class ToneSpan(val text: String, val tone: String?, val open: Boolean = false)

/** The tones that carry a highlight in a [ToneParagraph], in order, for accessibility and tests. */
val ToneSpansKey = SemanticsPropertyKey<List<String>>("ToneSpans")
var SemanticsPropertyReceiver.toneSpans by ToneSpansKey

private class Mark(val start: Int, val end: Int, val look: ToneStyle.Look, val tone: String, val spanIndex: Int)
private class Built(val text: AnnotatedString, val marks: List<Mark>)

/** An en space around highlights, so two neighbouring highlights do not touch; an ordinary space between plain words. */
private fun build(spans: List<ToneSpan>, plain: Color, theme: String): Built {
    val marks = ArrayList<Mark>()
    val text = buildAnnotatedString {
        spans.forEachIndexed { i, s ->
            val look = if (s.open) null else ToneStyle.of(s.tone, theme)
            if (i > 0) {
                val prev = spans[i - 1]
                append(if (look != null || (!prev.open && ToneStyle.of(prev.tone, theme) != null)) " " else " ")
            }
            val start = length
            when {
                look != null -> withStyle(SpanStyle(color = look.fg.toColor(), fontWeight = FontWeight.SemiBold)) { append(s.text) }
                s.open -> withStyle(SpanStyle(color = plain.copy(alpha = 0.55f), fontStyle = FontStyle.Italic)) { append(s.text) }
                else -> withStyle(SpanStyle(color = plain)) { append(s.text) }
            }
            if (look != null && s.text.isNotEmpty()) marks += Mark(start, length, look, s.tone!!, i)
        }
    }
    return Built(text, marks)
}

/** The letter shapes of quick handwriting: how far each one reaches above and below the middle, so that no two neighbours are alike. */
private val LETTERS = arrayOf(0.55f to 0.50f, 0.40f to 0.45f, 1.00f to 0.50f, 0.50f to 0.55f, 0.35f to 0.40f, 0.60f to 1.00f, 0.45f to 0.45f, 0.95f to 0.40f, 0.40f to 0.50f, 0.50f to 0.45f, 0.70f to 0.90f)

/** A letter's width as a share of the line's height. */
private const val LETTER = 0.2f

/** The loudness of a sound as a line of quick handwriting from left to right through [box]: louder is taller, [seed] picks the letters. */
private fun DrawScope.scribble(path: Path, points: FloatArray, n: Int, box: Rect, color: Color, width: Float, seed: Int = 0) {
    if (n < 1 || box.width <= 0f) return
    path.reset()
    val letters = maxOf(1, (box.width / (box.height * LETTER)).toInt()); val step = box.width / letters
    val y0 = box.center.y + box.height * 0.08f
    path.moveTo(box.left, y0)
    for (i in 0 until letters) {
        val loud = 0.25f + 0.75f * points[i * n / letters]
        val (up, down) = LETTERS[(i + seed * 3) % LETTERS.size]
        val x = box.left + step * i; val top = y0 - box.height * 0.42f * up * loud; val foot = y0 + box.height * 0.30f * down * loud
        // up with a slant to the right, a narrow turn, down past the line, and on to the next letter
        path.cubicTo(x + step * 0.35f, y0, x + step * 0.95f, top + box.height * 0.04f, x + step * 0.72f, top)
        path.cubicTo(x + step * 0.42f, top, x + step * 0.30f, foot, x + step * 0.62f, foot)
        path.cubicTo(x + step * 0.82f, foot, x + step * 0.90f, y0 + box.height * 0.02f, x + step, y0)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** One stroke in its place in the text. While the sound goes on it is drawn as it grows; afterwards it is a still picture. */
@Composable
private fun InkWord(stroke: InkStroke, color: Color) {
    val path = remember { Path() }
    val tick = if (stroke.closed) null else frameTick(gapMs = 28) {}
    Canvas(Modifier.fillMaxSize()) {
        tick?.longValue
        val n = stroke.size
        val w = if (stroke.closed) size.width else size.width * inkWidth(n).value / inkWidth(stroke.points.size).value
        scribble(path, stroke.points, n, Rect(0f, 0f, w, size.height), color, size.height * 0.055f, stroke.id)
    }
}

private fun inkWidth(steps: Int) = (0.5f + steps * 0.15f).em

/** What the newest words replace: they are uncovered from left to right over the ink that stood for them. */
private class Reveal(val from: Int, val to: Int, val points: FloatArray) { val wipe = Animatable(0f) }
private class Before { var text = ""; var ink = emptyList<InkStroke>() }

/** The boxes of [from] until [to], one per line. */
private fun TextLayoutResult.boxes(from: Int, to: Int): List<Rect> {
    if (to <= from || to > layoutInput.text.length) return emptyList()
    val first = getLineForOffset(from); val last = getLineForOffset(to - 1)
    return (first..last).map { l ->
        val left = if (l == first) getBoundingBox(from).left else getLineLeft(l)
        // the space that ends a wrapped line stands right of the line's end: a box that starts there is empty, never narrower than nothing
        Rect(left, getLineTop(l), maxOf(left, if (l == last) getBoundingBox(to - 1).right else getLineRight(l)), getLineBottom(l))
    }
}

/**
 * The words as one flowing paragraph. A sentence the model heard a tone in is highlighted where it sits: a rounded background in the
 * tone's colour behind just those words (one piece per line when it wraps) and the tone's emoji on its top-start corner. A new
 * sentence never starts a new line by itself, so the paragraph reads like speech. Tag: `tone-paragraph`; see [toneSpans].
 * [ink] is what was said and not read yet: strokes after the last word, which the words then replace where they stand.
 */
@Composable
fun ToneParagraph(spans: List<ToneSpan>, textSize: TextUnit, plain: Color, modifier: Modifier = Modifier, animate: Boolean = true, ink: List<InkStroke> = emptyList()) {
    val theme = LocalToneTheme.current
    val built = remember(spans, plain, theme) { build(spans, plain, theme) }
    val words = built.text.length
    val shown = if (ink.isEmpty()) built.text else buildAnnotatedString { append(built.text); for (s in ink) { if (length > 0) append(" "); appendInlineContent("ink${s.id}", " ") } }
    val pieces = ink.associate { s -> "ink${s.id}" to InlineTextContent(Placeholder(inkWidth(if (s.closed) s.size else s.points.size), 1.1.em, PlaceholderVerticalAlign.TextCenter)) { InkWord(s, plain.copy(alpha = 0.72f)) } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = rememberTextMeasurer()
    val appear = remember { Animatable(1f) }
    val newest = built.marks.lastOrNull()?.spanIndex ?: -1
    val still = LocalReducedMotion.current || !animate
    LaunchedEffect(newest, still) {
        if (still) appear.snapTo(1f) else { appear.snapTo(0f); appear.animateTo(1f, tween(180)) }
    }
    // Words that came for strokes on screen are written over them. Decided while composing, so the words are never seen before their ink is.
    val before = remember { Before() }
    val reveal = remember { mutableStateOf<Reveal?>(null) }
    val pen = remember { Path() }; val hidden = remember { Path() }
    remember(built.text.text, ink) {
        val now = built.text.text
        val gone = before.ink.filter { s -> s.closed && ink.none { it.id == s.id } }
        val same = now.commonPrefixWith(before.text, ignoreCase = true).length
        if (now != before.text) reveal.value = if (still || gone.isEmpty() || now.length <= same) null else Reveal(same, now.length, gone.flatMap { s -> s.points.take(s.size) }.toFloatArray())
        before.text = now; before.ink = ink
    }
    LaunchedEffect(reveal.value) { reveal.value?.let { it.wipe.animateTo(1f, tween(320)); if (reveal.value === it) reveal.value = null } }
    val pad = textSize.value.dp * 0.3f   // room for the highlight's side padding and the emoji
    Box(modifier.padding(horizontal = pad).semantics { toneSpans = built.marks.map { it.tone } }) {
        Text(
            shown,
            Modifier.testTag("tone-paragraph").drawWithContent {
                val l = layout
                if (l != null) {
                    val ph = textSize.toPx() * 0.16f
                    for (m in built.marks) {
                        val color = m.look.bg.toColor().let { if (m.spanIndex == newest) it.copy(alpha = appear.value) else it }
                        val first = l.getLineForOffset(m.start)
                        val last = l.getLineForOffset(m.end - 1)
                        for (line in first..last) {
                            val left = if (line == first) l.getBoundingBox(m.start).left else l.getLineLeft(line)
                            val right = if (line == last) l.getBoundingBox(m.end - 1).right else l.getLineRight(line)
                            val top = l.getLineTop(line); val height = l.getLineBottom(line) - top
                            val inset = height * 0.07f
                            drawRoundRect(color, Offset(left - ph, top + inset), Size(right - left + 2 * ph, height - 2 * inset), CornerRadius(height * 0.3f))
                        }
                    }
                }
                val covered = reveal.value?.takeIf { it.to <= words }?.let { r -> l?.boxes(r.from, r.to)?.let { r to it } }
                if (covered == null) drawContent() else {
                    val (r, boxes) = covered
                    var open = boxes.sumOf { it.width.toDouble() }.toFloat() * r.wipe.value
                    hidden.reset()
                    val rest = boxes.map { b -> val x = b.left + open.coerceIn(0f, b.width); open -= b.width; Rect(x, b.top, maxOf(x, b.right), b.bottom) }
                    for (b in rest) hidden.addRect(b)
                    clipPath(hidden, ClipOp.Difference) { this@drawWithContent.drawContent() }
                    boxes.forEachIndexed { i, b -> clipRect(rest[i].left, b.top, b.right, b.bottom) { scribble(pen, r.points, r.points.size, b, plain.copy(alpha = 0.72f), textSize.toPx() * 0.06f) } }
                }
                if (l != null) {
                    // A badge on the highlight's top-start corner: mostly above the first line, never over its words.
                    val size = textSize.toPx() * 0.62f
                    for (m in built.marks) {
                        val line = l.getLineForOffset(m.start)
                        val top = l.getLineTop(line) + (l.getLineBottom(line) - l.getLineTop(line)) * 0.07f
                        val a = if (m.spanIndex == newest) appear.value else 1f
                        drawText(measurer.measure(m.look.emoji, TextStyle(fontSize = (size / density).sp)), topLeft = Offset(l.getBoundingBox(m.start).left - textSize.toPx() * 0.16f - size * 0.3f, top - size * 0.75f), alpha = a)   // alpha in the draw: the measurer keeps the colour it first measured with
                    }
                }
            },
            fontSize = textSize, lineHeight = textSize * 1.42f, fontWeight = FontWeight.Medium,
            onTextLayout = { layout = it }, inlineContent = pieces,
        )
    }
}

/**
 * The live transcript as one paragraph, scrolled to the newest. The sentence still being spoken ends it, pale and italic.
 * Older lines fade under the top edge when [fadeTop] is on.
 */
@Composable
fun ToneSentences(
    live: LiveTranscript,
    textSize: TextUnit,
    plain: Color,
    modifier: Modifier = Modifier,
    fadeTop: Boolean = true,
    ink: List<InkStroke> = emptyList(),
) {
    val scroll = rememberScrollState()
    LaunchedEffect(live.segments.size, live.partial, ink.size) { scroll.animateScrollTo(scroll.maxValue) }
    val spans = remember(live) { live.pieces().filter { it.text.isNotBlank() }.map { ToneSpan(it.text, it.tone) } + listOfNotNull(live.partial.takeIf { it.isNotEmpty() }?.let { ToneSpan(it, null, open = true) }) }
    val fade = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (fadeTop) drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.22f to Color.Black, 1f to Color.Black), blendMode = BlendMode.DstIn)
    }
    // Room above the first line for the emoji that sits on its corner.
    ToneParagraph(spans, textSize, plain, modifier.then(fade).verticalScroll(scroll).padding(top = textSize.value.dp * 0.5f), ink = ink)
}

/** The tone highlights of a saved note (see [ToneParagraph]), in spoken order, without scrolling of their own. */
@Composable
fun ToneRunList(runs: List<ToneRun>, textSize: TextUnit, plain: Color, modifier: Modifier = Modifier) {
    val spans = remember(runs) { runs.map { ToneSpan(it.text, it.tone) } }
    ToneParagraph(spans, textSize, plain, modifier.padding(top = textSize.value.dp * 0.5f), animate = false)
}
