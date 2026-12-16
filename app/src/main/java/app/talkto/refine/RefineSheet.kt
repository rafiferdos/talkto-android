package app.talkto.refine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import app.talkto.R
import app.talkto.design.ToneRunList
import app.talkto.model.CleanupStyle
import app.talkto.model.ToneRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the person accepted. A null field is left as it is. [enrich] goes with [text] when the recording was heard again. */
data class Refinement(val text: String? = null, val enrich: String? = null, val title: String? = null, val model: String? = null)

@HiltViewModel
class RefineViewModel @Inject constructor(val refiner: Refiner) : ViewModel()

private sealed interface Stage {
    data object Idle : Stage
    data class Working(val what: String) : Stage
    data class Preview(val after: Refinement, val shown: String, val note: String?) : Stage
    data class Failed(val message: String) : Stage
}

/**
 * The AI button's sheet: hear the recording again with another model, tidy the text, or write a title. Each result is shown first;
 * Apply hands it to [onApply] (the note or dictation being refined), and Undo hands back what was there before.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RefineSheet(
    text: String,
    audioPath: String?,
    enrich: String?,
    currentModel: String? = null,
    title: String?,
    canTitle: Boolean,
    canRewrite: Boolean,
    onApply: (Refinement) -> Unit,
    onDismiss: () -> Unit,
    vm: RefineViewModel = hiltViewModel(),
) {
    val refiner = vm.refiner
    val scope = rememberCoroutineScope()
    val models = remember { refiner.models() }
    var model by remember { mutableStateOf(refiner.suggestedModel()) }
    var style by remember { mutableStateOf(CleanupStyle.Polish) }
    var stage by remember { mutableStateOf<Stage>(Stage.Idle) }
    var undo by remember { mutableStateOf<Refinement?>(null) }
    val aiReady = refiner.cleanup.aiReady
    val busy = stage is Stage.Working

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.refine_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)

            if (audioPath != null && canRewrite) {
                Text(stringResource(R.string.refine_hear), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.refine_hear_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    models.forEach { m -> FilterChip(model == m.id, { model = m.id }, { Text(m.name) }, Modifier.testTag("refine-model-${m.id}")) }
                }
                Button({
                    stage = Stage.Working("hear")
                    scope.launch {
                        stage = refiner.hearAgain(audioPath, model).fold(
                            { h -> Stage.Preview(Refinement(h.text, h.enrich, model = model), h.text, null) },
                            { Stage.Failed(it.message ?: "") },
                        )
                    }
                }, Modifier.fillMaxWidth().testTag("refine-hear"), enabled = !busy && models.isNotEmpty()) { Text(stringResource(R.string.refine_hear_go, models.firstOrNull { it.id == model }?.name ?: model)) }
            }

            if (canRewrite) {
                Text(stringResource(R.string.refine_tidy), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(CleanupStyle.Polish, CleanupStyle.Concise, CleanupStyle.Organize, CleanupStyle.Message).forEach { s ->
                        FilterChip(style == s, { style = s }, { Text(s.name) }, Modifier.testTag("refine-style-${s.name}"))
                    }
                }
                if (!aiReady) Text(stringResource(R.string.refine_no_ai), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton({
                    stage = Stage.Working("tidy")
                    scope.launch {
                        val r = refiner.tidy(text, style)
                        stage = if (r.error != null) Stage.Failed(r.error!!) else Stage.Preview(Refinement(text = r.text), r.text, null)
                    }
                }, Modifier.fillMaxWidth().testTag("refine-tidy"), enabled = !busy && aiReady) { Text(stringResource(R.string.refine_tidy_go)) }
            }

            if (canTitle) {
                Text(stringResource(R.string.refine_title_heading), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedButton({
                    stage = Stage.Working("title")
                    scope.launch {
                        val t = refiner.title(text)
                        stage = if (t.isBlank()) Stage.Failed("") else Stage.Preview(Refinement(title = t), t, null)
                    }
                }, Modifier.fillMaxWidth().testTag("refine-title"), enabled = !busy && text.isNotBlank()) { Text(stringResource(R.string.refine_title_go)) }
            }

            when (val s = stage) {
                Stage.Idle -> Unit
                is Stage.Working -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(Modifier.padding(2.dp)); Text(stringResource(R.string.refine_working), Modifier.padding(top = 10.dp)) }
                is Stage.Failed -> Text(s.message.ifBlank { stringResource(R.string.refine_failed) }, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("refine-error"))
                is Stage.Preview -> Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("refine-preview")) {
                    Text(stringResource(R.string.refine_result), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val runs = remember(s.after.enrich) { ToneRuns.of(s.after.enrich) }
                    if (s.after.enrich != null && runs.any { it.tone != null }) ToneRunList(runs, 16.sp, MaterialTheme.colorScheme.onSurface) else Text(s.shown, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            undo = Refinement(text = s.after.text?.let { text }, enrich = s.after.enrich?.let { enrich.orEmpty() }, title = s.after.title?.let { title.orEmpty() }, model = s.after.model?.let { currentModel })
                            onApply(s.after); stage = Stage.Idle
                        }, Modifier.testTag("refine-apply")) { Text(stringResource(R.string.refine_apply)) }
                        TextButton({ stage = Stage.Idle }) { Text(stringResource(R.string.refine_discard)) }
                    }
                }
            }
            undo?.let { u -> TextButton({ onApply(u); undo = null }, Modifier.testTag("refine-undo")) { Text(stringResource(R.string.refine_undo)) } }
        }
    }
}
