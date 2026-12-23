package app.talkto.refine

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import app.talkto.R
import app.talkto.model.DiffKind
import app.talkto.model.DiffPart
import app.talkto.model.RefineAction
import app.talkto.model.RefineStyle
import app.talkto.model.WordDiff
import com.composables.icons.lucide.ArrowUp
import com.composables.icons.lucide.AudioWaveform
import com.composables.icons.lucide.Languages
import com.composables.icons.lucide.List
import com.composables.icons.lucide.ListTodo
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Scissors
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.SpellCheck
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.TextQuote
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the person accepted. A null field is left as it is. [enrich] goes with [text] when the recording was heard again. [undo] asks the owner to put back what it had before the last refinement, formatting included. */
data class Refinement(val text: String? = null, val enrich: String? = null, val title: String? = null, val model: String? = null, val undo: Boolean = false)

@HiltViewModel
class RefineViewModel @Inject constructor(val refiner: Refiner) : ViewModel()

private sealed interface Stage {
    data object Idle : Stage
    data object Working : Stage
    /** [before] is the text the result is compared with; [isTitle] shows the result as it is, without a diff. */
    data class Preview(val after: Refinement, val before: String, val isTitle: Boolean) : Stage
    data class Failed(val message: String) : Stage
}

/** The text of a preview: words that stay as they are, new words on a raised fill with an underline, removed words struck through. No accent colour. */
internal fun diffText(parts: List<DiffPart>, insertFill: Color, insertText: Color, deleteText: Color): AnnotatedString = buildAnnotatedString {
    for (p in parts) when (p.kind) {
        DiffKind.Same -> append(p.text)
        DiffKind.Insert -> withStyle(SpanStyle(background = insertFill, color = insertText, textDecoration = TextDecoration.Underline)) { append(p.text) }
        DiffKind.Delete -> withStyle(SpanStyle(color = deleteText, textDecoration = TextDecoration.LineThrough)) { append(p.text) }
    }
}

private class Action(val action: RefineAction, val tag: String, val title: Int, val note: Int, val icon: ImageVector)

private val Actions = listOf(
    Action(RefineAction.Polish, "polish", R.string.refine_action_polish, R.string.refine_action_polish_note, Lucide.Sparkles),
    Action(RefineAction.Shorter, "shorter", R.string.refine_action_shorter, R.string.refine_action_shorter_note, Lucide.Scissors),
    Action(RefineAction.Organize, "organize", R.string.refine_action_organize, R.string.refine_action_organize_note, Lucide.List),
    Action(RefineAction.Grammar, "grammar", R.string.refine_action_grammar, R.string.refine_action_grammar_note, Lucide.SpellCheck),
    Action(RefineAction.Message, "message", R.string.refine_action_message, R.string.refine_action_message_note, Lucide.MessageSquare),
    Action(RefineAction.Summarize, "summarize", R.string.refine_action_summarize, R.string.refine_action_summarize_note, Lucide.TextQuote),
    Action(RefineAction.Translate, "translate", R.string.refine_action_translate, R.string.refine_action_translate_note, Lucide.Languages),
    Action(RefineAction.Tasks, "tasks", R.string.refine_action_tasks, R.string.refine_action_tasks_note, Lucide.ListTodo),
)

