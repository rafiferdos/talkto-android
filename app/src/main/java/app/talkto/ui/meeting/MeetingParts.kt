package app.talkto.ui.meeting

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.model.LineKind
import app.talkto.model.MeetingLine
import kotlinx.coroutines.delay
import java.io.File

/** The marker-pen colours of important lines. They are data, like the tone colours, and always come with the kind's name, so nothing depends on seeing the colour. */
object MeetingColours {
    /** Enough ink to see, little enough that text on it keeps 7:1 (MeetingColoursTest). */
    const val MARKER_DARK = 0.26f
    const val MARKER_LIGHT = 0.30f
    val MARKED = Color(0xFFE85D8A)
    fun of(kind: LineKind): Color = when (kind) {
        LineKind.Decision -> Color(0xFF2FBF71)
        LineKind.Action -> Color(0xFF3E8BFF)
        LineKind.Question -> Color(0xFFA974FF)
        LineKind.Key -> Color(0xFFF2B32C)
    }
    fun name(kind: LineKind): Int = when (kind) { LineKind.Decision -> R.string.meeting_kind_decision; LineKind.Action -> R.string.meeting_kind_action; LineKind.Question -> R.string.meeting_kind_question; LineKind.Key -> R.string.meeting_kind_key }
    fun names(kind: LineKind): Int = when (kind) { LineKind.Decision -> R.string.meeting_decisions; LineKind.Action -> R.string.meeting_actions; LineKind.Question -> R.string.meeting_questions; LineKind.Key -> R.string.meeting_keys }
    @Composable fun marker(c: Color): Color = c.copy(alpha = if (LocalIsDark.current) MARKER_DARK else MARKER_LIGHT)
}

/** Who is speaking, as a small neutral tile with the letter or number of the name: colour is for what a line is, never for who said it. */
@Composable
fun SpeakerMark(name: String, speaker: Int, modifier: Modifier = Modifier, size: Dp = 26.dp) {
    val short = if (name == "Speaker ${speaker + 1}") "${speaker + 1}" else name.trim().take(1).uppercase()
    Box(modifier.size(size).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Text(short, fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** What the tape draws: a lane of blocks per speaker, and the coloured moments, all as shares of the whole. */
class Tape(val lanes: List<List<ClosedFloatingPointRange<Float>>>, val ticks: List<Pair<Float, Color>>) {
    companion object {
        const val LANES = 6
        fun of(lines: List<MeetingLine>, kinds: Map<Long, LineKind>, marks: List<Long>, totalMs: Long): Tape {
            val total = totalMs.coerceAtLeast(1).toFloat()
            val order = lines.map { it.speaker }.distinct()
            val lanes = List(order.size.coerceAtMost(LANES)) { ArrayList<ClosedFloatingPointRange<Float>>() }
            for (l in lines) lanes[order.indexOf(l.speaker).coerceAtMost(LANES - 1)] += (l.startMs / total)..(l.endMs / total)
            return Tape(lanes, lines.mapNotNull { l -> kinds[l.id]?.let { l.startMs / total to MeetingColours.of(it) } } + marks.map { it / total to MeetingColours.MARKED })
        }
    }
}

/**
 * The meeting as a multi-track tape: one lane per speaker, coloured flags where something was decided or asked, and the playhead. It is also the seek bar.
 * [at] is read only while drawing, so playing moves the playhead and nothing else.
 */
@Composable
fun MeetingTape(tape: Tape, at: () -> Float, label: String, onSeek: ((Float) -> Unit)?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val block = scheme.onSurfaceVariant.copy(alpha = 0.75f); val rail = scheme.outlineVariant; val head = scheme.primary
    val seek = if (onSeek == null) Modifier else Modifier
        .pointerInput(onSeek) { detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(onSeek) { detectHorizontalDragGestures { c, _ -> c.consume(); onSeek((c.position.x / size.width).coerceIn(0f, 1f)) } }
        .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(at(), 0f..1f); setProgress { onSeek(it.coerceIn(0f, 1f)); true } }
    val lanes = tape.lanes.size.coerceAtLeast(1)
    Box(modifier.height((14 + lanes * 9).dp).testTag("meeting-tape").then(seek)) {
        // an hour has about a thousand bars: they are kept as one picture instead of painted again for every frame of the page
        Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val lane = 9.dp.toPx(); val thick = 5.dp.toPx(); val top = 12.dp.toPx(); val least = 1.5.dp.toPx()
            for (i in 0 until lanes) {
                val y = top + i * lane
                drawRoundRect(rail, Offset(0f, y + thick / 2 - 0.5f), Size(size.width, 1f))
                for (b in tape.lanes.getOrNull(i).orEmpty()) drawRoundRect(block, Offset(b.start * size.width, y), Size(((b.endInclusive - b.start) * size.width).coerceAtLeast(least), thick), CornerRadius(thick / 2))
            }
            for ((x, c) in tape.ticks) drawRoundRect(c, Offset(x * size.width - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), 8.dp.toPx()), CornerRadius(1.5.dp.toPx()))
        }
        if (onSeek != null) Canvas(Modifier.matchParentSize()) {
            val x = at().coerceIn(0f, 1f) * size.width
            drawRoundRect(head, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height), CornerRadius(1.dp.toPx()))
        }
    }
}

