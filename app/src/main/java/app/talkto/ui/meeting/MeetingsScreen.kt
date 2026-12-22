package app.talkto.ui.meeting

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.DayHeader
import app.talkto.design.TalktoMono
import app.talkto.design.TalktoScreen
import app.talkto.design.ruleColor
import app.talkto.meeting.MeetingProcessor
import app.talkto.meeting.MeetingRecording
import app.talkto.meeting.MeetingService
import app.talkto.meeting.MeetingWork
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingNotes
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingWait
import app.talkto.ui.home.dayLabel
import app.talkto.ui.voice.rememberVoiceStarter
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Settings2
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Clock = DateTimeFormatter.ofPattern("HH:mm")

/** What a meeting is called on screen: its title, the call it was, or simply "Meeting". */
@Composable
fun meetingTitle(m: Meeting): String = m.title.ifBlank { m.app?.let { stringResource(R.string.meeting_untitled_app, it) } ?: stringResource(R.string.meeting_untitled) }

@Composable
fun waitText(w: MeetingWait): String = stringResource(when (w) {
    MeetingWait.Recording -> R.string.meeting_wait_recording; MeetingWait.Call -> R.string.meeting_wait_call; MeetingWait.Memory -> R.string.meeting_wait_memory; MeetingWait.Hot -> R.string.meeting_wait_hot
    MeetingWait.Battery -> R.string.meeting_wait_battery; MeetingWait.Charger -> R.string.meeting_wait_charger; MeetingWait.TooBig -> R.string.meeting_wait_too_big; MeetingWait.Asked -> R.string.meeting_wait_asked
})

@Composable
fun failText(error: String?): String = when (error) {
    MeetingProcessor.NO_SPEECH -> stringResource(R.string.meeting_fail_speech); MeetingProcessor.NO_BANGLA -> stringResource(R.string.meeting_fail_bangla)
    else -> stringResource(R.string.meeting_fail_other, error.orEmpty())
}

/** Finished with nothing written down: nobody was heard. */
fun unheard(m: Meeting) = m.status == MeetingStatus.Ready && m.step == MeetingStep.Done && m.summary == null

/** One line saying where the work on [m] stands, or null when there is nothing to say. */
@Composable
fun statusText(m: Meeting, now: MeetingWork.Now?, waiting: Map<Long, MeetingWait>): String? = when {
    m.status == MeetingStatus.Recording -> stringResource(R.string.meeting_recording)
    m.status == MeetingStatus.Failed -> failText(m.error)
    now?.id == m.id -> stringResource(MeetingService.stepText(now.step)) + if (now.progress > 0f) "  ${(now.progress * 100).toInt()} %" else ""
    unheard(m) -> stringResource(if (m.origin == "call") R.string.meeting_unheard_call else R.string.meeting_unheard)
    m.status == MeetingStatus.Ready -> null
    else -> waiting[m.id]?.let { waitText(it) } ?: stringResource(R.string.meeting_wait_soon)
}

/** The Notetaker: every meeting by day, the one being recorded on top, and the button that records a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingsScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, onSettings: () -> Unit, vm: MeetingsViewModel = hiltViewModel()) {
    val meetings by vm.meetings.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val waiting by vm.waiting.collectAsStateWithLifecycle()
    val recording by vm.recording.collectAsStateWithLifecycle()
    val needs by vm.needs.collectAsStateWithLifecycle()
    val language by vm.language.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf(false) }
    var wants by remember { mutableStateOf(false) }
    val start = rememberVoiceStarter({ wants = vm.record() })
    // the page of the new meeting opens as soon as it exists
    LaunchedEffect(recording, wants) { (recording as? MeetingRecording.On)?.let { if (wants) { wants = false; onOpen(it.id) } } }
    MeetingsContent(meetings, query, { vm.query.value = it }, now, waiting, recording, { asking = true }, onOpen, onBack, onSettings)
    if (asking) ModalBottomSheet({ asking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        StartMeeting(language, vm::speak, needs, { vm.download() }, { vm.cancelDownload() }) { asking = false; start() }
    }
}

@Composable
fun MeetingsContent(
    meetings: List<Meeting>?, query: String, onQuery: (String) -> Unit, now: MeetingWork.Now?, waiting: Map<Long, MeetingWait>, recording: MeetingRecording,
    onRecord: () -> Unit, onOpen: (Long) -> Unit, onBack: () -> Unit, onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val on = recording as? MeetingRecording.On
    TalktoScreen(
        stringResource(R.string.meetings_title), stringResource(R.string.navigate_back), onBack, Modifier.testTag("meetings-screen"),
        actions = { IconButton(onSettings, Modifier.testTag("meetings-settings")) { Icon(Lucide.Settings2, stringResource(R.string.meetings_settings), Modifier.size(22.dp)) } },
        floating = {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)) {
                if (on == null) Button(onRecord, Modifier.heightIn(min = 56.dp).testTag("meetings-record"), contentPadding = PaddingValues(horizontal = 26.dp)) { Text(stringResource(R.string.meeting_record), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            }
        },
    ) { slot ->
        val today = remember(meetings) { LocalDate.now(zone) }
        val days = remember(meetings) { meetings.orEmpty().groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }.toList() }
        if (meetings != null && meetings.isEmpty() && query.isEmpty()) Empty(slot.topPad)
        else LazyColumn(slot.source.fillMaxSize().testTag("meetings-list"), contentPadding = PaddingValues(top = slot.topPad + 8.dp, bottom = 112.dp)) {
            item(key = "search") {
                OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("meetings-search"), singleLine = true, shape = CircleShape, placeholder = { Text(stringResource(R.string.meetings_search)) })
                if (meetings != null && meetings.isEmpty()) Text(stringResource(R.string.empty_search), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for ((day, rows) in days) {
                item(key = "day-$day") { DayHeader(dayLabel(context, day, today), rows.size, Modifier.animateItem()) }
                items(rows, key = { it.id }) { m -> MeetingRowItem(m, statusText(m, now, waiting), if (now?.id == m.id && m.status != MeetingStatus.Ready) now.progress else null, on?.takeIf { it.id == m.id }, zone, { onOpen(m.id) }, Modifier.animateItem()) }
            }
        }
    }
}

@Composable
private fun Empty(topPad: androidx.compose.ui.unit.Dp) {
    Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = topPad, bottom = 96.dp).testTag("meetings-empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Lucide.NotebookPen, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.outline)
        Text(stringResource(R.string.meetings_empty), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(stringResource(R.string.meetings_empty_hint), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A meeting in the log: when and how long, what it was called, the first sentence of what it was about, and how much was decided. */
