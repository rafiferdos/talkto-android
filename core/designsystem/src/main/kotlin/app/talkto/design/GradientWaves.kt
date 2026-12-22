package app.talkto.design

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import app.talkto.model.OrbLook
import app.talkto.model.OrbPalette
import app.talkto.model.Rgb
import app.talkto.model.ToneColors
import kotlin.math.exp
import kotlin.math.sin

/**
 * Satin waves rolling in from a hazy horizon, drawn full screen on a dark ink. They swell with the voice ([level], raw 0..1) and the
 * light drifts toward [tint] (the colour of the sentence being spoken) when there is one. Android 13+ draws it with a shader;
 * older phones get layered sine waves in the same colours.
 *
 * An original design: the sheet is a sum of three travelling sines seen in perspective, found per pixel by a few fixed-point steps,
 * lit by a low sun behind the horizon and fogged into it. (The look is the one called "gradient waves"; none of any library's code is used.)
 */
@Composable
fun GradientWaves(
    level: () -> Float,
    modifier: Modifier = Modifier,
    tint: Rgb? = null,
    palette: OrbPalette = OrbLook.paletteOf("ocean"),
    speed: Float = 1f,
    /** Laid over the waves in the same small picture, so darkening them for text does not cost a second full-screen pass. */
    shade: Brush? = null,
) {
    if (Build.VERSION.SDK_INT >= 33) WavesGpu(level, modifier, tint, palette, speed, shade) else WavesFallback(level, modifier, tint, palette, speed, shade)
}

private class WavesState {
    var time = 0f
    var amp = 0f
    var intro = 0f
    var mix = 0f
    var tint = Rgb(0.4f, 0.8f, 1f)

    fun step(dt: Double, level: Float, target: Rgb?, speed: Float, reduced: Boolean) {
        val raw = if (level.isFinite()) level else 0f
        val want = Math.sqrt((raw * 3f).coerceIn(0f, 1f).toDouble()).toFloat() * (if (reduced) 0.3f else 1f)
        amp += (want - amp) * (1f - exp(-dt / (if (want > amp) 0.05 else 0.4)).toFloat())
        intro = if (reduced) 1f else minOf(1f, intro + (dt / 2.4).toFloat())
        time += (dt * speed * (if (reduced) 0.25 else 1.0) * (1.0 + 1.6 * amp)).toFloat()   // louder, faster, and never a jump
        val k = 1f - exp(-dt / 0.5).toFloat()
        if (target != null) { tint = Rgb.lerp(tint, target, if (mix < 0.05f) 1f else k); mix += (1f - mix) * k } else mix += (0f - mix) * k
    }
}

private fun WavesState.colours(palette: OrbPalette): Triple<Rgb, Rgb, Rgb> {
    val drift = time * 0.012f
    val m = mix * 0.85f
    val horizon = Rgb.lerp(palette.sample(drift), tint, m)
    val wave = Rgb.lerp(palette.sample(drift + 1f / 3), tint, m)
    val crest = Rgb.lerp(Rgb.lerp(palette.sample(drift + 2f / 3), tint, m), Rgb(1f, 1f, 1f), 0.55f)
    return Triple(horizon, wave, crest)
}

@RequiresApi(33)
@Composable
private fun WavesGpu(level: () -> Float, modifier: Modifier, tint: Rgb?, palette: OrbPalette, speed: Float, shade: Brush?) {
    val reduced = LocalReducedMotion.current
    val st = remember { WavesState() }
    val levelNow = rememberUpdatedState(level)
    val tintNow = rememberUpdatedState(tint)
    val tick = frameTick(gapMs = 14) { dt -> st.step(dt, levelNow.value(), tintNow.value, speed, reduced) }
    val shader = remember { RuntimeShader(WAVES_AGSL) }
    val brush = remember { ShaderBrush(shader) }
    Box(
        modifier.lowRes(3).drawBehind {
            tick.longValue
            val (h, w, c) = st.colours(palette)
            val ink = ToneColors.INK
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", st.time)
            shader.setFloatUniform("iLevel", st.amp)
            shader.setFloatUniform("iIntro", st.intro)
            shader.setFloatUniform("cHorizon", h.r, h.g, h.b)
            shader.setFloatUniform("cWave", w.r, w.g, w.b)
            shader.setFloatUniform("cCrest", c.r, c.g, c.b)
            shader.setFloatUniform("cBg", ink.r, ink.g, ink.b)
            drawRect(brush)
            if (shade != null) drawRect(shade)
        },
    )
}

/**
 * Draws what follows at 1/[by] of its size into its own texture, which the GPU stretches back: a full-screen shader then costs 1/[by]² of the pixels.
 * Only for soft pictures with no edges or text, like the waves, which also lie under a dark scrim.
 */
