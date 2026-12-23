package app.talkto.ui.meeting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingNotes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageSheet(title: String, tag: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).testTag(tag), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            content()
        }
    }
}

@Composable private fun Caption(res: Int) = Text(stringResource(res), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** One transcript line: fix the words, say what it is, and who said it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineSheet(m: Meeting, l: MeetingLine, onClose: () -> Unit, onKind: (String?) -> Unit, onSpeaker: (Int) -> Unit, onText: (String) -> Unit) {
    var text by rememberSaveable(l.id) { mutableStateOf(l.text.orEmpty()) }
    val done = { if (text.trim() != l.text && text.isNotBlank()) onText(text.trim()); onClose() }
    val kind = app.talkto.model.LineColours.of(listOf(l), m.summary)[l.id]
    PageSheet("${m.nameOf(l.speaker)}  ${MeetingNotes.clock(l.startMs)}", "meeting-line-sheet", done) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("line-text"), maxLines = 8)
        Caption(R.string.meeting_line_is)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(kind == null, { onKind("none") }, { Text(stringResource(R.string.meeting_line_plain)) }, Modifier.testTag("line-kind-none"))
            for (k in LineKind.entries) FilterChip(kind == k, { onKind(k.name) }, { Text(stringResource(MeetingColours.name(k))) }, Modifier.testTag("line-kind-${k.name.lowercase()}"))
        }
        Caption(R.string.meeting_line_by)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val known = m.lines.map { it.speaker }.distinct().sorted()
            for (s in known) FilterChip(s == l.speaker, { onSpeaker(s) }, { Text(m.nameOf(s)) }, Modifier.testTag("line-speaker-$s"))
            FilterChip(false, { onSpeaker((known.maxOrNull() ?: 0) + 1) }, { Text(stringResource(R.string.meeting_line_new_speaker)) }, Modifier.testTag("line-speaker-new"))
        }
        Button(done, Modifier.fillMaxWidth().testTag("line-done")) { Text(stringResource(R.string.meeting_done)) }
    }
}

