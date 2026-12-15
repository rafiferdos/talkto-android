package app.talkto.ui.voice

import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Square
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.StrandsOrb
import app.talkto.model.OrbMode
import app.talkto.voice.Failure
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import javax.inject.Inject

@HiltViewModel
class VoiceViewModel @Inject constructor(private val controller: VoiceController) : ViewModel() {
    val state = controller.state
    fun start(appendTo: Long? = null) = controller.requestStart(appendTo)
    fun stop() = controller.stop()
    fun acknowledge() = controller.acknowledge()
}

/** Starts a voice note after asking for the microphone (and notifications) if needed. Call it for a new note, or [append] to continue one. */
class VoiceStarter(private val go: (Long?) -> Unit) {
    operator fun invoke() = go(null)
    fun append(noteId: Long) = go(noteId)
}

@Composable
fun rememberVoiceStarter(vm: VoiceViewModel = hiltViewModel()): VoiceStarter {
    var target by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.RECORD_AUDIO] == true) vm.start(target)
    }
    val context = LocalContext.current
    return VoiceStarter { appendTo ->
        target = appendTo
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { context.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (Manifest.permission.RECORD_AUDIO in needed || needed.isNotEmpty() && Build.VERSION.SDK_INT >= 33) ask.launch(needed.toTypedArray()) else vm.start(appendTo)
    }
}

/** The recording card and the result messages, drawn over whatever screen is open. */
@Composable
fun VoiceHost(onOpenNote: (Long) -> Unit, onOpenModels: () -> Unit, modifier: Modifier = Modifier, onLivePage: Boolean = false, onOpenLive: () -> Unit = {}, vm: VoiceViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        when (val s = state) {
            is VoiceState.Recording -> if (!onLivePage) Card(onOpenLive) {
                StrandsOrb(s.level, Modifier.size(56.dp), mode = if (s.paused) OrbMode.Idle else OrbMode.Listening)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (s.paused) R.string.live_paused else R.string.voice_listening), style = MaterialTheme.typography.titleMedium)
                    Text("%d:%02d".format(s.seconds / 60, s.seconds % 60), style = MaterialTheme.typography.bodyMedium, color = if (s.seconds >= 570) Color(0xFFB36B00) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledIconButton(vm::stop, Modifier.testTag("voice-stop")) { Icon(Lucide.Square, stringResource(R.string.voice_stop)) }
            }
            VoiceState.Transcribing -> if (!onLivePage) Card(onOpenLive) {
                CircularProgressIndicator(Modifier.size(32.dp))
                Text(stringResource(R.string.voice_transcribing), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
            is VoiceState.Done -> Message(
                if (s.tone != null) stringResource(R.string.voice_saved_tone, s.tone) else stringResource(R.string.voice_saved),
                stringResource(R.string.voice_open), { vm.acknowledge(); onOpenNote(s.noteId) }, vm::acknowledge,
            )
            is VoiceState.Failed -> Message(
                stringResource(when (s.kind) { Failure.TooShort -> R.string.voice_error_short; Failure.Silent -> R.string.voice_error_silent; Failure.Empty -> R.string.voice_error_empty; Failure.Microphone -> R.string.voice_error_mic; Failure.Engine -> R.string.voice_error_mic }),
                stringResource(R.string.voice_dismiss), vm::acknowledge, vm::acknowledge,
            )
            VoiceState.NoModel -> Message(stringResource(R.string.voice_no_model), stringResource(R.string.voice_no_model_action), { vm.acknowledge(); onOpenModels() }, vm::acknowledge)
            VoiceState.Idle -> Unit
        }
    }
}

@Composable
private fun Card(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth().testTag("voice-card").clickable(onClickLabel = stringResource(R.string.live_return), onClick = onClick), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHighest, tonalElevation = 6.dp, shadowElevation = 6.dp,
) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), content = content) }

@Composable
private fun Message(text: String, action: String, onAction: () -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(text) { delay(6_000); onDismiss() }
    Surface(Modifier.fillMaxWidth().testTag("voice-message"), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.inverseSurface) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
            TextButton(onAction) { Text(action, color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}
