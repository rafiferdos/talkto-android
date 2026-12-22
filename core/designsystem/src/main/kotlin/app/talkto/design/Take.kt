package app.talkto.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.model.MoodSegment
import app.talkto.model.ToneStyle

/**
 * The tone spine: a thin vertical tape down the edge of a voice note, one stretch per tone in the order it was spoken, as tall as the words it covers.
 * A stretch with no tone (and a note with none at all) is drawn in [plain]. This is the app's signature mark: the same colours as the sentences on the live page.
 */
@Composable
fun ToneSpine(mood: List<MoodSegment>, plain: Color, modifier: Modifier = Modifier) {
    // Neighbouring stretches of the same tone are one stretch, so calm speech is one quiet run and not a row of slivers.
    val runs = mood.fold(ArrayList<MoodSegment>()) { acc, seg -> if (acc.isNotEmpty() && acc.last().tone == seg.tone) acc[acc.lastIndex] = MoodSegment(seg.tone, acc.last().words + seg.words) else acc += seg; acc }
    val theme = LocalToneTheme.current
    Canvas(modifier) {
        val gap = minOf(3.dp.toPx(), size.height / (2 * runs.size.coerceAtLeast(1)))
        val heights = spineHeights(runs.map { it.words }, size.height, gap, 9.dp.toPx())
        var y = 0f
        for ((i, seg) in runs.withIndex()) {
            val h = heights[i]
            val c = ToneStyle.of(seg.tone, theme)?.bg?.let { Color(it.r, it.g, it.b) } ?: plain
            drawRoundRect(c, Offset(0f, y), Size(size.width, h), CornerRadius(size.width / 2))
            y += h + gap
        }
    }
}

/** How tall each stretch of the spine is: in proportion to its words, none under [floor] while there is room, and always inside [height]. */
internal fun spineHeights(words: List<Int>, height: Float, gap: Float, floor: Float): List<Float> {
    if (words.isEmpty()) return emptyList()
    val usable = (height - gap * (words.size - 1)).coerceAtLeast(0f)
    val least = minOf(floor, usable / words.size)
    val total = words.sum().coerceAtLeast(1)
    return words.map { least + (usable - least * words.size) * it / total }
}

/** A day in the log: the day in the display face, the number of takes in the log's mono. */
@Composable
fun DayHeader(text: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
        Text("%02d".format(count), fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
