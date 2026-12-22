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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.design.TalktoOrb
import app.talkto.design.TalktoScreen
import app.talkto.design.ruleColor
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
        Column(slot.source.fillMaxSize().padding(top = slot.topPad).imePadding().navigationBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TalktoOrb(level, Modifier.padding(top = 12.dp).size(168.dp), mode = if (s.paused) OrbMode.Idle else OrbMode.Listening)
                Text(MeetingNotes.clock(s.seconds * 1000L), Modifier.testTag("meeting-clock"), fontFamily = TalktoMono, fontSize = 40.sp, fontWeight = FontWeight.Medium)
                Text(stringResource(if (s.paused) R.string.live_paused else R.string.meeting_recording_now), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (s.silenced && !s.paused) Text(stringResource(R.string.meeting_silenced), Modifier.testTag("meeting-silenced"), style = MaterialTheme.typography.bodyMedium, color = scheme.error, textAlign = TextAlign.Center)
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().padding(top = 14.dp).testTag("meeting-note-field"), placeholder = { Text(stringResource(R.string.meeting_note_hint)) }, maxLines = 4, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save() },
                    trailingIcon = if (note.isBlank()) null else ({ TextButton(save, Modifier.testTag("meeting-note-save")) { Text(stringResource(R.string.meeting_save)) } }))
                Column(Modifier.fillMaxWidth()) {
                    for (k in m.marks.sortedByDescending { it.atMs }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("mark-${k.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(MeetingNotes.clock(k.atMs), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                            Text(k.note ?: stringResource(R.string.meeting_marked_moment), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            IconButton({ onDeleteMark(k.id) }) { Icon(Lucide.Trash2, stringResource(R.string.meeting_mark_remove), Modifier.size(18.dp), tint = scheme.onSurfaceVariant) }
                        }
                        HorizontalDivider(color = ruleColor())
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
