package app.talkto.ui.meeting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.Binding
import app.talkto.design.FoundText
import app.talkto.design.Paper
import app.talkto.design.SearchField
import androidx.compose.ui.res.pluralStringResource
import androidx.activity.compose.BackHandler
import app.talkto.model.MeetingSearch
import app.talkto.design.PaperMargin
import app.talkto.design.PaperText
import app.talkto.design.TalktoScreen
import app.talkto.design.lines
import app.talkto.design.notepad
import app.talkto.design.printed
import app.talkto.design.rememberPaper
import app.talkto.design.ruleColor
import app.talkto.design.ruled
import app.talkto.design.written
import app.talkto.meeting.MeetingProcessor
import app.talkto.meeting.MeetingRecording
import app.talkto.meeting.MeetingService
import app.talkto.meeting.MeetingWork
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingNotes
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.MeetingWait
import app.talkto.ui.home.dayLabel
import app.talkto.ui.models.rememberDownloadGuard
import app.talkto.ui.voice.rememberVoiceStarter
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Search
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
fun unheard(m: Meeting) = noSummary(m) && m.speechModel == null
private fun noSummary(m: Meeting) = m.status == MeetingStatus.Ready && m.step == MeetingStep.Done && m.summary == null

/** One line saying where the work on [m] stands, or null when there is nothing to say. */
@Composable
fun statusText(m: Meeting, now: MeetingWork.Now?, waiting: Map<Long, MeetingWait>): String? = when {
    m.status == MeetingStatus.Recording -> stringResource(R.string.meeting_recording)
    m.status == MeetingStatus.Failed -> failText(m.error)
    now?.id == m.id -> stringResource(MeetingService.stepText(now.step)) + if (now.progress > 0f) "  ${(now.progress * 100).toInt()} %" else ""
    unheard(m) -> stringResource(if (m.origin == "call") R.string.meeting_unheard_call else R.string.meeting_unheard)
    noSummary(m) -> stringResource(R.string.meeting_no_summary)
    m.status == MeetingStatus.Ready -> null
    else -> waiting[m.id]?.let { waitText(it) } ?: stringResource(R.string.meeting_wait_soon)
}