private fun Modifier.lowRes(by: Int): Modifier = layout { m, c ->
    val small = m.measure(Constraints.fixed((c.maxWidth + by - 1) / by, (c.maxHeight + by - 1) / by))
    layout(c.maxWidth, c.maxHeight) {
        small.placeWithLayer(0, 0) {
            scaleX = by.toFloat(); scaleY = by.toFloat(); transformOrigin = TransformOrigin(0f, 0f); compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

@Composable
private fun WavesFallback(level: () -> Float, modifier: Modifier, tint: Rgb?, palette: OrbPalette, speed: Float, shade: Brush?) {
    val reduced = LocalReducedMotion.current
    val st = remember { WavesState() }
    val levelNow = rememberUpdatedState(level)
    val tintNow = rememberUpdatedState(tint)
    val tick = frameTick(gapMs = 14) { dt -> st.step(dt, levelNow.value(), tintNow.value, speed, reduced) }
    Canvas(modifier) {
        tick.longValue
        val (h, w, c) = st.colours(palette)
        val ink = ToneColors.INK
        val horizon = Color(h.r, h.g, h.b); val wave = Color(w.r, w.g, w.b); val crest = Color(c.r, c.g, c.b)
        drawRect(Brush.verticalGradient(0f to Color(ink.r, ink.g, ink.b), 0.4f to horizon.copy(alpha = 0.8f), 1f to Color(ink.r, ink.g, ink.b)))
        for (layer in 0 until 4) {
            val y0 = size.height * (0.46f + 0.12f * layer)
            val path = Path().apply {
                moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width + 12f) {
                    val a = (10f + 26f * st.amp) * (1f + layer * 0.45f)
                    lineTo(x, y0 + a * sin(x / size.width * 6.0 + st.time * (0.8f + layer * 0.3f) + layer).toFloat())
                    x += 12f
                }
                lineTo(size.width, size.height); close()
            }
            drawPath(path, Brush.verticalGradient(listOf(crest.copy(alpha = 0.55f), wave.copy(alpha = 0.35f), Color.Transparent), startY = y0, endY = size.height))
        }
        if (shade != null) drawRect(shade)
    }
}

private const val WAVES_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iLevel;
uniform float iIntro;
uniform float3 cHorizon;
uniform float3 cWave;
uniform float3 cCrest;
uniform float3 cBg;

const float HORIZON = 0.38;   // where the horizon sits, as a fraction of the height from the top
const float CAM = 6.0;        // camera height above the still water
const float FOCAL = 0.9;

float hash21(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

// height (x) and slope (y = d/dX, z = d/dZ) of the sheet at ground position (X, Z)
float3 sheet(float X, float Z, float amp) {
    float t = iTime;
    float swell = 1.4 * sin(0.09 * Z + 0.17 * t);
    float a1 = 0.55 * X + 0.40 * Z - 0.90 * t + swell;
    float a2 = -0.30 * X + 0.85 * Z - 1.30 * t;
    float a3 = 1.05 * X - 0.18 * Z + 0.60 * t;
    float s1 = sin(a1); float s2 = sin(a2); float s3 = sin(a3);
    float c1 = cos(a1); float c2 = cos(a2); float c3 = cos(a3);
    float dSwell = 1.4 * 0.09 * cos(0.09 * Z + 0.17 * t);
    float h = amp * (0.62 * s1 + 0.30 * s2 + 0.10 * s3);
    float dX = amp * (0.62 * 0.55 * c1 - 0.30 * 0.30 * c2 + 0.10 * 1.05 * c3);
    float dZ = amp * (0.62 * (0.40 + dSwell) * c1 + 0.30 * 0.85 * c2 - 0.10 * 0.18 * c3);
    return float3(h, dX, dZ);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / iResolution.y;
    float sx = uv.x - 0.5 * iResolution.x / iResolution.y;
    float sy = uv.y - HORIZON;
    float intro = smoothstep(0.0, 1.0, iIntro);
    float3 col;
    float3 haze = mix(cBg, cHorizon, 0.55);

    if (sy <= 0.0) {
        float up = -sy;
        col = mix(cBg, cHorizon, 0.55 * exp(-up * 3.0));
        col += cCrest * 0.10 * exp(-up * 14.0) * exp(-sx * sx * 4.0);
    } else {
        sy = max(sy, 0.003);
        float amp = (0.40 + 1.2 * iLevel) * intro;
        float h = 0.0;
        float Z = FOCAL * CAM / sy;
        float X = sx * Z / FOCAL;
        float3 f = float3(0.0, 0.0, 0.0);
        for (int i = 0; i < 4; i++) {
            f = sheet(X, Z, amp / (1.0 + Z * 0.03));
            h = f.x;
            Z = FOCAL * (CAM - h) / sy;
            X = sx * Z / FOCAL;
        }
        f = sheet(X, Z, amp / (1.0 + Z * 0.03));
        h = f.x;
        float3 n = normalize(float3(-f.y, 1.0, -f.z));
        float3 toCam = normalize(float3(-X, CAM - h, -Z));
        float3 sun = normalize(float3(0.15, 0.45, 0.88));
        float lit = clamp(dot(n, sun) * 0.5 + 0.5, 0.0, 1.0);
        lit = lit * lit * (3.0 - 2.0 * lit);
        float spec = pow(clamp(dot(n, normalize(sun + toCam)), 0.0, 1.0), 60.0);
        float rim = pow(1.0 - clamp(dot(n, toCam), 0.0, 1.0), 3.0);
        float crest = clamp(h / max(amp, 0.001) * 0.5 + 0.5, 0.0, 1.0);
        float3 body = mix(cWave * 0.42, cCrest, smoothstep(0.55, 1.0, crest) * 0.40);
        col = mix(cHorizon * 0.06, body, pow(lit, 1.7));
        col += cCrest * spec * 0.85;
        col = mix(col, cHorizon, rim * 0.14);
        float fog = 1.0 - exp(-Z * 0.011);
        col = mix(col, haze, smoothstep(0.0, 1.0, fog));
    }

    float2 c = (fragCoord / iResolution) - 0.5;
    col *= 1.0 - 0.45 * dot(c, c);
    col = mix(cBg, col, 0.35 + 0.65 * intro);
    col += (hash21(fragCoord + fract(iTime) * 64.0) - 0.5) * 0.022;
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""
