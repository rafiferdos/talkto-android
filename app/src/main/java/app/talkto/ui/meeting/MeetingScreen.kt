package app.talkto.ui.meeting

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.Binding
import app.talkto.design.LocalReducedMotion
import app.talkto.design.FoundText
import app.talkto.design.Paper
import androidx.activity.compose.BackHandler
import app.talkto.design.SearchField
import app.talkto.design.penUnder
import app.talkto.model.MeetingSearch
import androidx.compose.ui.res.pluralStringResource
import app.talkto.design.PaperMargin
import app.talkto.design.PaperText
import app.talkto.design.PenBox
import app.talkto.design.clockStyle
import androidx.compose.ui.text.font.FontWeight
import app.talkto.design.TalktoScreen
import app.talkto.design.highlight
import app.talkto.design.lines
import app.talkto.design.notepad
import app.talkto.design.printed
import app.talkto.design.rememberPaper
import app.talkto.design.ruleColor
import app.talkto.design.ruled
import app.talkto.design.swash
import app.talkto.design.wholeLines
import app.talkto.design.written
import app.talkto.meeting.MeetingRecording
import app.talkto.model.LineColours
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingNotes
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.SummaryItem
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.FastForward
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageCircleQuestionMark
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Star
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Everything the page can do; the defaults let a test draw it with only what it checks. */
class MeetingActions(
    val onTitle: (String) -> Unit = {}, val onNotes: (String) -> Unit = {}, val onRunNow: () -> Unit = {}, val onDownload: () -> Unit = {}, val onOffer: (Boolean) -> Unit = {},
    val onLine: (MeetingLine) -> Unit = {}, val onItem: (Int) -> Unit = {}, val onSentence: (Int) -> Unit = {}, val onSpeaker: (Int) -> Unit = {}, val onTasks: () -> Unit = {}, val onDeleteMark: (Long) -> Unit = {}, val onModels: (() -> Unit)? = null,
)

private sealed interface Sheet { data class Line(val id: Long) : Sheet; data class Item(val index: Int) : Sheet; data class Sentence(val index: Int) : Sheet; data class Speaker(val speaker: Int) : Sheet; data object Tasks : Sheet; data object Ask : Sheet; data object Delete : Sheet }

/** One meeting: while it is recorded the controls, afterwards the summary first and the transcript under it. */
@Composable
fun MeetingScreen(onBack: () -> Unit, onModels: () -> Unit, vm: MeetingViewModel = hiltViewModel()) {
    val meeting by vm.meeting.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    val recording by vm.controller.state.collectAsStateWithLifecycle()
    LaunchedEffect(gone) { if (gone) onBack() }
    val m = meeting ?: return Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    val on = (recording as? MeetingRecording.On)?.takeIf { it.id == m.id }
    if (on != null) RecordingPage(m, on, vm.controller.micLevel, onBack, { vm.mark(it) }, vm.controller::togglePause, vm.controller::stop, vm.controller::discard, { vm.notes(it) }, { vm.deleteMark(it) })
    else Page(m, vm, onBack, onModels)
}

