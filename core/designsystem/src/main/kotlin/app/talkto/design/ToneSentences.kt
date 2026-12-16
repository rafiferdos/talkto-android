package app.talkto.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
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
import androidx.compose.ui.unit.sp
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

/**
 * The words as one flowing paragraph. A sentence the model heard a tone in is highlighted where it sits: a rounded background in the
 * tone's colour behind just those words (one piece per line when it wraps) and the tone's emoji on its top-start corner. A new
 * sentence never starts a new line by itself, so the paragraph reads like speech. Tag: `tone-paragraph`; see [toneSpans].
 */
@Composable
fun ToneParagraph(spans: List<ToneSpan>, textSize: TextUnit, plain: Color, modifier: Modifier = Modifier, animate: Boolean = true) {
    val theme = LocalToneTheme.current
    val built = remember(spans, plain, theme) { build(spans, plain, theme) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = rememberTextMeasurer()
    val appear = remember { Animatable(1f) }
    val newest = built.marks.lastOrNull()?.spanIndex ?: -1
    val still = LocalReducedMotion.current || !animate
    LaunchedEffect(newest, still) {
        if (still) appear.snapTo(1f) else { appear.snapTo(0f); appear.animateTo(1f, tween(180)) }
    }
    val pad = textSize.value.dp * 0.3f   // room for the highlight's side padding and the emoji
    Box(modifier.padding(horizontal = pad).semantics { toneSpans = built.marks.map { it.tone } }) {
        Text(
            built.text,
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
                drawContent()
                if (l != null) {
                    // A badge on the highlight's top-start corner: mostly above the first line, never over its words.
                    val size = textSize.toPx() * 0.62f
                    for (m in built.marks) {
                        val line = l.getLineForOffset(m.start)
                        val top = l.getLineTop(line) + (l.getLineBottom(line) - l.getLineTop(line)) * 0.07f
                        val a = if (m.spanIndex == newest) appear.value else 1f
                        drawText(measurer, m.look.emoji, Offset(l.getBoundingBox(m.start).left - textSize.toPx() * 0.16f - size * 0.3f, top - size * 0.75f), TextStyle(fontSize = (size / density).sp, color = Color.Black.copy(alpha = a)))
                    }
                }
            },
            fontSize = textSize, lineHeight = textSize * 1.42f, fontWeight = FontWeight.Medium,
            onTextLayout = { layout = it },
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
) {
    val scroll = rememberScrollState()
    LaunchedEffect(live.segments.size, live.partial) { scroll.animateScrollTo(scroll.maxValue) }
    val spans = remember(live) { live.pieces().filter { it.text.isNotBlank() }.map { ToneSpan(it.text, it.tone) } + listOfNotNull(live.partial.takeIf { it.isNotEmpty() }?.let { ToneSpan(it, null, open = true) }) }
    val fade = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (fadeTop) drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.22f to Color.Black, 1f to Color.Black), blendMode = BlendMode.DstIn)
    }
    // Room above the first line for the emoji that sits on its corner.
    ToneParagraph(spans, textSize, plain, modifier.then(fade).verticalScroll(scroll).padding(top = textSize.value.dp * 0.5f))
}

/** The tone highlights of a saved note (see [ToneParagraph]), in spoken order, without scrolling of their own. */
@Composable
fun ToneRunList(runs: List<ToneRun>, textSize: TextUnit, plain: Color, modifier: Modifier = Modifier) {
    val spans = remember(runs) { runs.map { ToneSpan(it.text, it.tone) } }
    ToneParagraph(spans, textSize, plain, modifier.padding(top = textSize.value.dp * 0.5f), animate = false)
}
