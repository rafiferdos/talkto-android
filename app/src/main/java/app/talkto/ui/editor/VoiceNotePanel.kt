package app.talkto.ui.editor

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.design.ToneRunList
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.ToneRuns
import app.talkto.ui.LocalFileStore
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import kotlinx.coroutines.delay

/**
 * A voice note's recording (play button, seek bar) and how it sounded: the words in tone blocks, with each tone's emoji, in the order they were spoken.
 * The same blocks as the live page and the overlay, so the mood language is learned once.
 */
@Composable
fun VoiceNotePanel(audioPath: String?, enrichText: String?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (audioPath != null) Player(audioPath)
        val t = remember(enrichText) { enrichText?.let { AnnotatedTranscript.parse(it) } }
        if (t != null && t.hasAnnotations) {
            val runs = remember(enrichText) { ToneRuns.of(enrichText) }
            Text(stringResource(R.string.voice_how_it_sounded), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            ToneRunList(runs, 18.sp, MaterialTheme.colorScheme.onSurface, Modifier.testTag("tone-runs"))
            t.accent?.let { Text("accent · $it", fontFamily = TalktoMono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else if (enrichText != null) Text(stringResource(R.string.voice_no_tone), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Player(path: String) {
    val file = LocalFileStore.current.let { fs -> remember(path) { runCatching { fs.resolve(path) }.getOrNull() } }
    if (file == null || !file.isFile) return
    val scheme = MaterialTheme.colorScheme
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
    fun clock(ms: Float) = "%d:%02d".format((ms / 1000).toInt() / 60, (ms / 1000).toInt() % 60)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(scheme.surfaceContainerLow).padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(scheme.primary).testTag("play")
                .clickable(onClickLabel = stringResource(if (playing) R.string.player_pause else R.string.player_play)) { player?.let { if (playing) it.pause() else it.start(); playing = !playing } },
            contentAlignment = Alignment.Center,
        ) { Icon(if (playing) Lucide.Pause else Lucide.Play, stringResource(if (playing) R.string.player_pause else R.string.player_play), Modifier.size(20.dp), tint = scheme.onPrimary) }
        Slider(position, { position = it; player?.seekTo(it.toInt()) }, Modifier.weight(1f), valueRange = 0f..length)
        Text(clock(if (playing || position > 0f) position else length), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant)
    }
}
