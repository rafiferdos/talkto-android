package app.talkto.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.design.LocalOrbPalette
import app.talkto.design.LocalReducedMotion
import app.talkto.design.Paper
import app.talkto.design.TalktoOrb
import app.talkto.design.rememberPaper
import kotlin.math.asin
import kotlin.math.sqrt

private val ORB = 80.dp
/** How far the orb is still behind the edge, like a sun that has just come up. */
private val SUNK = 16.dp
/** How far the curve has dropped at both sides of the screen, whatever the screen's width. */
private const val DROP = 40f
private val THING = 42.dp
private val AIR = 34.dp

/**
 * The bottom of Home: the edge of a planet with the orb coming up behind it. Its light runs along the edge. On the edge stand the things you can start: the Notetaker's
 * pad, the slip with today's tasks and, apart at the far right, a blank sheet for a typed note. The ground is solid, so no text ever shows through.
 * [away] (0 to 1) lets it set below the screen; it is read only while drawing.
 */
@Composable
internal fun Horizon(onVoice: (() -> Unit)?, onNew: () -> Unit, onTasks: () -> Unit, onMeetings: () -> Unit, today: Int, away: () -> Float, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme; val dark = LocalIsDark.current; val density = LocalDensity.current
    val paper = rememberPaper()
    val inset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val label = with(density) { 16.sp.toDp() }
    val palette = LocalOrbPalette.current
    val light = remember(palette) { listOf(palette.a, palette.b, palette.c).map { Color(it.r, it.g, it.b) } }
    val top = AIR + ORB - SUNK
    val tall = top + 34.dp + label + 6.dp + maxOf(inset, 10.dp)
    // One picture, kept on the graphics chip: while the list scrolls behind it or it sets, nothing in it is drawn again.
    BoxWithConstraints(modifier.graphicsLayer { translationY = away() * size.height; compositingStrategy = CompositingStrategy.Offscreen }.fillMaxWidth().height(tall)) {
        val half = maxWidth.value / 2
        val radius = (half * half + DROP * DROP) / (2 * DROP)
        /** How much lower the edge is [x] dp from the middle. */
        fun drop(x: Float) = radius - sqrt((radius * radius - x * x).coerceAtLeast(0f))
        val sky = scheme.background

        Canvas(Modifier.fillMaxWidth().height(top + DROP.dp)) {
            // what scrolls behind the things on the edge goes quiet before it gets there
            drawRect(Brush.verticalGradient(0f to sky.copy(alpha = 0f), 0.34f to sky.copy(alpha = 0.86f), 0.5f to sky, 1f to sky))
        }
        if (onVoice != null) Box(Modifier.align(Alignment.TopCenter).offset(y = AIR).size(ORB)) { TalktoOrb({ 0f }, Modifier.fillMaxSize(), animate = false) }
        Box(
            Modifier.fillMaxWidth().height(maxHeight - top).align(Alignment.BottomCenter).pointerInput(Unit) { detectTapGestures { } }.drawWithCache {
                val r = radius * this.density; val mid = size.width / 2
                val circle = Rect(Offset(mid, r), r); val sweep = Math.toDegrees(asin((half / radius).toDouble())).toFloat() + 1f
                val edge = Path().apply { arcTo(circle, 270f - sweep, sweep * 2, true) }
                val ground = Path().apply { arcTo(circle, 270f - sweep, sweep * 2, true); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                val hair = scheme.outlineVariant
                val fill = if (dark) Brush.verticalGradient(listOf(scheme.surfaceContainer, scheme.surfaceContainerLowest)) else Brush.verticalGradient(listOf(scheme.surfaceContainerLowest, scheme.surfaceContainerLow))
                fun rim(a: Float, side: Color) = Brush.horizontalGradient(0f to side, 0.24f to light[0].copy(alpha = a * 0.55f), 0.42f to light[1].copy(alpha = a), 0.58f to light[2].copy(alpha = a), 0.76f to light[0].copy(alpha = a * 0.55f), 1f to side)
                val line = rim(1f, hair); val soft = rim(if (dark) 0.22f else 0.14f, Color.Transparent); val wide = rim(if (dark) 0.10f else 0.05f, Color.Transparent)
                val glow = Brush.radialGradient(listOf(light[1].copy(alpha = if (dark) 0.22f else 0.12f), Color.Transparent), Offset(mid, 0f), 190.dp.toPx())
                onDrawBehind {
                    if (dark) { drawPath(edge, wide, style = Stroke(16.dp.toPx())); drawPath(edge, soft, style = Stroke(7.dp.toPx())) }
                    drawPath(ground, fill); drawPath(ground, glow)
                    drawPath(edge, line, style = Stroke(1.6.dp.toPx()))
                }
            },
        )
        if (onVoice != null) Box(
            Modifier.align(Alignment.TopCenter).offset(y = AIR).size(ORB).clip(CircleShape).testTag("new-voice")
                .clickable(onClickLabel = stringResource(R.string.new_voice), role = Role.Button, onClick = onVoice).semantics { contentDescription = "Voice note" },
        )
        // From 320 dp up: the plus stays off the side, the slip clear of the orb, and what is between the two decides how wide a button can be.
        val plus = half - minOf(45f, half * 0.22f); val slip = maxOf(72f, plus * 0.53f); val pad = maxOf(80f, plus * 0.66f)
        val wide = minOf(64f, plus - slip - 4f).dp
        val things = @Composable { x: Float, name: String, spoken: String, tag: String, onClick: () -> Unit, draw: DrawScope.() -> Unit ->
            Thing(x.dp, top + drop(x).dp, x / radius, wide, label, name, spoken, tag, onClick, draw)
        }
        val line = scheme.outline
        val sheet = if (dark) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest
        val number = rememberTextMeasurer(); val numbers = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = scheme.onSurface)
        things(-pad, stringResource(R.string.meetings_title), stringResource(R.string.meetings_title), "open-meetings", onMeetings) { pad(paper, sheet, line) }
        things(slip, stringResource(R.string.tasks_title), if (today == 0) stringResource(R.string.tasks_open) else pluralStringResource(R.plurals.tasks_open_today, today, today), "open-tasks", onTasks) { slip(sheet, line, scheme.onSurface, today, number, numbers) }
        things(plus, stringResource(R.string.new_note_text), stringResource(R.string.new_note), "new-text", onNew) { blank(sheet, line, scheme.onSurface) }
    }
}