/**
 * The AI button's sheet: tell it what to change (typed or spoken), pick a quick action or one of your styles, then see the words that change
 * before anything is saved. Apply hands the text to [onApply] (the note or dictation being refined) and offers Undo. The text resets formatting;
 * tone is kept because the note's tone tags are untouched and are matched to the new words again.
 * [onHearAgain] closes the sheet and opens the model sheet; [onOpenSettings] opens Settings when no AI is set up; [onMakeTasks] receives the text for "Make tasks" (the app reads it with `app.talkto.tasks.TaskCapture` and opens the Tasks page); the row is hidden without it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefineSheet(
    text: String,
    audioPath: String?,
    title: String?,
    canTitle: Boolean,
    canRewrite: Boolean,
    onApply: (Refinement) -> Unit,
    onDismiss: () -> Unit,
    onHearAgain: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onMakeTasks: ((String) -> Unit)? = null,
    vm: RefineViewModel = hiltViewModel(),
) {
    val refiner = vm.refiner
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var stage by remember { mutableStateOf<Stage>(Stage.Idle) }
    var last by remember { mutableStateOf<(suspend () -> Stage)?>(null) }
    var styles by remember { mutableStateOf(refiner.styles) }
    var prompt by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    val aiReady = refiner.cleanup.aiReady
    val busy = stage is Stage.Working
    val rowsOn = aiReady && !busy
    val snackbar = remember { SnackbarHostState() }
    var undo by remember { mutableStateOf<Pair<Int, Refinement>?>(null) }
    var applied by remember { mutableIntStateOf(0) }
    val appliedLabel = stringResource(R.string.refine_applied)
    val undoLabel = stringResource(R.string.refine_undo)
    val micNeeded = stringResource(R.string.refine_mic_needed)

    DisposableEffect(Unit) { onDispose { refiner.cancelDictation() } }
    LaunchedEffect(undo?.first) {
        val u = undo?.second ?: return@LaunchedEffect
        if (snackbar.showSnackbar(appliedLabel, undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) { onApply(u); undo = null }
    }

    fun launch(job: suspend () -> Stage) {
        last = job; stage = Stage.Working
        scope.launch { stage = runCatching { job() }.getOrElse { Stage.Failed(it.message.orEmpty()) } }
    }
    fun rewrite(run: suspend () -> app.talkto.model.CleanupResult) = launch {
        val r = run()
        if (r.error != null) Stage.Failed(r.error!!) else Stage.Preview(Refinement(text = r.text), text, false)
    }
    fun startListening() { if (refiner.startDictation()) listening = true else stage = Stage.Failed(micNeeded) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) startListening() else stage = Stage.Failed(micNeeded) }
    fun toggleMic() {
        if (listening) {
            listening = false
            scope.launch { refiner.finishDictation().fold({ prompt = (prompt + " " + it).trim() }, { stage = Stage.Failed(it.message.orEmpty()) }) }
        } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = scheme.surfaceContainer, modifier = Modifier.testTag("refine-sheet")) {
        Box {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.refine_sheet_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)

                when (val s = stage) {
                    is Stage.Preview -> Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("refine-preview")) {
                        Text(stringResource(R.string.refine_result), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        if (s.isTitle) Text(s.after.title.orEmpty(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("refine-result"))
                        else {
                            val parts = remember(s) { WordDiff.diff(s.before, s.after.text.orEmpty()) }
                            Text(diffText(parts, scheme.surfaceContainerHighest, scheme.onSurface, scheme.onSurfaceVariant), Modifier.testTag("refine-diff"), style = MaterialTheme.typography.bodyLarge)
                            if (parts.all { it.kind == DiffKind.Same }) Text(stringResource(R.string.refine_no_change), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            Text(stringResource(R.string.refine_warning), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button({
                                applied++
                                undo = applied to Refinement(text = s.after.text?.let { s.before }, title = s.after.title?.let { s.before }, undo = true)
                                onApply(s.after); stage = Stage.Idle
                            }, Modifier.testTag("refine-apply")) { Text(stringResource(R.string.refine_apply)) }
                            OutlinedButton({ last?.let { launch(it) } }, Modifier.testTag("refine-retry"), enabled = last != null) { Text(stringResource(R.string.refine_retry)) }
                            TextButton({ stage = Stage.Idle }, Modifier.testTag("refine-discard")) { Text(stringResource(R.string.refine_discard)) }
                        }
                    }
                    else -> {
                        if (canRewrite) OutlinedTextField(
                            prompt, { prompt = it }, Modifier.fillMaxWidth().testTag("refine-prompt"), shape = CircleShape, singleLine = true,
                            placeholder = { Text(stringResource(if (listening) R.string.refine_listening else R.string.refine_prompt_hint)) },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(::toggleMic, Modifier.size(48.dp).testTag("refine-mic"), enabled = !busy) {
                                        Icon(if (listening) Lucide.Square else Lucide.Mic, stringResource(if (listening) R.string.refine_mic_stop else R.string.refine_mic), tint = if (listening) scheme.primary else scheme.onSurfaceVariant)
                                    }
                                    IconButton({ rewrite { refiner.custom(prompt, text) } }, Modifier.size(48.dp).testTag("refine-run"), enabled = rowsOn && prompt.isNotBlank() && !listening) { Icon(Lucide.ArrowUp, stringResource(R.string.refine_run)) }
                                }
                            },
                        )
                        if (!aiReady) Row(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(enabled = onOpenSettings != null, role = Role.Button) { onOpenSettings?.invoke(); onDismiss() }.testTag("refine-not-ready"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { Text(stringResource(R.string.refine_not_ready), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }

                        if (canRewrite) {
                            Section(R.string.refine_actions)
                            Actions.filter { it.action != RefineAction.Tasks || (refiner.makeTasksReady && onMakeTasks != null) }.forEach { a ->
                                Item(a.icon, stringResource(a.title), stringResource(a.note), rowsOn, "refine-action-${a.tag}") {
                                    if (a.action == RefineAction.Tasks) { onMakeTasks?.invoke(text); onDismiss() } else rewrite { refiner.run(a.action, text) }
                                }
                            }
                            Section(R.string.refine_styles)
                            RefineStyleList(styles, { styles = it; refiner.styles = it }, onRun = { st: RefineStyle -> if (rowsOn) rewrite { refiner.custom(st.prompt, text) } }, enabled = rowsOn)
                        }
                        if (canTitle) Item(Lucide.Sparkles, stringResource(R.string.refine_title_go), null, rowsOn && text.isNotBlank(), "refine-title") {
                            launch { val t = refiner.title(text); if (t.isBlank()) Stage.Failed("") else Stage.Preview(Refinement(title = t), title.orEmpty(), true) }
                        }
                        if (audioPath != null && onHearAgain != null && canRewrite) Item(Lucide.AudioWaveform, stringResource(R.string.refine_hear_link), null, !busy, "refine-hear") { onHearAgain(); onDismiss() }
                    }
                }

                when (val s = stage) {
                    Stage.Working -> Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("refine-working")) {
                        Text(stringResource(R.string.refine_working), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                    }
                    is Stage.Failed -> Text(s.message.ifBlank { stringResource(R.string.refine_failed) }, color = scheme.error, modifier = Modifier.testTag("refine-error"))
                    else -> Unit
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) { d ->
                Snackbar(action = { d.visuals.actionLabel?.let { l -> TextButton({ d.performAction() }, Modifier.testTag("refine-undo")) { Text(l) } } }) { Text(d.visuals.message) }
            }
        }
    }
}

@Composable
private fun Section(label: Int) {
    Spacer(Modifier.height(4.dp))
    Text(stringResource(label), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/** A ruled row: icon, title and an optional line below it. Dimmed and inert when [enabled] is false. */
@Composable
private fun Item(icon: ImageVector, title: String, note: String?, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).alpha(if (enabled) 1f else 0.38f).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 8.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
