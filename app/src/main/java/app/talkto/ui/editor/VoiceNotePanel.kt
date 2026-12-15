package app.talkto.ui.editor

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.design.ToneText
import app.talkto.model.AnnotatedTranscript
import app.talkto.ui.LocalFileStore
import kotlinx.coroutines.delay

/** A voice note's recording with a play button and a seek bar (polled every 250 ms), and the annotated transcript beneath. */
@Composable
fun VoiceNotePanel(audioPath: String?, enrichText: String?, plainBody: String, text: Color, secondary: Color, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (audioPath != null) Player(audioPath, text, secondary)
        val t = remember(enrichText) { enrichText?.let { AnnotatedTranscript.parse(it) } }
        if (t != null && t.hasAnnotations) ToneText(t, text, secondary)
        else if (enrichText != null) Text(stringResource(R.string.voice_no_tone), style = MaterialTheme.typography.bodySmall, color = secondary)
    }
}

@Composable
private fun Player(path: String, text: Color, secondary: Color) {
    val file = LocalFileStore.current.let { fs -> remember(path) { runCatching { fs.resolve(path) }.getOrNull() } }
    if (file == null || !file.isFile) return
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var length by remember { mutableFloatStateOf(1f) }
    DisposableEffect(file) {
        val p = MediaPlayer().apply {
            setDataSource(file.absolutePath); prepare(); length = duration.toFloat().coerceAtLeast(1f)
            setOnCompletionListener { playing = false; position = 0f; seekTo(0) }
        }
        player = p
        onDispose { p.release(); player = null }
    }
    LaunchedEffect(playing) { while (playing) { position = player?.currentPosition?.toFloat() ?: 0f; delay(250) } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalIconButton({ player?.let { if (playing) it.pause() else it.start(); playing = !playing } }, Modifier.testTag("play")) {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(if (playing) R.string.player_pause else R.string.player_play))
        }
        Slider(position, { position = it; player?.seekTo(it.toInt()) }, Modifier.weight(1f), valueRange = 0f..length)
        Text("%d:%02d".format((length / 1000).toInt() / 60, (length / 1000).toInt() % 60), style = MaterialTheme.typography.labelMedium, color = secondary)
    }
}
