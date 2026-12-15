package app.talkto.design

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import app.talkto.model.OrbDynamics
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.model.OrbPalette
import app.talkto.model.Rgb

/**
 * Calls [onFrame] with the seconds since the previous frame, once per display frame, and returns a counter to read in a draw block so it redraws.
 * With reduced motion, or when [freeze] is set, it draws two frames (so the picture is settled) and then stops: a frozen picture costs nothing.
 */
@Composable
internal fun frameTick(freeze: Boolean = false, onFrame: (Double) -> Unit): MutableLongState {
    val tick = remember { mutableLongStateOf(0L) }
    val callback = rememberUpdatedState(onFrame)
    val still = LocalReducedMotion.current || freeze
    LaunchedEffect(still) {
        var last = 0L
        var frames = 0
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 0.0 else ((now - last) / 1e9).coerceAtMost(0.1)
                last = now
                callback.value(dt)
                tick.longValue = now
            }
            if (still && ++frames >= 2) break
        }
    }
    return tick
}

/**
 * "Strands": three ribbons of colour twisting inside a glass disc, the phone-assistant listening look.
 * [level] is the raw microphone level (0..1); [tone] tints it toward what the speech model heard; [pulse] plays a short surge when it changes.
 * Square: give it a size. Android 13+ draws it with a shader; older phones get a simpler glow in the same colours.
 */
/** How fast the strands move and how much they glow, 0.5 to 2 (Settings > Animation); every orb follows it unless told otherwise. */
data class OrbPrefs(val speed: Float = 1f, val glow: Float = 1f)

val LocalOrbPrefs = androidx.compose.runtime.staticCompositionLocalOf { OrbPrefs() }

@Composable
fun StrandsOrb(
    level: Float,
    modifier: Modifier = Modifier,
    mode: OrbMode = OrbMode.Listening,
    tone: String? = null,
    palette: OrbPalette = OrbLook.paletteOf("siri"),
    speed: Float = LocalOrbPrefs.current.speed,
    glow: Float = LocalOrbPrefs.current.glow,
    pulse: Int = 0,
    animate: Boolean = true,
) {
    if (Build.VERSION.SDK_INT >= 33) StrandsGpu(level, modifier, mode, tone, palette, speed, glow, pulse, animate)
    else StrandsFallback(level, modifier, palette, animate)
}

private class StrandsState {
    val dyn = OrbDynamics()
    var wave = 0.0
    var time = 0f
}

@RequiresApi(33)
@Composable
private fun StrandsGpu(level: Float, modifier: Modifier, mode: OrbMode, tone: String?, palette: OrbPalette, speed: Float, glow: Float, pulse: Int, animate: Boolean) {
    val reduced = LocalReducedMotion.current || !animate
    val st = remember { StrandsState() }
    val levelNow = rememberUpdatedState(level)
    val modeNow = rememberUpdatedState(mode)
    LaunchedEffect(tone) { st.dyn.setTone(tone) }
    LaunchedEffect(animate) { if (!animate) st.dyn.rest() }
    LaunchedEffect(pulse) { if (pulse > 0) st.dyn.pulse(1f) }
    val tick = frameTick(!animate) { dt ->
        val sp = speed * (if (reduced) 0.25f else 1f)
        st.dyn.step(dt, modeNow.value, levelNow.value, reduced)
        st.wave += dt * sp * (0.9 + 2.6 * st.dyn.level)   // the ribbons run faster the louder you speak, without ever jumping
        st.time += (dt * sp).toFloat()
    }
    Box(
        modifier.drawWithCache {
            val shader = RuntimeShader(STRANDS_AGSL)
            val brush = ShaderBrush(shader)
            onDrawBehind {
                tick.longValue
                val d = st.dyn
                val drift = st.time * 0.025f
                val mix = d.toneMix * 0.7f
                val a = Rgb.lerp(palette.sample(drift), d.tint, mix)
                val b = Rgb.lerp(palette.sample(drift + 1f / 3), d.tint, mix)
                val c = Rgb.lerp(palette.sample(drift + 2f / 3), d.tint, mix)
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform("iTime", st.time)
                shader.setFloatUniform("iPhase", st.wave.toFloat())
                shader.setFloatUniform("iLevel", d.level)
                shader.setFloatUniform("iSurge", d.surge)
                shader.setFloatUniform("iIntro", d.intro)
                shader.setFloatUniform("iSwirl", d.swirl)
                shader.setFloatUniform("iGlow", glow)
                shader.setFloatUniform("c0", a.r, a.g, a.b)
                shader.setFloatUniform("c1", b.r, b.g, b.b)
                shader.setFloatUniform("c2", c.r, c.g, c.b)
                drawRect(brush)
            }
        },
    )
}

