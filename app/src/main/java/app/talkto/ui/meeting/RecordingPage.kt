package app.talkto.ui.meeting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.design.TalktoOrb
import app.talkto.design.TalktoScreen
import app.talkto.design.Binding
import app.talkto.design.PaperMargin
import app.talkto.design.PaperText
import app.talkto.design.lines
import app.talkto.design.notepad
import app.talkto.design.printed
import app.talkto.design.rememberPaper
import app.talkto.design.ruled
import app.talkto.design.wholeLines
import app.talkto.design.written
import app.talkto.meeting.MeetingRecording
import app.talkto.model.Meeting
import app.talkto.model.MeetingNotes
import app.talkto.model.OrbMode
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Trash2

/** While a meeting is recorded: the orb hears, the clock runs, and the moments you mark or write down line up under it. */
@Composable
fun RecordingPage(
    m: Meeting, s: MeetingRecording.On, level: () -> Float, onBack: () -> Unit, onMark: (String?) -> Unit, onPause: () -> Unit, onStop: () -> Unit, onDiscard: () -> Unit,
    onNotes: (String) -> Unit, onDeleteMark: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var note by rememberSaveable { mutableStateOf("") }
    var discarding by remember { mutableStateOf(false) }
    val save = { if (note.isNotBlank()) { onMark(note.trim()); note = "" } }
    TalktoScreen(m.app?.let { stringResource(R.string.meeting_untitled_app, it) } ?: stringResource(R.string.meeting_untitled), stringResource(R.string.navigate_back), onBack, Modifier.testTag("meeting-recording"),
        actions = { IconButton({ discarding = true }, Modifier.testTag("meeting-discard")) { Icon(Lucide.Trash2, stringResource(R.string.bubble_discard), Modifier.size(22.dp)) } }) { slot ->
        val paper = rememberPaper(); val list = rememberLazyListState()
        val marks = m.marks.sortedBy { it.atMs }
        LaunchedEffect(marks.size) { if (marks.isNotEmpty()) list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) }   // the newest line is where you write
        val small = paper.printed(TextStyle(fontFamily = TalktoMono, fontSize = 11.sp))
        Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
            LazyColumn(slot.source.weight(1f).fillMaxWidth().notepad(list, paper), list, PaddingValues(top = slot.topPad, bottom = 24.dp)) {
                item(key = "binding") { Binding(paper) }
                item(key = "clock") {
                    Row(Modifier.fillMaxWidth().wholeLines(paper).padding(start = PaperText, end = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TalktoOrb(level, Modifier.size(104.dp), mode = if (s.paused) OrbMode.Idle else OrbMode.Listening)
                        Column {
                            Text(MeetingNotes.clock(s.seconds * 1000L), Modifier.testTag("meeting-clock"), fontFamily = TalktoMono, fontSize = 36.sp, fontWeight = FontWeight.Medium)
                            Text(stringResource(if (s.paused) R.string.live_paused else R.string.meeting_recording_now), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                    }
                }
                if (s.silenced && !s.paused) item(key = "silenced") { Text(stringResource(R.string.meeting_silenced), Modifier.padding(start = PaperText, end = 20.dp).ruled(paper).testTag("meeting-silenced"), style = paper.printed(MaterialTheme.typography.bodyMedium), color = scheme.error) }
                item(key = "head") { Text(stringResource(R.string.meeting_my_notes), Modifier.padding(start = PaperText, end = 20.dp).ruled(paper, more = 1), style = paper.written(29.sp)) }
                items(marks, key = { it.id }) { k ->
                    Row(Modifier.animateItem().fillMaxWidth().testTag("mark-${k.id}")) {
                        Box(Modifier.width(PaperMargin).padding(end = 7.dp), contentAlignment = Alignment.TopEnd) { Text(MeetingNotes.clock(k.atMs), Modifier.ruled(paper), style = small, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false) }
                        if (k.note == null) Box(Modifier.lines(paper, 1).padding(start = PaperText - PaperMargin), contentAlignment = Alignment.Center) { Icon(Lucide.Star, null, Modifier.size(16.dp), tint = MeetingColours.MARKED) }
                        Text(k.note ?: stringResource(R.string.meeting_marked_moment), Modifier.weight(1f).padding(start = PaperText - PaperMargin).ruled(paper), style = paper.printed(MaterialTheme.typography.bodyLarge))
                        // one line high on the page; Compose widens the place to touch to 48 dp by itself
                        Box(Modifier.padding(end = 8.dp).width(48.dp).lines(paper, 1).clickable(role = Role.Button) { onDeleteMark(k.id) }, contentAlignment = Alignment.Center) { Icon(Lucide.Trash2, stringResource(R.string.meeting_mark_remove), Modifier.size(17.dp), tint = scheme.onSurfaceVariant) }
                    }
                }
                item(key = "note") {
                    val style = paper.printed(MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface))
                    Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.width(PaperMargin).padding(end = 7.dp), contentAlignment = Alignment.TopEnd) { Text(MeetingNotes.clock(s.seconds * 1000L), Modifier.ruled(paper), style = small, color = scheme.primary, maxLines = 1, softWrap = false) }
                        Box(Modifier.weight(1f).padding(start = PaperText - PaperMargin)) {
                            if (note.isEmpty()) Text(stringResource(R.string.meeting_note_hint), Modifier.ruled(paper), style = style, color = scheme.onSurfaceVariant)
                            BasicTextField(note, { note = it }, Modifier.fillMaxWidth().ruled(paper).testTag("meeting-note-field"), textStyle = style, minLines = 2, cursorBrush = SolidColor(scheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save() })
                        }
                        if (note.isNotBlank()) TextButton(save, Modifier.wholeLines(paper).padding(end = 8.dp).testTag("meeting-note-save")) { Text(stringResource(R.string.meeting_save)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ onMark(null) }, Modifier.weight(1f).heightIn(min = 56.dp).testTag("meeting-mark"), shape = CircleShape) { Icon(Lucide.Star, null, Modifier.size(18.dp), tint = MeetingColours.MARKED); Text(stringResource(R.string.meeting_mark_short), Modifier.padding(start = 8.dp), maxLines = 1) }
                OutlinedButton(onPause, Modifier.weight(1f).heightIn(min = 56.dp).testTag("meeting-pause"), shape = CircleShape) { Text(stringResource(if (s.paused) R.string.live_resume else R.string.live_pause), maxLines = 1) }
                Button(onStop, Modifier.weight(1f).heightIn(min = 56.dp).testTag("meeting-stop"), shape = CircleShape) { Text(stringResource(R.string.voice_stop), maxLines = 1) }
            }
        }
    }
    if (discarding) AlertDialog({ discarding = false }, confirmButton = { TextButton({ discarding = false; onDiscard() }, Modifier.testTag("meeting-discard-ok")) { Text(stringResource(R.string.bubble_discard), color = scheme.error) } },
        dismissButton = { TextButton({ discarding = false }) { Text(stringResource(R.string.tasks_settings_cancel)) } }, title = { Text(stringResource(R.string.meeting_discard_ask)) }, text = { Text(stringResource(R.string.meeting_discard_text)) })
}
