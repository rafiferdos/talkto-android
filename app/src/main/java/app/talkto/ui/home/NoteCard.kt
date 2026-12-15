package app.talkto.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.testTag
import app.talkto.model.Mood
import app.talkto.model.ToneColors
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.design.LocalIsDark
import app.talkto.design.NoteColorTokens
import app.talkto.model.Note
import app.talkto.model.NoteKind
import app.talkto.model.OrbTone
import app.talkto.ui.LocalFileStore
import coil3.compose.AsyncImage

private const val MAX_ITEMS = 5

/**
 * One note as a Keep-style card: its own pastel, the first picture, title, text or the first unchecked items, and a quiet footer
 * (tone, recording, labels). A selected card gets a 3 dp primary outline and a check that show on every colour (the desktop's did not).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NoteCard(
    note: Note,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NoteColorTokens.of(note.color, LocalIsDark.current)
    val shape = MaterialTheme.shapes.medium
    val border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Surface(
        modifier = modifier.fillMaxWidth().clip(shape).combinedClickable(onClick = onClick, onLongClick = onLongClick).semantics { this.selected = selected },
        shape = shape, color = c.fill, border = border,
    ) {
        Box {
            Column {
                note.images.firstOrNull()?.let { path ->
                    val files = LocalFileStore.current
                    val file = remember(path) { runCatching { files.resolve(path) }.getOrNull() }
                    if (file != null) AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp))
                }
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        if (note.title.isNotBlank()) {
                            Text(note.title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        } else Box(Modifier.weight(1f))
                        if (note.pinned) Icon(Icons.Filled.PushPin, stringResource(R.string.card_pinned), Modifier.size(18.dp), tint = c.secondary)
                    }
                    if (note.kind == NoteKind.List) Checklist(note, c.text, c.secondary)
                    else if (note.body.isNotBlank()) Text(note.body, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 8, overflow = TextOverflow.Ellipsis)
                    Footer(note, c.secondary)
                }
            }
            if (selected) Icon(
                Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).background(c.fill, CircleShape),
            )
        }
    }
}

@Composable
private fun Checklist(note: Note, text: Color, secondary: Color) {
    val open = note.items.filter { !it.checked && it.text.isNotBlank() }
    val done = note.items.count { it.checked && it.text.isNotBlank() }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        open.take(MAX_ITEMS).forEach { item ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.CheckBoxOutlineBlank, null, Modifier.size(18.dp), tint = secondary)
                Text(item.text, style = MaterialTheme.typography.bodyMedium, color = text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (open.size > MAX_ITEMS) Text(stringResource(R.string.card_more_items, open.size - MAX_ITEMS), style = MaterialTheme.typography.labelSmall, color = secondary)
        if (done > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.CheckBox, null, Modifier.size(16.dp), tint = secondary)
            Text(pluralStringResource(R.plurals.card_completed, done, done), style = MaterialTheme.typography.labelSmall, color = secondary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
/** A thin line under a voice note's words: one stretch per tone, in the colour of that tone, in the order it was spoken. */
@Composable
private fun MoodStrip(enrich: String?, plain: Color) {
    val mood = remember(enrich) { Mood.of(enrich) }
    if (!Mood.hasTone(mood)) return
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(4.dp).clip(CircleShape).testTag("mood-strip")) {
        mood.forEach { seg ->
            val c = seg.tone?.let { ToneColors.rgb(it) }?.let { Color(it.r, it.g, it.b) } ?: plain.copy(alpha = 0.22f)
            Box(Modifier.weight(seg.words.toFloat()).fillMaxHeight().background(c))
        }
    }
}

@Composable
private fun Footer(note: Note, secondary: Color) {
    if (note.audioPath == null && note.tone == null && note.labels.isEmpty()) return
    MoodStrip(note.enrichText, secondary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (note.audioPath != null) Icon(Icons.Outlined.Mic, stringResource(R.string.card_has_audio), Modifier.size(16.dp), tint = secondary)
        note.tone?.let { tone ->
            val tint = app.talkto.model.ToneColors.rgb(tone) ?: OrbTone.tint(tone)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(8.dp).background(Color(tint.r, tint.g, tint.b), CircleShape))
                Text(tone, style = MaterialTheme.typography.labelSmall, color = secondary)
            }
        }
        note.labels.take(3).forEach { l ->
            Surface(shape = CircleShape, color = Color.Transparent, border = BorderStroke(1.dp, secondary.copy(alpha = 0.6f))) {
                Text(l, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
