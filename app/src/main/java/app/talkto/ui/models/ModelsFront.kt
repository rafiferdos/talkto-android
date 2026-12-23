package app.talkto.ui.models

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoMono
import app.talkto.design.ruleColor
import app.talkto.model.ModelCatalog
import app.talkto.model.ModelSet
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X

private fun nameOf(s: ModelSet) = when (s) { ModelSet.Everyday -> R.string.set_everyday; ModelSet.Light -> R.string.set_light; ModelSet.Feelings -> R.string.set_feelings; ModelSet.Many -> R.string.set_many; ModelSet.Biggest -> R.string.set_biggest }
private fun forWhat(s: ModelSet) = when (s) { ModelSet.Everyday -> R.string.set_everyday_for; ModelSet.Light -> R.string.set_light_for; ModelSet.Feelings -> R.string.set_feelings_for; ModelSet.Many -> R.string.set_many_for; ModelSet.Biggest -> R.string.set_biggest_for }
/** Why one would take this model from the short list. */
private fun reason(id: String) = when (id) {
    "parakeet-v2" -> R.string.pick_parakeet; "canary-180m" -> R.string.pick_canary; "kitten-asr-small-enhanced" -> R.string.pick_kitten; "whisper-turbo" -> R.string.pick_turbo
    "indic-bn" -> R.string.pick_indic; "fastconformer-bn" -> R.string.pick_fastconformer
    "cleanup:gemma4:e2b" -> R.string.pick_e2b; "cleanup:gemma4:e4b" -> R.string.pick_e4b; "cleanup:qwen3:0.6b" -> R.string.pick_qwen; else -> null
}
private fun size(mb: Int) = if (mb >= 1000) "%.1f GB".format(mb / 1024f) else "$mb MB"

