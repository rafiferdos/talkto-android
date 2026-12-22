package app.talkto.design

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.talkto.model.OrbDynamics
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.model.OrbPalette
import app.talkto.model.OrbStyles
import app.talkto.model.Rgb
import app.talkto.model.ToneColors
import app.talkto.model.ToneStyle
import io.androidpoet.mirage.GrainGradient
import io.androidpoet.mirage.GrainGradientShape
import io.androidpoet.mirage.MeshGradient
import io.androidpoet.mirage.Metaballs
import io.androidpoet.mirage.PulsingBorder
import io.androidpoet.mirage.SmokeRing

/** How fast the orb moves (0.5 to 2) and how much it glows (0 to 2), from Settings > Animation. */
data class OrbPrefs(val speed: Float = 1f, val glow: Float = 1f)

val LocalOrbPrefs = staticCompositionLocalOf { OrbPrefs() }

/** The orb look chosen in Settings > Animation (an [OrbStyles] id). Provided once at the top of each window. */
val LocalOrbStyle = staticCompositionLocalOf { OrbStyles.DEFAULT }

/** How the tone backgrounds look (a [ToneStyle] theme id), chosen in Settings > Emotion. */
val LocalToneTheme = staticCompositionLocalOf { ToneStyle.HIGHLIGHTER }

/** The palette chosen in Settings > Animation, for every orb that does not pass its own. */
val LocalOrbPalette = staticCompositionLocalOf { OrbLook.paletteOf("siri") }

private fun Rgb.c() = Color(r, g, b)

