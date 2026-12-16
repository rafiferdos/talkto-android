package app.talkto.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.model.ModelCatalog
import app.talkto.model.ToneStyle
import app.talkto.refine.Heard
import app.talkto.refine.RefineViewModel
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import kotlinx.coroutines.launch

/** Three small capsules in tone colours: the data glyph for "this model hears tone". 12dp square. */
@Composable
internal fun MiniSpine(modifier: Modifier = Modifier) {
    val cols = listOf("Sad", "Happy", "Angry").map { ToneStyle.of(it)!!.bg.let { c -> Color(c.r, c.g, c.b) } }
    val heights = listOf(0.55f, 1f, 0.75f)
    Canvas(modifier.size(12.dp)) {
        val w = 3.dp.toPx(); val gap = (size.width - 3 * w) / 2
        cols.forEachIndexed { i, c ->
            val h = size.height * heights[i]
            drawRoundRect(c, Offset(i * (w + gap), (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** The model that heard this note, as a small outlined chip (tag `editor-model-chip`); it opens [ModelSheet]. */
@Composable
internal fun ModelChip(modelId: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val info = ModelCatalog.find(modelId)
    val label = info?.name ?: modelId ?: stringResource(R.string.editor_model_unknown)
    val change = stringResource(R.string.editor_model_change)
    Box(modifier.defaultMinSize(minHeight = 48.dp).clickable(role = Role.Button, onClickLabel = change, onClick = onClick).testTag("editor-model-chip"), contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.height(32.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (info?.tones == true) MiniSpine()
            Text(label, fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Icon(Lucide.ChevronDown, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private sealed interface Stage {
    data object Idle : Stage
    data class Listening(val id: String) : Stage
    data class Preview(val id: String, val heard: Heard) : Stage
    data class Failed(val id: String, val message: String) : Stage
}

private fun languageName(code: String) = when (code) { "bn" -> "Bangla"; "en" -> "English"; else -> code }

/**
 * "Hear this again": the downloaded speech models; choosing one listens to the note's recording again, shows what it heard, and Apply hands the new
 * text (plain, formatting reset) to [onApply]. The screen offers Undo afterwards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelSheet(audioPath: String, language: String?, currentModel: String?, onApply: (String, Heard) -> Unit, onDismiss: () -> Unit, vm: RefineViewModel = hiltViewModel()) {
    val refiner = vm.refiner
    val scope = rememberCoroutineScope()
    val models = remember { refiner.models() }
    val lang = language ?: refiner.language
    var stage by remember { mutableStateOf<Stage>(Stage.Idle) }
    val scheme = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = scheme.surfaceContainer, modifier = Modifier.testTag("model-sheet")) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.model_sheet_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            if (models.isEmpty()) Text(stringResource(R.string.model_none), color = scheme.onSurfaceVariant)
            models.forEach { m ->
                val can = m.hears(lang)
                val busy = stage is Stage.Listening
                HorizontalDivider(color = scheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().alpha(if (can) 1f else 0.38f).defaultMinSize(minHeight = 56.dp)
                        .clickable(enabled = can && !busy && m.id != currentModel, role = Role.Button) {
                            stage = Stage.Listening(m.id)
                            scope.launch {
                                stage = refiner.hearAgain(audioPath, m.id, language).fold({ Stage.Preview(m.id, it) }, { Stage.Failed(m.id, it.message.orEmpty()) })
                            }
                        }.padding(vertical = 10.dp).testTag("model-row-${m.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (m.tones) MiniSpine()
                            Text(
                                if (!can) stringResource(R.string.model_cant_hear, languageName(lang)) else stringResource(if (m.tones) R.string.model_senses_tone else R.string.model_plain_text),
                                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text("${m.downloadMb} MB", fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    if (m.id == currentModel) {
                        Icon(Lucide.Check, null, Modifier.size(18.dp), tint = scheme.primary)
                        Text(stringResource(R.string.model_this_note), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                    }
                }
            }
            HorizontalDivider(color = scheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            when (val s = stage) {
                Stage.Idle -> Unit
                is Stage.Listening -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.model_listening), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    // the engine reports no progress while it listens, so the hairline is indeterminate
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                }
                is Stage.Failed -> Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("model-error")) {
                    Text(s.message.ifBlank { stringResource(R.string.model_failed) }, color = scheme.error)
                    TextButton({ stage = Stage.Idle }) { Text(stringResource(R.string.model_try_another)) }
                }
                is Stage.Preview -> Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("model-preview")) {
                    Text(s.heard.text, maxLines = 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.model_formatting_resets), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ onApply(s.id, s.heard); onDismiss() }, Modifier.testTag("model-apply")) { Text(stringResource(R.string.model_apply)) }
                        TextButton({ stage = Stage.Idle }) { Text(stringResource(R.string.model_cancel)) }
                    }
                }
            }
        }
    }
}