/** The Notetaker: every meeting by day, the one being recorded on top, and the button that records a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingsScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, onSettings: () -> Unit, onModels: (() -> Unit)? = null, vm: MeetingsViewModel = hiltViewModel()) {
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
        StartMeeting(language, vm::speak, needs, { vm.download() }, { vm.cancelDownload() }, onModels?.let { go -> { asking = false; go() } }) { asking = false; start() }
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
    // The search is an icon in the bar; open, it takes the bar, and closing it always shows every meeting again.
    var open by rememberSaveable { mutableStateOf(false) }; var text by rememberSaveable { mutableStateOf(query) }
    val searching = open || text.isNotEmpty()
    fun endSearch() { open = false; text = ""; onQuery("") }
    BackHandler(searching) { endSearch() }
    LaunchedEffect(Unit) { if (text != query) onQuery(text) }   // Android closed the app in the middle of a search
    TalktoScreen(
        stringResource(R.string.meetings_title), stringResource(if (searching) R.string.search_close else R.string.navigate_back), if (searching) ::endSearch else onBack, Modifier.testTag("meetings-screen"),
        bar = if (!searching) null else ({
            val found = meetings?.size?.takeIf { query.isNotBlank() }
            SearchField(text, { text = it; onQuery(it) }, stringResource(R.string.meetings_search), stringResource(R.string.search_clear), "meetings-search", Modifier.weight(1f).padding(end = 8.dp), found?.let { it to pluralStringResource(R.plurals.meetings_found, it, it) }, focused = text.isEmpty())
        }),
        actions = {
            if (meetings?.isNotEmpty() == true) IconButton({ open = true }, Modifier.testTag("meetings-search-open")) { Icon(Lucide.Search, stringResource(R.string.meetings_search), Modifier.size(22.dp)) }
            IconButton(onSettings, Modifier.testTag("meetings-settings")) { Icon(Lucide.Settings2, stringResource(R.string.meetings_settings), Modifier.size(22.dp)) }
        },
        floating = {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)) {
                if (on == null) Button(onRecord, Modifier.heightIn(min = 56.dp).testTag("meetings-record"), contentPadding = PaddingValues(horizontal = 26.dp)) { Text(stringResource(R.string.meeting_record), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            }
        },
    ) { slot ->
        val today = remember(meetings) { LocalDate.now(zone) }
        val days = remember(meetings) { meetings.orEmpty().groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }.toList() }
        val paper = rememberPaper(); val list = rememberLazyListState()
        if (meetings != null && meetings.isEmpty() && query.isEmpty()) LazyColumn(slot.source.fillMaxSize().notepad(list, paper).testTag("meetings-empty"), list, PaddingValues(top = slot.topPad, bottom = 112.dp)) { item { Binding(paper) }; item { Empty(paper) } }
        else LazyColumn(slot.source.fillMaxSize().notepad(list, paper).testTag("meetings-list"), list, PaddingValues(top = slot.topPad, bottom = 112.dp)) {
            item(key = "binding") { Binding(paper) }
            if (meetings != null && meetings.isEmpty()) item(key = "none") { Text(stringResource(R.string.empty_search_meetings), Modifier.padding(start = PaperText, end = 20.dp).ruled(paper, more = 1), style = paper.printed(MaterialTheme.typography.bodyLarge), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            for ((day, rows) in days) {
                item(key = "day-$day") { Text(dayLabel(context, day, today), Modifier.animateItem().padding(start = PaperText, end = 20.dp).ruled(paper, more = 1), style = paper.printed(MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold))) }
                items(rows, key = { it.id }) { m -> MeetingRowItem(paper, m, statusText(m, now, waiting), if (now?.id == m.id && m.status != MeetingStatus.Ready) now.progress else null, on?.takeIf { it.id == m.id }, zone, query, { onOpen(m.id) }, Modifier.animateItem()) }
            }
        }
    }
}

@Composable
private fun Empty(paper: Paper) {
    Column(Modifier.fillMaxWidth().padding(start = PaperText, end = 24.dp)) {
        Text(stringResource(R.string.meetings_empty), Modifier.ruled(paper, more = 2), style = paper.printed(MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)))
        Text(stringResource(R.string.meetings_empty_hint), Modifier.ruled(paper), style = paper.printed(MaterialTheme.typography.bodyLarge), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A meeting in the notebook: when it began in the margin, its name by hand, the first sentence of what it was about, and how much was decided. */
@Composable
private fun MeetingRowItem(paper: Paper, m: Meeting, status: String?, progress: Float?, live: MeetingRecording.On?, zone: ZoneId, query: String, onOpen: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val small = paper.printed(MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, letterSpacing = 0.sp))   // "1:00:30" must fit the margin with large text
    Row(modifier.fillMaxWidth().clickable(onClick = onOpen).testTag("meeting-${m.id}")) {
        Column(Modifier.width(PaperMargin).padding(end = 7.dp), horizontalAlignment = Alignment.End) {
            Text(Clock.format(Instant.ofEpochMilli(m.createdAt).atZone(zone)), Modifier.ruled(paper, more = 1), style = small, color = if (live != null) scheme.primary else scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            Text(MeetingNotes.clock(live?.let { it.seconds * 1000L } ?: m.durationMs), Modifier.ruled(paper), style = small, color = scheme.outline, maxLines = 1, softWrap = false)
        }
        Column(Modifier.weight(1f).padding(start = PaperText - PaperMargin, end = 20.dp)) {
            val name = meetingTitle(m)
            FoundText(name, remember(name, query) { MeetingSearch.places(name, query) }, Modifier.ruled(paper, more = 1), paper.written(27.sp), maxLines = 2)
            (m.found ?: m.summary?.overview?.firstOrNull()?.text)?.let { t ->
                FoundText(t, remember(t, query) { MeetingSearch.places(t, query) }, Modifier.ruled(paper).testTag(if (m.found != null) "meeting-found-${m.id}" else "meeting-about-${m.id}"), paper.printed(MaterialTheme.typography.bodyMedium), scheme.onSurfaceVariant, 2)
            }
            if (status != null) Text(status, Modifier.ruled(paper).testTag("meeting-status-${m.id}"), style = paper.printed(MaterialTheme.typography.bodySmall), color = if (m.status == MeetingStatus.Failed) scheme.error else if (live != null || progress != null) scheme.primary else scheme.onSurfaceVariant)
            if (progress != null) Box(Modifier.lines(paper, 1), contentAlignment = Alignment.Center) { LinearProgressIndicator({ progress }, Modifier.fillMaxWidth()) }
            m.summary?.let { Counts(paper, it) }
        }
    }
}