/** Glow for the Mirage looks, which have none of their own: it scales how saturated and how bright the palette is (1 leaves it as drawn). */
internal fun Color.glowed(glow: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()), hsv)
    hsv[1] = (hsv[1] * (0.4f + 0.6f * glow)).coerceIn(0f, 1f)
    hsv[2] = (hsv[2] * (0.5f + 0.5f * glow)).coerceIn(0f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private val Ink = Color(0xFF0B0D14)

/** The motion of one orb on screen: [OrbDynamics] plus the clocks the shaders read. */
private class OrbState {
    val dyn = OrbDynamics()
    /** Runs faster the louder you speak, without ever jumping. It starts well into the flow, so a parked orb is a full picture. */
    var phase = 9.0
    var time = 9f
}

@Composable
private fun rememberOrb(level: () -> Float, mode: OrbMode, tone: String?, speed: Float, pulse: Int, animate: Boolean): Pair<OrbState, MutableLongState> {
    val reduced = LocalReducedMotion.current || !animate
    val st = remember { OrbState().also { if (!animate) it.dyn.rest() } }
    val levelNow = rememberUpdatedState(level)
    val modeNow = rememberUpdatedState(mode)
    LaunchedEffect(tone) { st.dyn.setTone(tone) }
    LaunchedEffect(animate) { if (!animate) st.dyn.rest() }
    LaunchedEffect(pulse) { if (pulse > 0) st.dyn.pulse(1f) }
    val tick = frameTick(!animate) { dt ->
        val sp = speed * (if (reduced) 0.25f else 1f)
        st.dyn.step(dt, modeNow.value, levelNow.value(), reduced)
        st.phase += dt * sp * (0.9 + 2.6 * st.dyn.level)
        st.time += (dt * sp).toFloat()
    }
    return st to tick
}

/**
 * The talkto orb in whichever look the user chose: one of our own shaders ([OrbShaders]) or one of Mirage's. Square: give it a size.
 * [level] is the microphone level; it is a function because it is read once per frame while drawing, so speaking never recomposes the screen.
 * [mode] says listening, thinking or idle, [tone] tints the colours toward what the speech model heard, [pulse] plays a short surge when it changes.
 * [animate] = false (and reduced motion) draws a still picture that costs nothing. Phones before Android 13 have no shaders and get a plain glow.
 */
@Composable
fun TalktoOrb(
    level: () -> Float,
    modifier: Modifier = Modifier,
    mode: OrbMode = OrbMode.Listening,
    tone: String? = null,
    palette: OrbPalette = LocalOrbPalette.current,
    pulse: Int = 0,
    animate: Boolean = true,
) {
    val style = OrbStyles.of(LocalOrbStyle.current)
    val prefs = LocalOrbPrefs.current
    val (st, tick) = rememberOrb(level, mode, tone, prefs.speed, pulse, animate)
    when {
        Build.VERSION.SDK_INT < 33 -> GlowOrb(st, tick, modifier, palette)
        style.mirage -> MirageOrb(style.id, st, tick, modifier, palette, tone, prefs, animate)
        else -> ShaderOrb(style.id, st, tick, modifier, palette, prefs.glow)
    }
}

@RequiresApi(33)
@Composable
private fun ShaderOrb(id: String, st: OrbState, tick: MutableLongState, modifier: Modifier, palette: OrbPalette, glow: Float) {
    // Compiled once per look and kept: only its numbers change per frame, also while the orb changes size.
    val shader = remember(id) { RuntimeShader(OrbShaders.source(id)!!) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Box(
        modifier.drawBehind {
            tick.longValue
            val d = st.dyn
            val drift = st.time * 0.02f - 0.18f
            val mix = d.toneMix * 0.7f
            fun colour(at: Float) = Rgb.lerp(palette.sample(at), d.tint, mix)
            val a = colour(drift); val b = colour(drift + 1f / 3); val c = colour(drift + 2f / 3)
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", st.time)
            shader.setFloatUniform("iPhase", st.phase.toFloat())
            shader.setFloatUniform("iLevel", d.level)
            shader.setFloatUniform("iSurge", d.surge)
            shader.setFloatUniform("iIntro", d.intro)
            shader.setFloatUniform("iSwirl", d.swirl)
            shader.setFloatUniform("iGlow", glow)
            shader.setFloatUniform("c0", a.r, a.g, a.b)
            shader.setFloatUniform("c1", b.r, b.g, b.b)
            shader.setFloatUniform("c2", c.r, c.g, c.b)
            drawRect(brush)
        },
    )
}

@RequiresApi(33)
@Composable
private fun MirageOrb(id: String, st: OrbState, tick: MutableLongState, modifier: Modifier, palette: OrbPalette, tone: String?, prefs: OrbPrefs, animate: Boolean) {
    val speed = if (LocalReducedMotion.current || !animate) 0f else prefs.speed
    // The tone of the sentence being spoken tints the first colour, as it does on our own looks.
    val toneTint = ToneColors.rgb(tone)?.c()
    val colors = remember(palette, toneTint, prefs.glow) {
        listOf(palette.a.c(), palette.b.c(), palette.c.c()).mapIndexed { i, c -> (if (i == 0 && toneTint != null) androidx.compose.ui.graphics.lerp(c, toneTint, 0.5f) else c).glowed(prefs.glow) }
    }
    Box(
        modifier.graphicsLayer { tick.longValue; val s = 1f + 0.10f * st.dyn.level * prefs.glow; scaleX = s; scaleY = s }
            .clip(CircleShape).background(Ink).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
    ) {
        val fill = Modifier.fillMaxSize()
        when (id) {
            "metaballs" -> Metaballs(fill, colorBack = Ink, colors = colors, speed = speed)
            "mesh" -> MeshGradient(fill, colors = colors, speed = speed)
            "smoke" -> SmokeRing(fill, colorBack = Ink, colors = colors, speed = speed)
            "pulse" -> PulsingBorder(fill, colorBack = Ink, colors = colors, speed = speed)
            "blob" -> GrainGradient(fill, colorBack = Ink, colors = colors, shape = GrainGradientShape.Blob, speed = speed)
            "sphere" -> GrainGradient(fill, colorBack = Ink, colors = colors, shape = GrainGradientShape.Sphere, speed = speed)
            "ripple" -> GrainGradient(fill, colorBack = Ink, colors = colors, shape = GrainGradientShape.Ripple, speed = speed)
        }
    }
}

/** Android 10 to 12, which have no runtime shaders: a lit disc whose rim and glow follow the voice, in the palette's colours. */
@Composable
private fun GlowOrb(st: OrbState, tick: MutableLongState, modifier: Modifier, palette: OrbPalette) {
    Canvas(modifier) {
        tick.longValue
        val a = palette.sample(st.time * 0.04f).c(); val b = palette.sample(st.time * 0.04f + 1f / 3).c(); val c = palette.sample(st.time * 0.04f + 2f / 3).c()
        val half = size.minDimension / 2
        val r = half * (0.74f + 0.06f * st.dyn.level)
        val mid = Offset(size.width / 2, size.height / 2)
        drawCircle(Brush.radialGradient(0.6f to b.copy(alpha = 0.35f + 0.4f * st.dyn.level), 1f to Color.Transparent, center = mid, radius = half), radius = half)
        drawCircle(Brush.linearGradient(listOf(a, b, c), Offset(mid.x - r, mid.y - r), Offset(mid.x + r, mid.y + r)), radius = r, center = mid)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), Offset(mid.x - r * 0.35f, mid.y - r * 0.45f), r * 0.7f), radius = r, center = mid)
        drawCircle(Color.White.copy(alpha = 0.22f), radius = r, center = mid, style = Stroke(width = half * 0.02f))
    }
}
