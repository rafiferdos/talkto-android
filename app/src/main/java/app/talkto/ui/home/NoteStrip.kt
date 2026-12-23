package app.talkto.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.design.LocalReducedMotion
import app.talkto.design.LocalToneTheme
import app.talkto.design.Motion
import app.talkto.design.NoteColorTokens
import app.talkto.model.NoteTape
import app.talkto.model.TapeNote
import app.talkto.model.ToneStyle
import kotlin.math.roundToInt

/** Where the finger is on the strip: the note under it and how far along the strip, 0 to 1. */
internal class StripTouch { var note by mutableStateOf<TapeNote?>(null); var at by mutableStateOf(0f) }

/**
 * The strip above the notes: the notes themselves as one recording, a stroke each, tall for a long note and coloured as its row is. The part you see in the list is
 * lit; drag along it to fly through the list. While you search, notes that do not match sink to dots on the line.
 *
 * [rows] says which list item a note is (only the notes in the list have one). One drawing: scrolling only draws it again, nothing is composed.
 */
@Composable
internal fun NoteStrip(tape: List<TapeNote>, rows: Map<Long, Int>, narrowed: Boolean, list: LazyListState, touch: StripTouch, dayOf: (TapeNote) -> String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tones = LocalToneTheme.current; val dark = LocalIsDark.current
    val haptics = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val name = stringResource(R.string.strip_name)
    BoxWithConstraints(modifier) {
        val layout = remember(tape, maxWidth) { NoteTape.of(tape, maxWidth.value) }
        val look = remember(layout, tones, scheme) { StripLook(layout) { n ->
            n.tone?.let { ToneStyle.of(it, tones)?.bg }?.let { Color(it.r, it.g, it.b) } ?: n.color?.let { NoteColorTokens.of(it, false).fill }
        } }
        val hit = remember(layout, rows, narrowed) { BooleanArray(tape.size) { !narrowed || tape[it].id in rows } }
        // which note a list item is, so the lit part follows the list
        val noteAt = remember(layout, rows) { HashMap<Int, Int>().also { m -> tape.forEachIndexed { i, n -> rows[n.id]?.let { m[it] = i } } } }

        // strokes sink to dots, and rise again, in one movement
        val heights = remember(look, hit) { look.heights(hit) }
        val from = remember { arrayOfNulls<FloatArray>(1) }; val move = remember { Animatable(1f) }
        LaunchedEffect(heights) {
            if (from[0]?.size == heights.size && !reduced) { move.snapTo(0f); move.animateTo(1f, Motion.rise()) }
            from[0] = heights
        }

        var target by remember { mutableIntStateOf(-1) }
        LaunchedEffect(target) {
            if (target < 0) return@LaunchedEffect
            list.scrollToItem(if (target == 0 || target - 1 in noteAt) target else target - 1)   // a day's first note brings its heading along
        }
        val still by remember(list) { derivedStateOf { !list.canScrollForward && !list.canScrollBackward } }
        val frozen by rememberUpdatedState(still)
        fun go(i: Int) {
            val n = tape.getOrNull(i) ?: return
            if (touch.note != null && touch.note?.day != n.day) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            touch.note = n; target = rows[n.id] ?: return
        }
        // The notes in sight. Derived, so the strip is drawn again only when another note comes in or goes out, not with every frame of a scroll.
        val seen by remember(noteAt, list) {
            derivedStateOf {
                val info = list.layoutInfo
                val on = info.visibleItemsInfo.filter { it.offset + it.size > 0 && it.offset < info.viewportEndOffset - info.afterContentPadding }.mapNotNull { noteAt[it.index] }
                if (on.isEmpty()) IntRange.EMPTY else on.min()..on.max()
            }
        }

        Canvas(
            Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).testTag("note-strip").systemGestureExclusion()
                .semantics {
                    contentDescription = name
                    val first = if (seen.isEmpty()) 0 else seen.first
                    tape.getOrNull(first)?.let { stateDescription = dayOf(it) }
                    if (tape.size > 1) {
                        progressBarRangeInfo = ProgressBarRangeInfo(first.toFloat(), 0f..(tape.size - 1).toFloat())
                        setProgress { v -> val i = layout.nearest(layout.x[v.roundToInt().coerceIn(tape.indices)], hit::get); if (i >= 0 && !frozen) { go(i); touch.note = null; true } else false }
                    }
                }
                .pointerInput(layout, hit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (frozen) return@awaitEachGesture
                        down.consume()   // the drawer and the Back swipe listen for the same movement
                        fun at(x: Float) { touch.at = (x / size.width).coerceIn(0f, 1f); go(layout.nearest(x / density, hit::get)) }
                        try {
                            at(down.position.x)
                            while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (!c.pressed) break; c.consume(); at(c.position.x) }
                        } finally { touch.note = null; target = -1 }
                    }
                },
        ) {
            val mid = size.height / 2; val u = density
            drawLine(scheme.outlineVariant, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
            val lit = frozen || seen.isEmpty() || seen.last >= layout.x.size
            val lo = if (lit) 0f else layout.x[seen.first] * u; val hi = if (lit) 0f else layout.x[seen.last] * u
            val thick = look.thick.dp.toPx(); val room = size.height / 2 - 5.dp.toPx() - thick / 2
            val was = from[0]; val t = move.value
            for (s in look.x.indices) {
                val x = look.x[s] * u
                val h = if (was != null && was.size == heights.size) was[s] + (heights[s] - was[s]) * t else heights[s]
                val on = lit || (x >= lo - 1 && x <= hi + 1)
                val c = look.color[s]
                val ink = if (h <= 0.02f) scheme.outline else (c ?: if (on) scheme.onSurface else scheme.outline).let { if (on || c == null) it else it.copy(alpha = if (dark) 0.5f else 0.75f) }
                val half = room * h
                drawLine(ink, Offset(x, mid - half), Offset(x, mid + half + 0.01f), thick, StrokeCap.Round)
            }
            if (!lit) drawLine(scheme.primary, Offset(lo, size.height - 1.5.dp.toPx()), Offset(maxOf(hi, lo + 0.01f), size.height - 1.5.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** The strokes as they are drawn: notes that share a place are one stroke, as tall as they are on average, in the first colour among them. */
private class StripLook(layout: NoteTape, colorOf: (TapeNote) -> Color?) {
    private val start = layout.x.indices.filter { it == 0 || layout.x[it] != layout.x[it - 1] } + layout.x.size
    private val length = FloatArray(layout.notes.size) { NoteTape.height(layout.notes[it].length) }
    private fun notes(s: Int) = start[s] until start[s + 1]
    val x = FloatArray(start.size - 1) { layout.x[start[it]] }
    val color: List<Color?> = List(x.size) { s -> notes(s).firstNotNullOfOrNull { colorOf(layout.notes[it]) } }
    /** In dp: thinner strokes when they stand closer. */
    val thick = if (x.size < 2) 3.2f else ((1 until x.size).minOf { x[it] - x[it - 1] } * 0.46f).coerceIn(2f, 3.2f)
    fun heights(hit: BooleanArray) = FloatArray(x.size) { s -> notes(s).filter { hit[it] }.let { on -> if (on.isEmpty()) 0f else on.sumOf { length[it].toDouble() }.toFloat() / on.size } }
}