/** Android 10 to 12: a glowing disc whose size follows the voice, in the palette's colours. */
@Composable
private fun StrandsFallback(level: Float, modifier: Modifier, palette: OrbPalette, animate: Boolean) {
    val reduced = LocalReducedMotion.current || !animate
    val st = remember { StrandsState() }
    val levelNow = rememberUpdatedState(level)
    val tick = frameTick(!animate) { dt -> st.dyn.step(dt, OrbMode.Listening, levelNow.value, reduced); st.time += dt.toFloat() }
    Canvas(modifier) {
        tick.longValue
        val a = palette.sample(st.time * 0.04f); val b = palette.sample(st.time * 0.04f + 1f / 3)
        val ca = Color(a.r, a.g, a.b); val cb = Color(b.r, b.g, b.b)
        val r = size.minDimension / 2 * (0.6f + 0.4f * st.dyn.level)
        val center = Offset(size.width / 2, size.height / 2)
        drawCircle(Brush.radialGradient(listOf(ca.copy(alpha = 0.55f), cb.copy(alpha = 0.18f), Color.Transparent), center, size.minDimension / 2), radius = size.minDimension / 2)
        drawCircle(Color(0xFF14161C), radius = r * 0.82f, center = center)
        drawCircle(Brush.sweepGradient(listOf(ca, cb, ca), center), radius = r * 0.82f, center = center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.035f))
    }
}

// Ported from the desktop app's own Strands shader (StrandsShader.cs): HLSL to AGSL is renaming (frac -> fract, lerp -> mix, atan2 -> atan).
private const val STRANDS_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iPhase;
uniform float iLevel;
uniform float iSurge;
uniform float iIntro;
uniform float iSwirl;
uniform float iGlow;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;

const float Rd = 0.64;

float sm(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }
float bell(float d, float w) { float x = d / w; return exp(-x * x); }

float3 cycle(float x) {
    float f = fract(x) * 3.0;
    float w0 = max(0.0, 1.0 - min(f, 3.0 - f));
    float w1 = max(0.0, 1.0 - abs(f - 1.0));
    float w2 = max(0.0, 1.0 - abs(f - 2.0));
    return c0 * w0 + c1 * w1 + c2 * w2;
}

float3 shoulder(float3 c) {
    float m = max(c.x, max(c.y, c.z));
    float k = 0.78;
    float scale = 1.0;
    if (m > k) scale = (k + (1.0 - k) * (1.0 - exp(-(m - k) / (1.0 - k)))) / m;
    return c * scale;
}