/** Plays a meeting's recording: from any line, at another speed, and without the silences when asked. */
class MeetingPlayer(private val file: File, private val lines: () -> List<MeetingLine>) {
    private var p: MediaPlayer? = null
    var ready by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    private val at = mutableLongStateOf(0)
    val positionMs: Long get() = at.longValue
    val lengthMs: Int get() = if (ready) p?.duration ?: 0 else 0
    var speed by mutableFloatStateOf(1f); private set
    var skipSilence by mutableStateOf(false)

    fun open() {
        // a missing or damaged recording leaves the page readable, just without a player
        p = runCatching { MediaPlayer().apply { setDataSource(file.absolutePath); setOnPreparedListener { ready = true; if (at.longValue > 0) seekTo(at.longValue, MediaPlayer.SEEK_CLOSEST); if (playing) begin() }; setOnCompletionListener { this@MeetingPlayer.playing = false; at.longValue = 0 }; prepareAsync() } }.getOrNull()
    }
    fun close() { p?.release(); p = null; ready = false; playing = false }
    private fun begin() { p?.let { it.start(); it.playbackParams = it.playbackParams.setSpeed(speed) } }
    fun toggle() { if (playing) { playing = false; if (ready) p?.pause() } else { playing = true; if (ready) begin() } }
    fun seek(ms: Long) { at.longValue = ms.coerceAtLeast(0); if (ready) p?.seekTo(at.longValue, MediaPlayer.SEEK_CLOSEST) }
    fun playFrom(ms: Long) { seek(ms); if (!playing) toggle() }
    fun nextSpeed() { speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]; if (playing && ready) p?.let { it.playbackParams = it.playbackParams.setSpeed(speed) } }   // setting it on a paused player would start it

    /** Called while playing: follows the sound and jumps over long pauses. */
    fun tick() {
        val now = p?.currentPosition?.toLong() ?: return
        at.longValue = now
        if (skipSilence) nextSound(lines(), now)?.let { seek(it) }
    }

    companion object {
        val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)
        private const val PAUSE_MS = 1_500L
        /** Where to jump to when [now] lies in a pause worth skipping, else null. */
        fun nextSound(lines: List<MeetingLine>, now: Long): Long? {
            if (lines.any { now in it.startMs..it.endMs + 300 }) return null
            return lines.filter { it.startMs > now }.minOfOrNull { it.startMs }?.takeIf { it - now > PAUSE_MS }
        }
    }
}

@Composable
fun rememberMeetingPlayer(file: File?, lines: () -> List<MeetingLine>): MeetingPlayer? {
    val player = remember(file) { file?.takeIf { it.isFile }?.let { MeetingPlayer(it, lines) } } ?: return null
    DisposableEffect(player) { player.open(); onDispose { player.close() } }
    LaunchedEffect(player.playing) { while (player.playing) { player.tick(); delay(120) } }
    return player
}
