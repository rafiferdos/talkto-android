package app.talkto.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.design.GradientWaves
import app.talkto.design.StrandsOrb
import app.talkto.model.FakeVoice
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.model.ToneColors

/** The pretend voice as a state, so the shaders move the way they will while someone is speaking. */
@Composable
private fun rememberFakeLevel(): Float {
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var start = 0L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            if (start == 0L) start = now
            level = FakeVoice.level((now - start) / 1e9)
        }
    }
    return level
}

/** Six palettes, a few tones. */
@Composable
fun StrandsDemo() {
    val level = rememberFakeLevel()
    val tones = listOf(null, "Angry", "Laughing", "Sad", "Excitement", "Whispering")
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0D12)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OrbLook.palettes.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { i, pal ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        StrandsOrb(level, Modifier.size(160.dp), OrbMode.Listening, tones[row * 2 + i], pal)
                        Text(pal.name + (tones[row * 2 + i]?.let { " · $it" } ?: ""), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun WavesDemo(tone: String?) {
    val level = rememberFakeLevel()
    Box(Modifier.fillMaxSize()) {
        GradientWaves(level, Modifier.fillMaxSize(), tint = ToneColors.rgb(tone))
        Text("level %.2f".format(level), color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(24.dp))
    }
}