@Composable
private fun Page(m: Meeting, vm: MeetingViewModel, onBack: () -> Unit, onModels: () -> Unit) {
    val now by vm.now.collectAsStateWithLifecycle()
    val waiting by vm.waiting.collectAsStateWithLifecycle()
    val needs by vm.needs.collectAsStateWithLifecycle()
    val added by vm.added.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val file = remember(m.audioPath) { vm.file(m) }
    val markdown = markdownOf(m)
    val name = meetingTitle(m)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri -> if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(markdown.toByteArray()) } } }
    val tasksMade = added?.let { stringResource(R.string.meeting_tasks_added, it) }
    LaunchedEffect(added) { if (tasksMade != null) { android.widget.Toast.makeText(context, tasksMade, android.widget.Toast.LENGTH_SHORT).show(); vm.added.value = null } }
    MeetingContent(
        m, statusText(m, now, waiting), now?.takeIf { it.id == m.id }?.progress, needs, file, onBack,
        MeetingActions(vm::title, vm::notes, vm::runNow, vm::download, vm::answerOffer, { sheet = Sheet.Line(it.id) }, { sheet = Sheet.Item(it) }, { sheet = Sheet.Sentence(it) }, { sheet = Sheet.Speaker(it) }, { sheet = Sheet.Tasks }, vm::deleteMark, onModels),
        menu = { close ->
            @Composable fun entry(label: String, tag: String, go: () -> Unit) = DropdownMenuItem({ Text(label) }, { close(); go() }, Modifier.testTag(tag))
            entry(stringResource(R.string.meeting_share), "meeting-share") { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, markdown), null)) }
            entry(stringResource(R.string.meeting_export), "meeting-export") { export.launch(name.replace(Regex("""[\\/:*?"<>|]"""), " ").take(60) + ".md") }
            if (m.status != MeetingStatus.Working && m.lines.any { it.text != null }) {
                vm.models.quick()?.let { q -> entry(stringResource(R.string.meeting_again, q.name), "meeting-again") { vm.again(MeetingStep.Summary) } }
                vm.models.better()?.let { b -> entry(stringResource(R.string.meeting_again, b.name), "meeting-again-better") { vm.again(MeetingStep.Better) } }
            }
            if (m.status != MeetingStatus.Working && m.audioPath != null) entry(stringResource(R.string.meeting_hear_again), "meeting-hear-again") { vm.again(MeetingStep.Speakers) }
            entry(stringResource(R.string.meeting_delete), "meeting-delete") { sheet = Sheet.Delete }
        },
        onAsk = if (m.lines.any { !it.text.isNullOrBlank() }) ({ sheet = Sheet.Ask }) else null,
    )
    val close = { sheet = null }
    when (val s = sheet) {
        is Sheet.Line -> m.lines.firstOrNull { it.id == s.id }?.let { l -> LineSheet(m, l, close, { vm.markLine(l.id, it) }, { vm.lineSpeaker(l.id, it) }, { vm.lineText(l.id, it, l.language) }) } ?: close()
        is Sheet.Item -> m.summary?.items?.getOrNull(s.index)?.let { i -> StatementSheet(i.text, i.kind, close) { t, k -> vm.editItem(s.index, t, k ?: i.kind) } } ?: close()
        is Sheet.Sentence -> m.summary?.overview?.getOrNull(s.index)?.let { o -> StatementSheet(o.text, null, close) { t, _ -> vm.editSentence(s.index, t) } } ?: close()
        is Sheet.Speaker -> SpeakerSheet(m, s.speaker, close, { vm.rename(s.speaker, it) }) { vm.merge(s.speaker, it) }
        Sheet.Tasks -> TasksSheet(remember { vm.drafts(m) }, close, vm::addTasks)
        Sheet.Ask -> { val answers by vm.answers.collectAsStateWithLifecycle(); AskSheet(m, answers, vm.canAsk, vm::ask, onModels, close) }
        Sheet.Delete -> AlertDialog(close, confirmButton = { TextButton({ close(); vm.delete() }, Modifier.testTag("meeting-delete-ok")) { Text(stringResource(R.string.meeting_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(close) { Text(stringResource(R.string.tasks_settings_cancel)) } }, title = { Text(stringResource(R.string.meeting_delete_ask)) }, text = { Text(stringResource(R.string.meeting_delete_text)) })
        null -> Unit
    }
}

@Composable
private fun markdownOf(m: Meeting): String {
    val title = meetingTitle(m); val words = LineKind.entries.associateWith { stringResource(MeetingColours.names(it)) }
    val overview = stringResource(R.string.meeting_overview); val transcript = stringResource(R.string.meeting_transcript); val notes = stringResource(R.string.meeting_my_notes)
    return remember(m, title) { MeetingNotes.markdown(m, title, dateText(m), words, overview, transcript, notes) }
}

private fun dateText(m: Meeting): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(Instant.ofEpochMilli(m.createdAt).atZone(ZoneId.systemDefault()))

private class Block(val key: String, val content: @Composable () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeetingContent(
    m: Meeting, status: String?, progress: Float?, needs: MeetingNeeds, file: File?, onBack: () -> Unit, act: MeetingActions,
    menu: @Composable (close: () -> Unit) -> Unit = {}, onAsk: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    /** Null shows every line; "marked" the moments marked while recording. */
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val lines = remember(m.lines) { m.lines.filter { !it.text.isNullOrBlank() }.sortedBy { it.startMs } }
    val kinds = remember(lines, m.summary) { LineColours.of(lines, m.summary) }
    val marked = remember(lines, m.marks) { m.marks.mapNotNull { k -> lines.lastOrNull { it.startMs <= k.atMs }?.id }.toSet() }
    val total = maxOf(m.durationMs, lines.lastOrNull()?.endMs ?: 0)
    val tape = remember(lines, kinds, m.marks, total) { Tape.of(lines, kinds, m.marks.map { it.atMs }, total) }
    val player = rememberMeetingPlayer(file) { lines }
    val shown = remember(lines, kinds, marked, only, query, searching) {
        val q = query.trim().takeIf { searching && it.isNotEmpty() }
        lines.filter { l -> (when (only) { null -> true; "marked" -> l.id in marked; else -> kinds[l.id]?.name == only }) && (q == null || l.text!!.contains(q, true) || m.nameOf(l.speaker).contains(q, true)) }
    }
    val blocks = ArrayList<Block>()
    var topPx by remember { mutableStateOf(0) }

    /** Goes to where a statement was said, and plays it. */
    fun jump(ids: List<Long>) {
        val line = lines.firstOrNull { it.id in ids } ?: return
        only = null; searching = false; query = ""
        scope.launch {
            delay(30)   // the filter is gone from the list only after it was drawn again
            val i = blocks.indexOfFirst { it.key == "line-${line.id}" }
            if (i >= 0) if (reduced) list.scrollToItem(i, -topPx - 40) else list.animateScrollToItem(i, -topPx - 40)
        }
        player?.playFrom(line.startMs)
    }

    fun add(key: String, content: @Composable () -> Unit) { blocks += Block(key, content) }
    val paper = rememberPaper()
    val side = Modifier.padding(start = PaperText, end = 20.dp)
    add("binding") { Binding(paper) }
    add("head") {
        Column(side) {
            EditableTitle(m, act.onTitle, paper)
            Text(listOfNotNull(dateText(m), MeetingNotes.clock(total), m.app).joinToString("  "), Modifier.ruled(paper), style = paper.printed(MaterialTheme.typography.bodySmall), color = scheme.onSurfaceVariant)
        }
    }
    if (status != null || (needs.missing.isNotEmpty() && m.summary == null)) add("status") {
        Column(side.wholeLines(paper).background(paper.sheet).padding(vertical = 10.dp).testTag("meeting-status"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (status != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(status, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (m.status == MeetingStatus.Failed) scheme.error else scheme.onSurfaceVariant)
                if (progress == null && !unheard(m) && !(m.status == MeetingStatus.Ready && m.summary == null && needs.missing.isNotEmpty())) OutlinedButton(act.onRunNow, Modifier.testTag("meeting-run-now")) { Text(stringResource(if (m.status == MeetingStatus.Failed) R.string.meeting_try_again else R.string.meeting_run_now)) }
            }
            if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            if (m.summary == null) MissingModels(needs, act.onDownload, onModels = act.onModels)
        }
    }
    m.offer?.let { add("offer") {
        Column(Modifier.padding(horizontal = 20.dp).wholeLines(paper).padding(vertical = 8.dp).fillMaxWidth().clip(MaterialTheme.shapes.large).background(scheme.surfaceContainerHigh).padding(16.dp).testTag("meeting-offer"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.meeting_offer), style = MaterialTheme.typography.bodyMedium)
            Text(it.overview.joinToString(" ") { s -> s.text }, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ act.onOffer(true) }, Modifier.testTag("meeting-offer-take")) { Text(stringResource(R.string.meeting_offer_take)) }
                OutlinedButton({ act.onOffer(false) }, Modifier.testTag("meeting-offer-keep")) { Text(stringResource(R.string.meeting_offer_keep)) }
            }
        }
    } }
    m.summary?.let { s ->
        if (s.overview.isNotEmpty()) add("overview") {
            Column(Modifier.testTag("meeting-overview")) {
                Spacer(Modifier.lines(paper, 1))
                s.overview.forEachIndexed { i, o -> Statement(paper, o.text, null, null, timesOf(o.lines, lines), { jump(o.lines) }, { act.onSentence(i) }, "overview-$i") }
            }
        }
        fun section(key: String, title: Int, kind: LineKind, items: List<SummaryItem>) {
            if (items.isEmpty()) return
            add("section-$key") { SectionHead(paper, stringResource(title), MeetingColours.of(kind), items.size) { if (key == "action" && items.any { it.taskId == null }) TextButton(act.onTasks, Modifier.testTag("meeting-add-tasks")) { Text(stringResource(R.string.meeting_add_tasks)) } } }
            for (item in items) { val i = s.items.indexOf(item); add("item-$i") { Statement(paper, item.text, item.who, item.whenSaid, timesOf(item.lines, lines), { jump(item.lines) }, { act.onItem(i) }, "item-$i", box = kind == LineKind.Action, done = item.taskId != null) } }
        }
        section("decision", R.string.meeting_decisions, LineKind.Decision, s.of(LineKind.Decision))
        section("action", R.string.meeting_actions, LineKind.Action, s.of(LineKind.Action))
        section("question", R.string.meeting_questions, LineKind.Question, s.of(LineKind.Question))
        section("key", R.string.meeting_keys, LineKind.Key, s.of(LineKind.Key))
        section("possible", R.string.meeting_possible, LineKind.Action, s.possible)
    }
    if (lines.isNotEmpty()) add("speakers") {
        Column {
            SectionHead(paper, stringResource(R.string.meeting_speakers), null, m.lines.map { it.speaker }.distinct().size)
            FlowRow(side.wholeLines(paper).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val talk = lines.groupBy { it.speaker }.mapValues { (_, l) -> l.sumOf { it.endMs - it.startMs } }; val all = talk.values.sum().coerceAtLeast(1)
                for ((sp, ms) in talk) Row(
                    Modifier.clip(CircleShape).background(scheme.surfaceContainer).combinedClickable(onClickLabel = stringResource(R.string.meeting_rename)) { act.onSpeaker(sp) }.heightIn(min = 48.dp).padding(start = 10.dp, end = 16.dp).testTag("speaker-$sp"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) { SpeakerMark(m.nameOf(sp), sp); Text(m.nameOf(sp), style = MaterialTheme.typography.labelLarge); Text("${ms * 100 / all} %", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
            }
        }
    }
    add("notes") { Column { SectionHead(paper, stringResource(R.string.meeting_my_notes), null, null); OwnNotes(m, act.onNotes, paper, side) } }
    if (m.marks.isNotEmpty()) for (k in m.marks) add("mark-${k.id}") { Statement(paper, k.note ?: stringResource(R.string.meeting_marked_moment), null, null, listOf(k.atMs), { player?.playFrom((k.atMs - 5_000).coerceAtLeast(0)) }, { act.onDeleteMark(k.id) }, "mark-${k.id}", star = true, longLabel = stringResource(R.string.meeting_mark_remove)) }
    if (lines.isNotEmpty()) {
        add("transcript") {
            val onPaper = FilterChipDefaults.filterChipColors(containerColor = paper.sheet)
            Column {
                Box(Modifier.testTag("transcript-head")) { SectionHead(paper, stringResource(R.string.meeting_transcript), null, null) }
                Row(Modifier.wholeLines(paper).horizontalScroll(rememberScrollState()).padding(start = PaperText, end = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(only == null, { only = null }, { Text(stringResource(R.string.meeting_all)) }, Modifier.testTag("filter-all"), colors = onPaper)
                    for (k in LineKind.entries) if (kinds.values.any { it == k }) FilterChip(only == k.name, { only = if (only == k.name) null else k.name }, { Text(stringResource(MeetingColours.names(k))) }, Modifier.testTag("filter-${k.name.lowercase()}"), colors = onPaper, leadingIcon = { Dot(MeetingColours.of(k)) })
                    if (marked.isNotEmpty()) FilterChip(only == "marked", { only = if (only == "marked") null else "marked" }, { Text(stringResource(R.string.meeting_marked)) }, Modifier.testTag("filter-marked"), colors = onPaper, leadingIcon = { Dot(MeetingColours.MARKED) })
                }
                if (shown.isEmpty()) Text(stringResource(R.string.empty_search), side.ruled(paper), style = paper.printed(MaterialTheme.typography.bodyLarge), color = scheme.onSurfaceVariant)
            }
        }
        shown.forEachIndexed { i, l ->
            val prev = shown.getOrNull(i - 1)
            val head = prev == null || prev.speaker != l.speaker || l.startMs - prev.endMs > 20_000
            add("line-${l.id}") { TranscriptLine(paper, m, l, if (searching) query else "", head, kinds[l.id], l.id in marked, player, { player?.playFrom(l.startMs) }, { act.onLine(l) }) }
        }
    }

    fun endSearch() { searching = false; query = "" }
    BackHandler(searching) { endSearch() }
    TalktoScreen("", stringResource(if (searching) R.string.search_close else R.string.navigate_back), if (searching) ::endSearch else onBack, Modifier.testTag("meeting-screen"),
        bar = if (!searching) null else ({
            SearchField(query, { query = it }, stringResource(R.string.meeting_search), stringResource(R.string.search_clear), "meeting-search", Modifier.weight(1f).padding(end = 8.dp), if (query.isBlank()) null else shown.size to pluralStringResource(R.plurals.meeting_lines_found, shown.size, shown.size), focused = query.isEmpty())
        }),
        actions = {
            if (onAsk != null) IconButton(onAsk, Modifier.testTag("meeting-ask")) { Icon(Lucide.MessageCircleQuestionMark, stringResource(R.string.meeting_ask), Modifier.size(22.dp)) }
            if (lines.isNotEmpty()) IconButton({
                searching = true
                scope.launch { delay(30); blocks.indexOfFirst { it.key == "transcript" }.takeIf { it >= 0 }?.let { list.scrollToItem(it, -topPx) } }
            }, Modifier.testTag("meeting-search-open")) { Icon(Lucide.Search, stringResource(R.string.meeting_search), Modifier.size(22.dp)) }
            Box {
                IconButton({ menuOpen = true }, Modifier.testTag("meeting-menu")) { Icon(Lucide.EllipsisVertical, stringResource(R.string.meeting_more), Modifier.size(22.dp)) }
                DropdownMenu(menuOpen, { menuOpen = false }) { menu { menuOpen = false } }
            }
        },
        floating = { if (player != null) PlayerBar(player, tape, total, Modifier.align(Alignment.BottomCenter)) },
    ) { slot ->
        topPx = with(LocalDensity.current) { slot.topPad.roundToPx() }
        LazyColumn(slot.source.fillMaxSize().notepad(list, paper).testTag("meeting-page"), list, PaddingValues(top = slot.topPad, bottom = 200.dp)) { items(blocks, key = { it.key }) { it.content() } }
    }
}

private fun timesOf(ids: List<Long>, lines: List<MeetingLine>): List<Long> = lines.filter { it.id in ids }.map { it.startMs }

@Composable
private fun Dot(c: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(c))

/** A heading in handwriting, a line of space above it, underlined with the pen of its colour. */
@Composable
private fun SectionHead(paper: Paper, title: String, colour: Color?, count: Int?, action: @Composable () -> Unit = {}) {
    val pen = remember { Path() }; val line = colour ?: MaterialTheme.colorScheme.outline
    Box(Modifier.fillMaxWidth().lines(paper, 3).padding(start = PaperText, end = 8.dp)) {
        var width by remember { mutableStateOf(0) }
        Row(Modifier.align(Alignment.BottomStart).drawBehind { swash(line, 0f, size.height + 1.dp.toPx(), width * 1.06f, pen) }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.ruled(paper).onSizeChanged { width = it.width }, style = paper.written(29.sp), maxLines = 1)
            if (count != null) Text("$count", Modifier.ruled(paper), style = paper.printed(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.align(Alignment.BottomEnd).ruled(paper)) { action() }
    }
}

@Composable
private fun EditableTitle(m: Meeting, onTitle: (String) -> Unit, paper: Paper) {
    val shown = meetingTitle(m)
    // The field owns its text: the saved title comes back a moment later and must not take the last letters away. Until it is touched it follows the title a summary gives.
    var text by rememberSaveable { mutableStateOf(m.title) }
    var touched by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(m.title) { if (!touched) text = m.title }
    val style = paper.written(40.sp, every = 2)
    Box {
        if (text.isEmpty()) Text(shown, Modifier.ruled(paper), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(text, { text = it.replace("\n", " "); touched = true; onTitle(text) }, Modifier.fillMaxWidth().ruled(paper).testTag("meeting-title"), textStyle = style, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun OwnNotes(m: Meeting, onNotes: (String) -> Unit, paper: Paper, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf(m.notes) }
    val style = paper.printed(MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface))
    Box(modifier.fillMaxWidth()) {
        if (text.isEmpty()) Text(stringResource(R.string.meeting_notes_hint), Modifier.ruled(paper), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // two lines at least, so there is always a place to tap
        BasicTextField(text, { text = it; onNotes(it) }, Modifier.fillMaxWidth().ruled(paper).testTag("meeting-notes"), textStyle = style, minLines = 2, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
    }
}

/** What stands left of the margin line: a time, a star, the one who speaks. */
@Composable
private fun Margin(paper: Paper, time: Long?, content: @Composable () -> Unit = {}) = Box(Modifier.width(PaperMargin).lines(paper, 1).padding(end = 7.dp), contentAlignment = Alignment.BottomEnd) {
    if (time != null) Text(MeetingNotes.clock(time), Modifier.ruled(paper), style = paper.printed(clockStyle(11.sp)), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
    content()
}

/** One line of the summary. A tap goes to the place it was said, a long press edits it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Statement(paper: Paper, text: String, who: String?, whenSaid: String?, times: List<Long>, onOpen: () -> Unit, onEdit: () -> Unit, tag: String, box: Boolean = false, done: Boolean = false, star: Boolean = false, longLabel: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().combinedClickable(onClickLabel = stringResource(R.string.meeting_hear), onLongClickLabel = longLabel ?: stringResource(R.string.meeting_edit), onLongClick = onEdit, onClick = onOpen).testTag(tag)) {
        Margin(paper, times.firstOrNull())
        Spacer(Modifier.width(PaperText - PaperMargin))
        if (star) Box(Modifier.lines(paper, 1).padding(end = 9.dp), contentAlignment = Alignment.Center) { Icon(Lucide.Star, null, Modifier.size(16.dp), tint = MeetingColours.MARKED) }
        if (box) Box(Modifier.lines(paper, 1).padding(end = 9.dp, top = 5.dp), contentAlignment = Alignment.Center) { PenBox(done, scheme.onSurfaceVariant, scheme.primary, Modifier.size(15.dp)) }
        Column(Modifier.weight(1f).padding(end = 20.dp)) {
            Text(text, Modifier.ruled(paper), style = paper.printed(MaterialTheme.typography.bodyLarge))
            val small = listOfNotNull(who, whenSaid, if (done) stringResource(R.string.meeting_in_tasks) else null).joinToString(", ")
            if (small.isNotEmpty()) Text(small, Modifier.ruled(paper), style = paper.printed(MaterialTheme.typography.labelLarge), color = if (done) scheme.primary else scheme.onSurfaceVariant)
        }
    }
}

/** A line of the transcript: the speaker once per turn, and marker-pen ink under the words when the line matters. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TranscriptLine(paper: Paper, m: Meeting, l: MeetingLine, query: String, head: Boolean, kind: LineKind?, marked: Boolean, player: MeetingPlayer?, onPlay: () -> Unit, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val active by remember(player, l) { derivedStateOf { player?.playing == true && player.positionMs in l.startMs until l.endMs } }
    val ink = kind?.let { MeetingColours.marker(MeetingColours.of(it)) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val pen = remember { Path() }; val places = remember(l.text, query) { MeetingSearch.places(l.text.orEmpty(), query) }
    Row(Modifier.fillMaxWidth().combinedClickable(onClickLabel = stringResource(R.string.meeting_hear), onLongClickLabel = stringResource(R.string.meeting_edit), onLongClick = onEdit, onClick = onPlay)
        .drawBehind { if (active) drawRect(scheme.primary, size = Size(3.dp.toPx(), size.height)) }.testTag("line-${l.id}")) {
        Column { if (head) Spacer(Modifier.lines(paper, 1)); Margin(paper, l.startMs) }
        Column(Modifier.weight(1f).padding(start = PaperText - PaperMargin, end = 20.dp)) {
            if (head) m.nameOf(l.speaker).let { n -> FoundText(n, remember(n, query) { MeetingSearch.places(n, query) }, Modifier.ruled(paper, more = 1), paper.printed(MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)), maxLines = 1) }
            if (kind != null || marked) Row(Modifier.lines(paper, 1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (kind != null) { Dot(MeetingColours.of(kind)); Text(stringResource(MeetingColours.name(kind)), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant) }
                if (marked) { Icon(Lucide.Star, null, Modifier.size(13.dp), tint = MeetingColours.MARKED); Text(stringResource(R.string.meeting_marked), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant) }
            }
            Text(l.text.orEmpty(), Modifier.ruled(paper).drawBehind { layout?.let { if (ink != null) highlight(it, ink, pen); if (places.isNotEmpty()) penUnder(it, places, scheme.onSurface, pen) } }, style = paper.printed(MaterialTheme.typography.bodyLarge), onTextLayout = { layout = it })
        }
    }
}

/** Play, the tape to seek on, the time, the speed and skipping silence. */
@Composable
private fun PlayerBar(p: MeetingPlayer, tape: Tape, total: Long, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().background(scheme.surfaceContainerLow)) {
        HorizontalDivider(color = ruleColor())
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MeetingTape(tape, { p.positionMs.toFloat() / total.coerceAtLeast(1) }, stringResource(R.string.meeting_position), { p.seek((it * total).toLong()) }, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledIconButton(p::toggle, Modifier.size(48.dp).testTag("meeting-play")) { Icon(if (p.playing) Lucide.Pause else Lucide.Play, stringResource(if (p.playing) R.string.live_pause else R.string.meeting_play), Modifier.size(20.dp)) }
                val second by remember(p) { derivedStateOf { p.positionMs / 1000 } }
                Text("${MeetingNotes.clock(second * 1000)} / ${MeetingNotes.clock(total)}", Modifier.weight(1f), style = clockStyle(13.sp), maxLines = 1)
                TextButton(p::nextSpeed, Modifier.testTag("meeting-speed")) { Text(if (p.speed % 1f == 0f) "${p.speed.toInt()}×" else "${p.speed}×") }
                FilterChip(p.skipSilence, { p.skipSilence = !p.skipSilence }, { Text(stringResource(R.string.meeting_skip_silence)) }, Modifier.testTag("meeting-skip"), leadingIcon = { Icon(Lucide.FastForward, null, Modifier.size(16.dp)) })
            }
        }
    }
}
