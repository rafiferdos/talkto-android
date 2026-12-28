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
import androidx.compose.foundation.layout.IntrinsicSize.Min
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.design.NoteColorTokens
import app.talkto.design.ToneSpine
import app.talkto.model.MeetingSearch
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
 * One note in the list: the tone spine at its left edge, the time and what kind of note it is, the title, the words or the open items,
 * labels as quiet text and the first picture at the end. The notes of a day are one group ([at] of [of] says which corners are round), as in Material's segmented lists.
 * A note with its own colour wears it as the spine when it has no tone to show. What a search ([query]) found is marked, and the text begins near it.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NoteCard(
    note: Note,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    at: Int = 0,
    of: Int = 1,
    query: String = "",
) {
    val scheme = MaterialTheme.colorScheme
    val mood = remember(note.enrichText) { Mood.of(note.enrichText).takeIf { Mood.hasTone(it) } }
    val words = remember(query) { query.trim().split(' ').filter { it.isNotEmpty() } }; val mark = scheme.primary.copy(alpha = 0.30f)
    val shape = ListItemDefaults.segmentedShapes(at, of).let { if (selected) it.selectedShape else it.shape }
    val round = selected || at == 0 || at == of - 1   // only these have corners large enough to cut the touch ripple: a clip is a layer for every row
    Row(
        modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = ListItemDefaults.SegmentedGap).then(if (round) Modifier.clip(shape) else Modifier)
            .background(if (selected) scheme.secondaryContainer else groupColor(), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).semantics { this.selected = selected }
            .padding(start = 8.dp, end = 16.dp, top = 14.dp, bottom = 14.dp).height(IntrinsicSize.Min),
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
            if (note.title.isNotBlank()) Text(marked(note.title, words, mark), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!compact || note.title.isBlank()) {
                if (note.kind == NoteKind.List) Checklist(note, if (compact) 2 else MAX_ITEMS, words, mark)
                else if (note.body.isNotBlank()) Text(
                    marked(remember(note.body, words) { near(note.body, words) }, words, mark), style = MaterialTheme.typography.bodyMedium, color = if (note.title.isBlank()) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (!compact && note.labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                note.labels.take(3).forEach { l -> Text("#$l", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1) }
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
}

/** The ground of a grouped row: a step above the page in the dark, white on the tinted page in the light. */
@Composable
internal fun groupColor(): Color = MaterialTheme.colorScheme.run { if (LocalIsDark.current) surfaceContainer else surfaceContainerLowest }

/** [text] with every place of the [words] a search asked for on [mark]. */
@Composable
private fun marked(text: String, words: List<String>, mark: Color): AnnotatedString = remember(text, words, mark) {
    buildAnnotatedString { append(text); for (w in words) for (p in MeetingSearch.places(text, w)) addStyle(SpanStyle(background = mark), p.first, p.last + 1) }
}

/** The part of a long text where the first of the [words] stands, if the two lines of a row would not reach it. */
internal fun near(text: String, words: List<String>): String = words.firstOrNull { text.contains(it, true) }?.takeIf { text.indexOf(it, 0, true) > 60 }?.let { MeetingSearch.cut(text, it) } ?: text

/** The line above a take: when it was written (in mono, so the times line up), what it is, and how it sounded. */
@Composable
private fun Meta(note: Note, selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val time = remember(note.updatedAt) { Clock.format(note.updatedAt.atZone(ZoneId.systemDefault())) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(time, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        note.audioPath?.let { VoiceMark(it) }
        if (note.pinned) Icon(Lucide.Pin, stringResource(R.string.card_pinned), Modifier.size(14.dp), tint = scheme.primary)
        note.tone?.let { tone -> Text(tone, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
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
    Text("%d:%02d".format(c.seconds / 60, c.seconds % 60), style = MaterialTheme.typography.bodySmall, color = color)
}

private const val CLIP_BARS = 20
private val ClipCache = android.util.LruCache<String, WavPeaks.Clip>(300)

@Composable
private fun Checklist(note: Note, max: Int, words: List<String>, mark: Color) {
    val scheme = MaterialTheme.colorScheme
    val open = note.items.filter { !it.checked && it.text.isNotBlank() }.sortedByDescending { i -> words.any { i.text.contains(it, true) } }
    val done = note.items.count { it.checked && it.text.isNotBlank() }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        open.take(max).forEach { item ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Lucide.Square, null, Modifier.padding(top = 2.dp).size(16.dp), tint = scheme.onSurfaceVariant)
                Text(marked(item.text, words, mark), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (open.size > max) Text(stringResource(R.string.card_more_items, open.size - max), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        if (done > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Lucide.SquareCheck, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
            Text(pluralStringResource(R.plurals.card_completed, done, done), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}
