package app.talkto.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import app.talkto.model.WavPeaks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize.Min
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.NoteColorTokens
import app.talkto.design.TalktoMono
import app.talkto.design.ToneSpine
import app.talkto.model.Mood
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.ui.LocalFileStore
import coil3.compose.AsyncImage
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Pin
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.SquareCheck
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_ITEMS = 4
private val Clock = DateTimeFormatter.ofPattern("HH:mm")

/**
 * One take in the log: the tone spine down its left edge, the time and what kind of note it is, the title, the words or the open items,
 * labels as quiet text and the first picture at the end. No card, no fill: rows are separated by a hairline. A selected row is tinted and its spine
 * turns into a check. A note with its own colour wears it as the spine when it has no tone to show.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NoteCard(
    note: Note,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val mood = remember(note.enrichText) { Mood.of(note.enrichText).takeIf { Mood.hasTone(it) } }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().background(if (selected) scheme.primary.copy(alpha = 0.10f) else Color.Transparent)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick).semantics { this.selected = selected }
                .padding(start = 8.dp, end = 20.dp, top = 14.dp, bottom = 14.dp).height(IntrinsicSize.Min),
        ) {
            // The tape sits in the margin, so every note's words start on one line whether it has a tone or not. No tone and no colour: no tape.
            Box(Modifier.width(16.dp).fillMaxHeight()) {
                val bar = Modifier.fillMaxHeight().width(5.dp)
                if (selected) Box(bar.background(scheme.primary, RoundedCornerShape(2.dp)))
                else if (mood != null) ToneSpine(mood, scheme.outlineVariant, bar.testTag("mood-strip"))
                else if (note.color != "Default") Box(bar.background(NoteColorTokens.of(note.color, false).fill, RoundedCornerShape(3.dp)))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Meta(note, selected)
                if (note.title.isNotBlank()) Text(note.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!compact || note.title.isBlank()) {
                    if (note.kind == NoteKind.List) Checklist(note, if (compact) 2 else MAX_ITEMS)
                    else if (note.body.isNotBlank()) Text(
                        note.body, style = MaterialTheme.typography.bodyMedium, color = if (note.title.isBlank()) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!compact && note.labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    note.labels.take(3).forEach { l -> Text("#$l", fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1) }
                }
            }
            if (!compact) note.images.firstOrNull()?.let { path ->
                val files = LocalFileStore.current
                val file = remember(path) { runCatching { files.resolve(path) }.getOrNull() }
                if (file != null) {
                    Spacer(Modifier.width(14.dp))
                    AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 24.dp), color = scheme.outlineVariant.copy(alpha = 0.6f))
    }
}

/** The line above a take: when it was written (in mono, so the times line up), what it is, and how it sounded. */
@Composable
private fun Meta(note: Note, selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val time = remember(note.updatedAt) { Clock.format(note.updatedAt.atZone(ZoneId.systemDefault())) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(time, fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        note.audioPath?.let { VoiceMark(it) }
        if (note.pinned) Icon(Lucide.Pin, stringResource(R.string.card_pinned), Modifier.size(14.dp), tint = scheme.primary)
        note.tone?.let { tone -> Text(tone.uppercase(), fontFamily = TalktoMono, fontSize = 11.sp, letterSpacing = 0.6.sp, color = scheme.onSurfaceVariant) }
        if (selected) Icon(Lucide.Check, null, Modifier.size(14.dp), tint = scheme.primary)
    }
}

/** A voice note's recording at a glance: its shape and its length, read from the file in the background and kept for the next time the row scrolls in. */
@Composable
private fun VoiceMark(path: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val files = LocalFileStore.current
    val clip by produceState(ClipCache[path], path) {
        if (value == null) value = withContext(Dispatchers.IO) { runCatching { WavPeaks.read(files.resolve(path), CLIP_BARS) }.getOrNull() }?.also { ClipCache.put(path, it) }
    }
    val label = stringResource(R.string.card_has_audio)
    val c = clip
    if (c == null) { Icon(Lucide.Mic, label, Modifier.size(14.dp), tint = color); return }
    Canvas(Modifier.width(60.dp).height(14.dp).semantics { contentDescription = label }) {
        val step = size.width / c.bars.size
        for ((i, v) in c.bars.withIndex()) {
            val h = (size.height * v).coerceAtLeast(2.dp.toPx())
            drawRoundRect(color, Offset(i * step, (size.height - h) / 2), Size(step * 0.55f, h), CornerRadius(step))
        }
    }
    Text("%d:%02d".format(c.seconds / 60, c.seconds % 60), fontFamily = TalktoMono, fontSize = 12.sp, color = color)
}

private const val CLIP_BARS = 20
private val ClipCache = android.util.LruCache<String, WavPeaks.Clip>(300)

@Composable
private fun Checklist(note: Note, max: Int) {
    val scheme = MaterialTheme.colorScheme
    val open = note.items.filter { !it.checked && it.text.isNotBlank() }
    val done = note.items.count { it.checked && it.text.isNotBlank() }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        open.take(max).forEach { item ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Lucide.Square, null, Modifier.padding(top = 2.dp).size(16.dp), tint = scheme.onSurfaceVariant)
                Text(item.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (open.size > max) Text(stringResource(R.string.card_more_items, open.size - max), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        if (done > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Lucide.SquareCheck, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
            Text(pluralStringResource(R.plurals.card_completed, done, done), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}