float3 ribbons(float2 q) {
    float x = clamp(q.x, -1.0, 1.0);
    float e = clamp(1.0 - x * x, 0.0, 1.0);
    float grow = clamp(iIntro * 1.7 - abs(x) * 0.8, 0.0, 1.0);
    float3 white = float3(1.0, 1.0, 1.0);
    float3 sum = float3(0.0, 0.0, 0.0);
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float k = (1.05 + 0.85 * fi) * 3.14159265;
        float g = k * x + iPhase * (1.0 + 0.3 * fi) + fi * 2.1;
        float amp = (0.17 + 0.52 * iLevel + 0.12 * iSurge) * (1.0 - 0.15 * fi);
        float s = sin(g);
        float y = amp * e * s;
        float slope = amp * (-2.0 * x * s + e * k * cos(g));
        float d = (q.y - y) / sqrt(1.0 + slope * slope);
        float w = (0.05 + 0.10 * iLevel + 0.03 * iSurge) * (0.25 + e) * (1.0 + 0.2 * fi);
        float d2 = d * d;
        float band = exp(-d2 / (w * w)) * 0.45 + exp(-d2 / (w * w * 10.0)) * 0.28 * iGlow;
        float thread = exp(-d2 / (w * w * 0.06)) * 0.55;
        float3 col = c0;
        if (i == 1) col = c1;
        if (i == 2) col = c2;
        sum += (col * band + mix(col, white, 0.6) * thread) * (0.5 + 0.5 * e);
    }
    float bloom = exp(-dot(q, q) / 0.09) * (0.04 + 0.45 * iLevel + 0.35 * iSurge) * iGlow;
    sum += (c1 * 0.4 + white * 0.35) * bloom;
    return sum * grow;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / iResolution;
    float2 p = float2((uv.x - 0.5) * 2.0, (0.5 - uv.y) * 2.0);
    float r = length(p);
    float theta = atan(p.y, p.x);
    float2 q = p / Rd;
    float qr = r / Rd;

    float disc = 1.0 - sm(Rd - 0.008, Rd + 0.004, r);
    float s = sm(0.45, 1.0, qr);
    float bodyIn = sm(0.0, 0.3, iIntro);
    float body = disc * (0.40 + 0.20 * s) * bodyIn;
    float3 ink = float3(0.05, 0.06, 0.09) + c1 * 0.04;
    float3 light = float3(0.0, 0.0, 0.0);

    float tilt = -0.22 + iSwirl * 0.55 * sin(iTime * 0.55);
    float ct = cos(tilt);
    float st = sin(tilt);
    float2 qr0 = float2(q.x * ct - q.y * st, q.x * st + q.y * ct);
    float lens = 0.32 * s * s;
    float3 rb = float3(ribbons(qr0 * (1.0 + lens * 0.93)).x, ribbons(qr0 * (1.0 + lens)).y, ribbons(qr0 * (1.0 + lens * 1.07)).z);
    light += rb * disc * (1.0 - sm(0.86, 1.0, qr));

    float3 ring = cycle(theta * 0.15915494 + iTime * 0.04);
    float ringI = (0.55 + 0.75 * iLevel + 0.5 * iSurge) * (0.78 + 0.22 * sin(theta * 2.0 - iTime * 0.8)) * iIntro;
    light += ring * bell(r - (Rd - 0.012), 0.022) * ringI * 0.7 * iGlow;
    light += float3(1.0, 1.0, 1.0) * bell(r - (Rd - 0.004), 0.006) * 0.22 * iIntro;

    float2 pc = q - float2(0.0, -0.62);
    float2 hl = q - float2(-0.38, 0.48);
    float pool = exp(-dot(pc, pc) / 0.38);
    float spec = exp(-(hl.x * hl.x / 0.06 + hl.y * hl.y / 0.012));
    light += (c1 * 0.16 * pool + float3(1.0, 1.0, 1.0) * 0.07 * spec) * disc * iIntro;

    float halo = bell(max(r - Rd, 0.0), 0.10);
    light += ring * halo * 0.30 * iGlow * (0.55 + 0.9 * iLevel + 0.4 * iSurge) * iIntro;

    light = shoulder(light);
    float edge = 1.0 - sm(0.86, 1.0, r);
    light *= edge;
    body *= edge;
    float3 rgb = ink * body + light;
    float a = clamp(body + max(light.x, max(light.y, light.z)), 0.0, 1.0);
    rgb = min(clamp(rgb, 0.0, 1.0), float3(a, a, a));
    return half4(half3(rgb), half(a));
}
"""