/** Runs a download at once on Wi-Fi; on mobile data it first says how much it is and asks. */
@Composable
fun rememberDownloadGuard(): (mb: Int, go: () -> Unit) -> Unit {
    val context = LocalContext.current
    var asking by remember { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    asking?.let { (mb, go) ->
        AlertDialog({ asking = null }, title = { Text(stringResource(R.string.download_mobile_title)) }, text = { Text(stringResource(R.string.download_mobile_text, size(mb))) },
            confirmButton = { TextButton({ asking = null; go() }, Modifier.testTag("download-mobile-ok")) { Text(stringResource(R.string.download_mobile_ok)) } },
            dismissButton = { TextButton({ asking = null }) { Text(stringResource(R.string.dialog_cancel)) } })
    }
    return { mb, go -> if (mb > 0 && onMobileData(context)) asking = mb to go else go() }
}

/** The one bar for everything that is being downloaded. */
@Composable
fun DownloadLine(b: ModelDownloads.Batch, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val at by animateFloatAsState(b.at, if (LocalReducedMotion.current) snap() else tween(300), label = "downloads")
    Column(modifier.fillMaxWidth().testTag("models-downloading"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.download_of, b.name, b.index, b.count), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${(b.at * 100).toInt()} %", fontFamily = TalktoMono, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onCancel, Modifier.testTag("models-cancel-all")) { Icon(Lucide.X, stringResource(R.string.models_cancel), Modifier.size(20.dp)) }
        }
        LinearProgressIndicator({ at }, Modifier.fillMaxWidth(), drawStopIndicator = {})
        Text(stringResource(R.string.download_leave), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One set of the list: its name and size; opened, also what it is good for, its models and the one button that sets everything. */
@Composable
fun SetRow(r: ModelSetRow, open: Boolean, error: String?, busy: Boolean, onOpen: () -> Unit, onUse: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("set-${r.set.id}")) {
        Row(Modifier.fillMaxWidth().selectable(open, role = Role.RadioButton, onClick = onOpen).heightIn(min = 64.dp).padding(start = 12.dp, end = 20.dp, top = 6.dp, bottom = 6.dp).testTag("set-open-${r.set.id}"), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(open, null, Modifier.padding(8.dp))
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(stringResource(nameOf(r.set)), style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.ExtraBold)
                val note = if (r.inUse && r.missing.isNotEmpty()) R.string.set_waiting else if (r.inUse) R.string.models_in_use else if (r.recommended) R.string.set_recommended else null
                if (note != null) Text(stringResource(note), Modifier.testTag("set-note-${r.set.id}"), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            }
            Text(if (r.missing.isEmpty()) stringResource(R.string.set_here) else size(r.mbLeft), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }
        val still = LocalReducedMotion.current
        AnimatedVisibility(open, enter = if (still) EnterTransition.None else expandVertically() + fadeIn(), exit = if (still) ExitTransition.None else shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(start = 56.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(forWhat(r.set)), style = MaterialTheme.typography.bodyMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (j in ModelJob.entries) r.parts.filter { it.job == j }.takeIf { it.isNotEmpty() }?.let { ps ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(j.label), Modifier.width(76.dp).alignByBaseline(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            Text(ps.joinToString(", ") { it.name }, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodySmall)
                            if (r.missing.isNotEmpty()) Text(if (ps.all { it.installed }) stringResource(R.string.set_here) else size(ps.filter { !it.installed }.sumOf { it.mb }), Modifier.alignByBaseline(), fontFamily = TalktoMono, fontSize = 11.sp, color = scheme.onSurfaceVariant)
                        }
                    }
                }
                if (r.noWriter) Text(stringResource(R.string.set_no_writer), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (error != null) Text(stringResource(R.string.meeting_download_failed, error), Modifier.testTag("set-error-${r.set.id}"), style = MaterialTheme.typography.bodySmall, color = scheme.error)
                if (!r.inUse || (r.missing.isNotEmpty() && !busy)) Button(onUse, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("set-use-${r.set.id}")) {
                    Text(if (r.missing.isEmpty()) stringResource(R.string.set_use) else stringResource(R.string.set_use_download, size(r.mbLeft)))
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
}

/** The front of the Models page: whole sets first, then the three choices one by one, and the long list behind a button. */
fun LazyListScope.modelsFront(f: ModelsViewModel.Front, batch: ModelDownloads.Batch?, errors: Map<String, String>, open: ModelSet?, onOpen: (ModelSet) -> Unit, guard: (Int, () -> Unit) -> Unit, vm: ModelsViewModel, onJob: (ModelJob) -> Unit) {
    if (batch != null) item(key = "downloading") { DownloadLine(batch, vm::cancelAll, Modifier.padding(start = 20.dp, end = 8.dp, bottom = 8.dp)) }
    item(key = "intro") { Text(stringResource(R.string.set_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    val shown = open ?: f.sets.firstOrNull { it.inUse }?.set ?: f.sets.firstOrNull { it.recommended }?.set
    items(f.sets, key = { "set-${it.set.id}" }) { r -> SetRow(r, shown == r.set, r.missing.firstNotNullOfOrNull { errors[it.id] }.takeIf { r.inUse }, batch != null, { onOpen(r.set) }) { guard(r.mbLeft) { vm.use(r) } } }
    item(key = "jobs-head") { Text(stringResource(R.string.models_each), Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 6.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold) }
    items(f.jobs, key = { "job-${it.job}" }) { j ->
        Row(Modifier.fillMaxWidth().clickable { onJob(j.job) }.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp).testTag("job-${j.job.name.lowercase()}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(j.job.label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(j.now?.name ?: stringResource(if (j.job == ModelJob.Writing) R.string.job_auto else R.string.job_none), Modifier.testTag("job-name-${j.job.name.lowercase()}"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (j.now?.installed == false) Text(stringResource(R.string.job_not_here), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Lucide.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(start = 20.dp), color = ruleColor())
    }
    val english = f.jobs.first { it.job == ModelJob.English }.now
    if (f.language == "auto" && english != null && ModelCatalog.find(english.id)?.speaks("auto") == false) item(key = "auto-note") {
        Text(stringResource(R.string.job_auto_note, english.name), Modifier.padding(horizontal = 20.dp, vertical = 10.dp).testTag("models-auto-note"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    item(key = "helpers") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).testTag("models-helpers"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.helpers_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.helpers_text, f.helpers[0].name, size(f.helpers[0].mb), f.helpers[1].name, size(f.helpers[1].mb)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item(key = "all") { OutlinedButton({ vm.all.value = true }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 52.dp).testTag("models-all")) { Text(stringResource(R.string.models_all)) } }
}

/** The short list for one job: a tap on a model that is here uses it, the button of another says what it downloads. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobSheet(j: ModelJobRow, onUse: (ModelPart) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = scheme.surfaceContainer, modifier = Modifier.testTag("job-sheet")) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Text(stringResource(j.job.label), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            for (p in j.options) {
                val on = p.id == j.now?.id
                Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) { onUse(p) }.heightIn(min = 72.dp).padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 8.dp).testTag("job-pick-${p.id}"), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(on, null, Modifier.padding(8.dp))
                    Column(Modifier.weight(1f).padding(start = 4.dp, end = 12.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        reason(p.id)?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
                    }
                    Text(if (p.installed) stringResource(R.string.set_here) else stringResource(R.string.meeting_download, size(p.mb)), fontFamily = TalktoMono, fontSize = 11.sp, color = if (p.installed) scheme.onSurfaceVariant else scheme.primary)
                }
            }
        }
    }
}
