package app.talkto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.LocalToneTheme
import app.talkto.design.ToneParagraph
import app.talkto.design.ToneSpan

/**
 * Settings > Emotion: whether tones show at all, how sure the app must be of one before it colours words, and how the colours look.
 * The preview is a real [ToneParagraph], so each change is seen where it will be used.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmotionControls(settings: SettingsRepository) {
    var show by remember { mutableStateOf(settings.toneShow) }
    var sensitivity by remember { mutableStateOf(settings.toneSensitivity) }
    val theme by settings.toneTheme.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.emotion_body), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.emotion_show), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(show, { show = it; settings.toneShow = it }, Modifier.testTag("emotion-show"))
        }
        if (show) {
            Text(stringResource(R.string.emotion_sensitivity), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("strict" to R.string.emotion_strict, "balanced" to R.string.emotion_balanced, "everything" to R.string.emotion_everything).forEachIndexed { i, (id, label) ->
                    SegmentedButton(sensitivity == id, { sensitivity = id; settings.toneSensitivity = id }, SegmentedButtonDefaults.itemShape(i, 3), modifier = Modifier.testTag("emotion-$id")) { Text(stringResource(label)) }
                }
            }
            Text(stringResource(R.string.emotion_sensitivity_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.emotion_colours), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("highlighter" to R.string.emotion_highlighter, "deep" to R.string.emotion_deep, "chalk" to R.string.emotion_chalk).forEach { (id, label) ->
                    FilterChip(theme == id, { settings.setToneTheme(id) }, { Text(stringResource(label)) }, Modifier.testTag("tone-theme-$id"))
                }
            }
            CompositionLocalProvider(LocalToneTheme provides theme) {
                ToneParagraph(
                    listOf(
                        ToneSpan(stringResource(R.string.emotion_sample_1), null), ToneSpan(stringResource(R.string.emotion_sample_2), "Excitement"),
                        ToneSpan(stringResource(R.string.emotion_sample_3), null), ToneSpan(stringResource(R.string.emotion_sample_4), "Sad"),
                    ),
                    18.sp, MaterialTheme.colorScheme.onBackground, Modifier.padding(top = 14.dp).testTag("emotion-preview"), animate = false,
                )
            }
        }
    }
}