/** A statement of the summary; an empty text removes it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatementSheet(text: String, kind: LineKind?, onClose: () -> Unit, onSave: (String, LineKind?) -> Unit) {
    var now by rememberSaveable { mutableStateOf(text) }
    var k by rememberSaveable { mutableStateOf(kind) }
    PageSheet(stringResource(R.string.meeting_edit_statement), "meeting-statement-sheet", onClose) {
        OutlinedTextField(now, { now = it }, Modifier.fillMaxWidth().testTag("statement-text"), maxLines = 8)
        if (kind != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (e in LineKind.entries) FilterChip(k == e, { k = e }, { Text(stringResource(MeetingColours.name(e))) }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ onSave(now, k); onClose() }, Modifier.weight(1f).testTag("statement-save"), enabled = now.isNotBlank()) { Text(stringResource(R.string.meeting_save)) }
            OutlinedButton({ onSave("", k); onClose() }, Modifier.testTag("statement-remove")) { Text(stringResource(R.string.meeting_remove)) }
        }
    }
}

/** Gives a speaker a name everywhere, or says two speakers are the same person. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeakerSheet(m: Meeting, speaker: Int, onClose: () -> Unit, onRename: (String) -> Unit, onMerge: (Int) -> Unit) {
    var name by rememberSaveable { mutableStateOf(m.names[speaker].orEmpty()) }
    var into by remember { mutableStateOf<Int?>(null) }
    PageSheet(m.nameOf(speaker), "meeting-speaker-sheet", onClose) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().testTag("speaker-name"), singleLine = true, label = { Text(stringResource(R.string.meeting_speaker_name)) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onRename(name); onClose() })
        Button({ onRename(name); onClose() }, Modifier.fillMaxWidth().testTag("speaker-save")) { Text(stringResource(R.string.meeting_save)) }
        val others = m.lines.map { it.speaker }.distinct().sorted() - speaker
        if (others.isNotEmpty()) {
            Caption(R.string.meeting_same_person)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (o in others) FilterChip(into == o, { into = if (into == o) null else o }, { Text(m.nameOf(o)) }, Modifier.testTag("speaker-merge-$o")) }
            into?.let { o -> OutlinedButton({ onMerge(o); onClose() }, Modifier.fillMaxWidth().testTag("speaker-merge")) { Text(stringResource(R.string.meeting_merge, m.nameOf(speaker), m.nameOf(o))) } }
        }
    }
}

/** The actions before they become tasks: untick, reword, and choose whether the phone reminds. */
@Composable
fun TasksSheet(first: List<ActionDraft>, onClose: () -> Unit, onAdd: (List<ActionDraft>, Boolean) -> Unit) {
    val drafts = remember { mutableStateListOf<ActionDraft>().apply { addAll(first) } }
    var remind by rememberSaveable { mutableStateOf(false) }
    PageSheet(stringResource(R.string.meeting_add_tasks), "meeting-tasks-sheet", onClose) {
        drafts.forEachIndexed { i, d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Checkbox(d.on, { drafts[i] = d.copy(on = it) }, Modifier.testTag("action-on-$i").semantics { contentDescription = d.text })
                Column(Modifier.weight(1f)) {
                    OutlinedTextField(d.text, { drafts[i] = d.copy(text = it) }, Modifier.fillMaxWidth().testTag("action-text-$i"), maxLines = 4)
                    val due = d.dueAt?.let { DateTimeFormatter.ofPattern(if (d.dueHasTime) "EEE d MMM, HH:mm" else "EEE d MMM").format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
                    (due ?: d.whenSaid?.let { stringResource(R.string.meeting_no_date, it) })?.let { Text(it, Modifier.padding(start = 4.dp, top = 4.dp).testTag("action-due-$i"), fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (drafts.any { it.dueAt != null }) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.meeting_remind), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Switch(remind, { remind = it }, Modifier.testTag("actions-remind"))
        }
        val n = drafts.count { it.on && it.text.isNotBlank() }
        Button({ onAdd(drafts.toList(), remind); onClose() }, Modifier.fillMaxWidth().testTag("actions-add"), enabled = n > 0) { Text(stringResource(R.string.meeting_add_n, n)) }
    }
}

/** Questions to this meeting, answered from its own lines, each answer with the times it rests on. */
@Composable
fun AskSheet(m: Meeting, answers: List<MeetingViewModel.Answer>, canAsk: Boolean, onAsk: (String) -> Unit, onModels: () -> Unit, onClose: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme
    val busy = answers.lastOrNull()?.let { it.sentences == null && !it.error } == true
    val send = { if (q.isNotBlank() && !busy) { onAsk(q); q = "" } }
    PageSheet(stringResource(R.string.meeting_ask), "meeting-ask-sheet", onClose) {
        if (!canAsk) { Text(stringResource(R.string.meeting_ask_no_model)); Button(onModels) { Text(stringResource(R.string.drawer_models)) }; return@PageSheet }
        for (a in answers) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(a.question, style = MaterialTheme.typography.titleMedium)
            when {
                a.error -> Text(stringResource(R.string.meeting_ask_failed), Modifier.testTag("meeting-ask-error"), color = scheme.error)
                a.sentences == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text(stringResource(R.string.meeting_ask_reading), color = scheme.onSurfaceVariant) }
                a.sentences.isEmpty() -> Text(stringResource(R.string.meeting_ask_not_said), Modifier.testTag("meeting-answer"), color = scheme.onSurfaceVariant)
                else -> Column(Modifier.testTag("meeting-answer")) { for (s in a.sentences) {
                    Text(s.text, style = MaterialTheme.typography.bodyLarge)
                    val at = m.lines.filter { it.id in s.lines }
                    if (at.isNotEmpty()) Text(at.joinToString("  ") { "${m.nameOf(it.speaker)} ${MeetingNotes.clock(it.startMs)}" }, fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                } }
            }
        }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().testTag("meeting-ask-field"), placeholder = { Text(stringResource(R.string.meeting_ask_hint)) }, maxLines = 4, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions { send() })
        Button(send, Modifier.fillMaxWidth().testTag("meeting-ask-send"), enabled = q.isNotBlank() && !busy) { Text(stringResource(R.string.meeting_ask_send)) }
    }
}