/** Something standing on the edge at [x] from the middle, leaning as the edge does, with its name under it. The whole column is the button. */
@Composable
private fun BoxScope.Thing(x: Dp, foot: Dp, slope: Float, wide: Dp, label: Dp, name: String, spoken: String, tag: String, onClick: () -> Unit, draw: DrawScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState()
    val lift by animateFloatAsState(if (pressed) 1f else 0f, spring(0.6f, 700f), label = "lift"); val reduced = LocalReducedMotion.current
    Box(
        Modifier.align(Alignment.TopCenter).offset(x, foot - THING - 4.dp).width(wide).height(THING + 12.dp + label).testTag(tag)
            .clickable(source, null, role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Canvas(Modifier.align(Alignment.TopCenter).size(THING, THING + 4.dp).graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 1f); rotationZ = Math.toDegrees(slope.toDouble()).toFloat() * 0.6f
            if (reduced) alpha = 1f - 0.4f * lift else { translationY = -5.dp.toPx() * lift; scaleX = 1f + 0.06f * lift; scaleY = scaleX }
        }, onDraw = draw)
        Text(name, Modifier.align(Alignment.BottomCenter), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }
}

// ---- the things, drawn by hand on a square of 42 dp whose bottom stands on the edge ------------------------------

private fun DrawScope.sheetOf(sheet: Color, line: Color, l: Float, t: Float, r: Float, b: Float, fold: Float = 0f) {
    val u = size.width / 42f; val c = 4f * u
    val p = Path().apply {
        moveTo(l * u + c, t * u); lineTo((r - fold) * u - if (fold == 0f) c else 0f, t * u)
        if (fold == 0f) quadraticTo(r * u, t * u, r * u, t * u + c) else lineTo(r * u, (t + fold) * u)
        lineTo(r * u, b * u - c); quadraticTo(r * u, b * u, r * u - c, b * u); lineTo(l * u + c, b * u); quadraticTo(l * u, b * u, l * u, b * u - c); lineTo(l * u, t * u + c); quadraticTo(l * u, t * u, l * u + c, t * u); close()
    }
    drawPath(p, sheet); drawPath(p, line, style = Stroke(1.4f * u, join = StrokeJoin.Round))
    if (fold > 0) drawPath(Path().apply { moveTo((r - fold) * u, t * u); lineTo((r - fold) * u, (t + fold) * u); lineTo(r * u, (t + fold) * u) }, line, style = Stroke(1.4f * u, join = StrokeJoin.Round))
}