/** "● 2 Decisions  ● 1 Action": one text, because a list of these scrolls. */
@Composable
private fun Counts(paper: Paper, s: MeetingSummary) {
    val counts = listOf(LineKind.Decision, LineKind.Action, LineKind.Question).map { it to s.of(it).size }.filter { it.second > 0 }
    if (counts.isEmpty()) return
    val words = counts.map { (k, n) -> stringResource(if (n == 1) MeetingColours.name(k) else MeetingColours.names(k)).replace(' ', '\u00A0') }
    val text = remember(words, counts) { buildAnnotatedString { counts.forEachIndexed { i, (k, n) -> if (i > 0) append("   "); withStyle(SpanStyle(MeetingColours.of(k))) { append("●") }; append("\u00A0$n\u00A0${words[i]}") } } }
    Text(text, Modifier.ruled(paper), style = paper.printed(MaterialTheme.typography.labelMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Before a recording: the language, what is still missing, and the reminder to tell the others. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartMeeting(language: String, onLanguage: (String) -> Unit, needs: MeetingNeeds, onDownload: () -> Unit, onCancel: () -> Unit, onModels: (() -> Unit)? = null, onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).testTag("meeting-start-sheet"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.meeting_record), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        LanguageChoice(language, onLanguage)
        Text(stringResource(R.string.meeting_start_tip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MissingModels(needs, onDownload, onCancel, onModels)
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
fun MissingModels(needs: MeetingNeeds, onDownload: () -> Unit, onCancel: (() -> Unit)? = null, onModels: (() -> Unit)? = null) {
    if (needs.missing.isEmpty()) return
    val scheme = MaterialTheme.colorScheme; val guard = rememberDownloadGuard()
    Column(Modifier.fillMaxWidth().testTag("meeting-missing"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = ruleColor())
        Text(stringResource(R.string.meeting_missing), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
        for (w in needs.missing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) { Text(w.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium); Text(stringResource(w.job), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }; Text(sizeText(w.mb), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        needs.error?.let { Text(stringResource(R.string.meeting_download_failed, it), style = MaterialTheme.typography.bodySmall, color = scheme.error) }
        if (needs.progress != null) {
            LinearProgressIndicator({ needs.progress }, Modifier.fillMaxWidth())
            if (onCancel != null) OutlinedButton(onCancel) { Text(stringResource(R.string.tasks_settings_cancel)) }
        } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val mb = needs.missing.sumOf { it.mb }
            OutlinedButton({ guard(mb, onDownload) }, Modifier.testTag("meeting-download")) { Text(stringResource(R.string.meeting_download, sizeText(mb))) }
            if (onModels != null) TextButton(onModels, Modifier.testTag("meeting-other-models")) { Text(stringResource(R.string.meeting_other_models)) }
        }
    }
}

fun sizeText(mb: Int) = if (mb >= 1000) "%.1f GB".format(java.util.Locale.ROOT, mb / 1000f) else "$mb MB"
