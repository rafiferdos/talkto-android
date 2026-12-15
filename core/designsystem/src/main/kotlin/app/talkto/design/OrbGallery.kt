package app.talkto.design

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.model.OrbPalette
import app.talkto.model.OrbStyles
import app.talkto.model.Rgb
import com.burkido.kraft.effects.core.EffectTheme
import com.burkido.kraft.effects.orbs.OrbSize
import com.burkido.kraft.effects.orbs.OrbState
import com.burkido.kraft.effects.orbs.ThinkingOrb
import io.androidpoet.mirage.GrainGradient
import io.androidpoet.mirage.GrainGradientShape
import io.androidpoet.mirage.MeshGradient
import io.androidpoet.mirage.Metaballs
import io.androidpoet.mirage.PulsingBorder
import io.androidpoet.mirage.SmokeRing

/** The orb look chosen in Settings > Animation (an [OrbStyles] id). Provided once at the top of each window. */
val LocalOrbStyle = staticCompositionLocalOf { OrbStyles.DEFAULT }

private fun Rgb.c() = Color(r, g, b)
private val Ink = Color(0xFF0B0D14)

/**
 * The talkto orb in whichever look the user chose: our own Strands, one of Mirage's shaders, or one of Kraft's nine "thinking" orbs.
 * Every look takes the same inputs, so it can sit anywhere the Strands orb did: [level] is the microphone level (it swells the orb),
 * [mode] picks Kraft's listening or thinking state, [palette] colours the shader looks. Reduced motion freezes the looks that can be frozen.
 */
@Composable
fun TalktoOrb(
    level: Float,
    modifier: Modifier = Modifier,
    mode: OrbMode = OrbMode.Listening,
    tone: String? = null,
    palette: OrbPalette = OrbLook.paletteOf("siri"),
    pulse: Int = 0,
    animate: Boolean = true,
) {
    val style = OrbStyles.of(LocalOrbStyle.current)
    if (style.id == OrbStyles.DEFAULT || (OrbStyles.needsShader(style) && Build.VERSION.SDK_INT < 33)) {
        StrandsOrb(level, modifier, mode, tone, palette, pulse = pulse, animate = animate)
        return
    }
    val prefs = LocalOrbPrefs.current
    val still = LocalReducedMotion.current || !animate
    val speed = if (still) 0f else prefs.speed
    val swell = 1f + 0.10f * level.coerceIn(0f, 1f) * prefs.glow
    val colors = listOf(palette.a.c(), palette.b.c(), palette.c.c())
    Box(
        modifier.graphicsLayer { scaleX = swell; scaleY = swell }.clip(CircleShape).background(Ink).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
    ) {
        val fill = Modifier.fillMaxSize()
        when (style.id) {
            "metaballs" -> Metaballs(fill, colorBack = Ink, colors = colors, speed = speed)
            "mesh" -> MeshGradient(fill, colors = colors, speed = speed)
            "smoke" -> SmokeRing(fill, colorBack = Ink, colors = colors, speed = speed)
            "pulse" -> PulsingBorder(fill, colorBack = Ink, colors = colors, speed = speed)
            "blob" -> GrainGradient(fill, colorBack = Ink, colors = colors, shape = GrainGradientShape.Blob, speed = speed)
            "sphere" -> GrainGradient(fill, colorBack = Ink, colors = colors, shape = GrainGradientShape.Sphere, speed = speed)
            "ripple" -> GrainGradient(fill, colorBack = Ink, colors = colors, shape = GrainGradientShape.Ripple, speed = speed)
            else -> ThinkingOrb(
                state = when (style.id) {
                    "orbits" -> OrbState.Working; "globe" -> OrbState.Searching; "rubik" -> OrbState.Solving; "wave" -> OrbState.Listening
                    "web" -> OrbState.Connecting; "braid" -> OrbState.Weaving; "ribbon" -> OrbState.Composing; "ring" -> OrbState.Breathing
                    else -> OrbState.Shaping
                },
                modifier = fill, size = OrbSize.S64, theme = EffectTheme.Dark, speed = (speed.toDouble()).coerceAtLeast(0.0001), paused = still, color = palette.a.c(),
            )
        }
    }
}