/** The Notetaker's pad: rings at the top, rules, the red margin. */
private fun DrawScope.pad(paper: Paper, sheet: Color, line: Color) {
    val u = size.width / 42f
    sheetOf(sheet, line, 4f, 8f, 38f, 45f)
    for (y in listOf(20f, 26.5f, 33f, 39.5f)) drawLine(line.copy(alpha = 0.55f), Offset(5f * u, y * u), Offset(37f * u, y * u), 1f * u)
    drawLine(paper.margin.copy(alpha = 0.9f), Offset(12.5f * u, 9f * u), Offset(12.5f * u, 44f * u), 1.4f * u)
    for (x in listOf(10f, 17.3f, 24.6f, 32f)) drawLine(paper.ring, Offset(x * u, 4.5f * u), Offset(x * u, 12.5f * u), 2.6f * u, StrokeCap.Round)
}

/** The task slip: a box drawn with a pen, holding the number for today, or ticked when there is nothing left. */
private fun DrawScope.slip(sheet: Color, line: Color, ink: Color, today: Int, measurer: androidx.compose.ui.text.TextMeasurer, style: TextStyle) {
    val u = size.width / 42f
    sheetOf(sheet, line, 6f, 8f, 36f, 45f)
    val s = Stroke(1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(Path().apply { moveTo(11.6f * u, 14.6f * u); lineTo(30.6f * u, 13.8f * u); lineTo(31f * u, 32.6f * u); lineTo(11.8f * u, 33.2f * u); lineTo(11.2f * u, 13.6f * u) }, ink, style = s)
    drawLine(line.copy(alpha = 0.55f), Offset(12f * u, 39f * u), Offset(27f * u, 39f * u), 1.6f * u, StrokeCap.Round)
    if (today == 0) drawPath(Path().apply { moveTo(16f * u, 23f * u); lineTo(20.4f * u, 28f * u); quadraticTo(25f * u, 18f * u, 34f * u, 10.5f * u) }, ink, style = Stroke(2.4f * u, cap = StrokeCap.Round))
    else measurer.measure(if (today > 99) "99" else "$today", style.copy(fontSize = (14f * u / fontScale / density).sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), softWrap = false).let { drawText(it, topLeft = Offset(21.2f * u - it.size.width / 2f, 23.4f * u - it.size.height / 2f)) }
}

/** A blank sheet with its corner folded, and the plus. */
private fun DrawScope.blank(sheet: Color, line: Color, ink: Color) {
    val u = size.width / 42f
    sheetOf(sheet, line, 6f, 8f, 36f, 45f, fold = 9f)
    drawLine(ink, Offset(20f * u, 21.5f * u), Offset(20f * u, 35.5f * u), 2.6f * u, StrokeCap.Round); drawLine(ink, Offset(13f * u, 28.5f * u), Offset(27f * u, 28.5f * u), 2.6f * u, StrokeCap.Round)
}