@Composable
private fun MeetingRowItem(m: Meeting, status: String?, progress: Float?, live: MeetingRecording.On?, zone: ZoneId, onOpen: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().clickable(onClick = onOpen).testTag("meeting-${m.id}")) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (live != null) Box(Modifier.size(8.dp).clip(CircleShape).background(scheme.primary))
                val long = live?.let { it.seconds * 1000L } ?: m.durationMs
                Text(listOfNotNull(Clock.format(Instant.ofEpochMilli(m.createdAt).atZone(zone)), MeetingNotes.clock(long), m.app).joinToString("  "), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(meetingTitle(m), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            m.summary?.overview?.firstOrNull()?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (status != null) Text(status, Modifier.testTag("meeting-status-${m.id}"), style = MaterialTheme.typography.bodySmall, color = if (m.status == MeetingStatus.Failed) scheme.error else if (live != null || progress != null) scheme.primary else scheme.onSurfaceVariant)
            if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(top = 2.dp))
            m.summary?.let { s ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    for (k in listOf(LineKind.Decision, LineKind.Action, LineKind.Question)) s.of(k).size.takeIf { it > 0 }?.let { n -> KindCount(k, n) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = ruleColor())
    }
}

@Composable
private fun KindCount(k: LineKind, n: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(MeetingColours.of(k)))
        Text("$n", fontFamily = TalktoMono, fontSize = 12.sp)
        Text(stringResource(if (n == 1) MeetingColours.name(k) else MeetingColours.names(k)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Before a recording: the language, what is still missing, and the reminder to tell the others. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartMeeting(language: String, onLanguage: (String) -> Unit, needs: MeetingNeeds, onDownload: () -> Unit, onCancel: () -> Unit, onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).testTag("meeting-start-sheet"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.meeting_record), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        LanguageChoice(language, onLanguage)
        Text(stringResource(R.string.meeting_start_tip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MissingModels(needs, onDownload, onCancel)
        Button(onStart, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("meeting-start")) { Text(stringResource(R.string.meeting_start), style = MaterialTheme.typography.titleMedium) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageChoice(language: String, onLanguage: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("en" to R.string.language_english, "bn" to R.string.language_bangla, "mix" to R.string.meeting_language_mix).forEachIndexed { i, (v, label) ->
            SegmentedButton(language == v, { onLanguage(v) }, SegmentedButtonDefaults.itemShape(i, 3), modifier = Modifier.testTag("meeting-language-$v")) { Text(stringResource(label), maxLines = 1) }
        }
    }
}

/** What is not downloaded yet, with one button for all of it. Recording works without; the reading waits for it. */
@Composable
fun MissingModels(needs: MeetingNeeds, onDownload: () -> Unit, onCancel: (() -> Unit)? = null) {
    if (needs.missing.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("meeting-missing"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = ruleColor())
        Text(stringResource(R.string.meeting_missing), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
        for (w in needs.missing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(w.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium); Text(sizeText(w.mb), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }
        needs.error?.let { Text(stringResource(R.string.meeting_download_failed, it), style = MaterialTheme.typography.bodySmall, color = scheme.error) }
        if (needs.progress != null) {
            LinearProgressIndicator({ needs.progress }, Modifier.fillMaxWidth())
            if (onCancel != null) OutlinedButton(onCancel) { Text(stringResource(R.string.tasks_settings_cancel)) }
        } else OutlinedButton(onDownload, Modifier.testTag("meeting-download")) { Text(stringResource(R.string.meeting_download, sizeText(needs.missing.sumOf { it.mb }))) }
    }
}

fun sizeText(mb: Int) = if (mb >= 1000) "%.1f GB".format(java.util.Locale.ROOT, mb / 1000f) else "$mb MB"
