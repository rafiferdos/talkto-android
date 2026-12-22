package app.talkto.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.talkto.design.GradientWaves
import app.talkto.design.LocalOrbStyle
import app.talkto.design.TalktoOrb
import app.talkto.model.FakeVoice
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.model.OrbStyles
import app.talkto.model.ToneColors

/** The pretend voice as a state, so the shaders move the way they will while someone is speaking. */
@Composable
private fun rememberFakeLevel(): State<Float> {
    val level = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var start = 0L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            if (start == 0L) start = now
            level.floatValue = FakeVoice.level((now - start) / 1e9)
        }
    }
    return level
}

/** Our own looks at the sizes the app uses (dock, bubble, live page): parked, listening, thinking. [only] shows one look large; [loud] fixes the level. */
@Composable
fun OrbDemo(only: String?, palette: String?, tone: String?, loud: Float) {
    val fake = rememberFakeLevel()
    val level = { if (loud >= 0f) loud else fake.value }
    val pal = OrbLook.paletteOf(palette)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (only != null) CompositionLocalProvider(LocalOrbStyle provides only) {
            TalktoOrb(level, Modifier.size(220.dp), tone = tone, palette = pal)
            TalktoOrb(level, Modifier.size(220.dp), OrbMode.Thinking, tone, pal)
            TalktoOrb({ 0f }, Modifier.size(104.dp), palette = pal, animate = false)
        } else OrbStyles.all.filter { !it.mirage }.forEach { s ->
            CompositionLocalProvider(LocalOrbStyle provides s.id) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    TalktoOrb({ 0f }, Modifier.size(44.dp), palette = pal, animate = false)
                    TalktoOrb({ 0f }, Modifier.size(72.dp), palette = pal, animate = false)
                    TalktoOrb(level, Modifier.size(120.dp), tone = tone, palette = pal)
                    TalktoOrb(level, Modifier.size(104.dp), OrbMode.Thinking, tone, pal)
                }
            }
        }
    }
}

@Composable
fun WavesDemo(tone: String?) {
    val level = rememberFakeLevel()
    Box(Modifier.fillMaxSize()) { GradientWaves({ level.value }, Modifier.fillMaxSize(), tint = ToneColors.rgb(tone)) }
}
