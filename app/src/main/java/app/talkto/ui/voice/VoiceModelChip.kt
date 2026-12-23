package app.talkto.ui.voice

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.talkto.R
import app.talkto.voice.Failure
import app.talkto.voice.VoiceController

/**
 * One line that says which model is hearing this recording: the user's own pick, the demo voice (no speech engine on this device), or the
 * downloaded model that took over because the pick cannot hear the language. Shown on the live page, the Tasks panel and the bubble panel; tag `voice-model-chip`.
 */
@Composable
fun VoiceModelChip(note: VoiceController.ModelNote?, color: Color, modifier: Modifier = Modifier) {
    if (note == null) return
    val language = stringResource(if (note.language == "bn") R.string.models_language_bn else R.string.models_language_en)
    val text = if (note.demo) stringResource(R.string.voice_model_chip_demo) else if (note.failing) stringResource(R.string.voice_model_chip_failing, note.used) else if (note.only != null) stringResource(R.string.voice_model_chip_only, note.used, note.only) else if (note.wanted == null) stringResource(R.string.voice_model_chip, note.used) else stringResource(R.string.voice_model_chip_fallback, note.used, note.wanted.orEmpty(), language)
    Text(text, modifier.testTag("voice-model-chip").padding(top = 2.dp), color = color, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What a failed recording says, the same words on every surface. */
fun Failure.message(): Int = when (this) {
    Failure.Meeting -> R.string.voice_error_meeting; Failure.Busy -> R.string.voice_error_busy; Failure.TooShort -> R.string.voice_error_short; Failure.Silent -> R.string.voice_error_silent
    Failure.Empty -> R.string.voice_error_empty; Failure.Microphone -> R.string.voice_error_mic; Failure.Engine -> R.string.voice_error_engine; Failure.Language -> R.string.voice_error_language
}
