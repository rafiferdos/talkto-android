package app.talkto.design

/**
 * talkto's own orbs, written for this app in AGSL (Android 13+). Each one is [PRELUDE] plus a `shade(p)` that returns premultiplied colour;
 * p runs from -1 to 1 with y up. They all get the same inputs from [app.talkto.model.OrbDynamics]:
 * iTime (seconds), iPhase (time that runs faster the louder you speak), iLevel, iSurge, iIntro, iSwirl (thinking), iGlow, and three colours.
 */
internal object OrbShaders {
    fun source(id: String): String? = bodies[id]?.let { PRELUDE + it + MAIN }

    val ids: Set<String> get() = bodies.keys

    private const val PRELUDE = """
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

float hash(float2 p) {
    float3 q = fract(float3(p.x, p.y, p.x) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm(float2 p) {
    float v = 0.5 * noise(p);
    p = float2(0.8 * p.x - 0.6 * p.y, 0.6 * p.x + 0.8 * p.y) * 2.03 + 7.1;
    v += 0.27 * noise(p);
    p = float2(0.8 * p.x - 0.6 * p.y, 0.6 * p.x + 0.8 * p.y) * 2.01 + 3.7;
    return v + 0.14 * noise(p);
}
float2 turn(float2 p, float a) { float c = cos(a); float s = sin(a); return float2(c * p.x - s * p.y, s * p.x + c * p.y); }
// round the three colours; x in turns
float3 pal(float x) {
    float3 w = 0.5 + 0.5 * cos(6.2831853 * (x - float3(0.0, 0.3333333, 0.6666667)));
    w = w * w;
    return (c0 * w.x + c1 * w.y + c2 * w.z) / (w.x + w.y + w.z);
}
float lum(float3 c) { return max(c.x, max(c.y, c.z)); }
// rolls bright light off instead of clipping it to white
float3 roll(float3 c) { return c / max(1.0, 0.55 + 0.45 * lum(c)); }
"""

    private const val MAIN = """
half4 main(float2 xy) {
    float2 p = float2(xy.x / iResolution.x * 2.0 - 1.0, 1.0 - xy.y / iResolution.y * 2.0);
    float4 o = shade(p);
    o *= 1.0 - smoothstep(0.90, 1.0, length(p));
    o = clamp(o, 0.0, 1.0);
    return half4(half3(min(o.rgb, float3(o.a))), half(o.a));
}
"""

    private val bodies = mapOf(
        // a clear bubble with light held in its rim; the voice makes the light well up toward the middle
        "halo" to """
float4 shade(float2 p) {
    float grow = smoothstep(0.0, 0.55, iIntro);
    float R = 0.80 * mix(0.90, 1.0, grow) + 0.025 * iLevel + 0.02 * iSurge;
    float2 n = p / R;
    float r = length(n);
    float px = 2.5 / iResolution.x;
    float disc = 1.0 - smoothstep(1.0 - 2.0 * px, 1.0 + px, r);
    float2 d = n / max(r, 0.0001);
    float t = iPhase * 0.36;
    float mid = smoothstep(0.0, 0.55, r);                // direction means nothing at the centre
    float2 dr = turn(d, iTime * 0.10 + iSwirl * iTime * 1.1) * mid;
    float swell = 0.5 + 0.5 * sin(dr.x * 2.2 + dr.y * 1.4 + t * 1.5 + 1.2 * sin(dr.y * 2.0 - t));
    float deep = (0.13 + 0.17 * swell + 0.34 * iLevel + 0.12 * iSurge) * (0.8 + 0.35 * noise(n * 2.2 + float2(t, -t)));
    float inside = max(1.0 - r, 0.0);
    float glow = exp(-inside * inside / (deep * deep));
    float core = exp(-inside / (0.035 + 0.03 * iLevel));
    float ang = atan(d.y, d.x) * 0.15915494;
    float3 hue = mix((c0 + c1 + c2) / 3.0, pal(ang + 0.10 * swell + 0.05 * iTime + 0.35 * inside), mid);
    float3 col = float3(0.030, 0.034, 0.060) + pal(0.5 + 0.3 * n.y + 0.03 * iTime) * 0.10;
    col += hue * glow * (0.62 + 0.30 * swell + 0.35 * iLevel) * (0.6 + 0.4 * iGlow);
    col += mix(hue, float3(1.0), 0.65) * core * (0.42 + 0.35 * iLevel);
    float2 h = turn(n - float2(-0.40, 0.60), 0.60);
    col += float3(1.0) * 0.50 * exp(-(h.x * h.x * 16.0 + h.y * h.y * 120.0));
    col = roll(col);
    float o = max(length(p) - R, 0.0);
    float aura = exp(-o * 14.0) * (0.24 + 0.50 * iLevel + 0.3 * iSurge) * iGlow * (1.0 - disc);
    float body = disc * (0.86 + 0.14 * glow);
    return float4(col * disc + hue * aura, max(body, lum(col) * disc) + lum(hue) * aura) * grow;
}
""",
        // a black sun: the disc hides the light and the corona flares with the voice
        "eclipse" to """
float4 shade(float2 p) {
    float grow = smoothstep(0.0, 0.7, iIntro);
    float R = 0.63 - 0.05 * iLevel;
    float r = length(p);
    float2 d = p / max(r, 0.0001);
    float t = iPhase * 0.30;
    float spin = iSwirl * iTime * 0.8;
    float2 dr = turn(d, spin + iTime * 0.04);
    float flare = fbm(dr * 1.9 + float2(t, -t * 0.6) - d * r * 0.9);
    float fine = noise(dr * 5.0 + float2(-t * 1.8, t) - d * r * 2.0);
    float o = max(r - R, 0.0);
    float reach = (0.050 + 0.075 * iLevel + 0.04 * iSurge) * (0.35 + 3.4 * flare * flare) * grow;
    float corona = exp(-o / max(reach, 0.004)) * (0.80 + 0.35 * fine);
    float ang = atan(d.y, d.x) * 0.15915494;
    float3 hue = pal(ang + 0.25 * flare + iTime * 0.03);
    float px = 2.5 / iResolution.x;
    float outside = smoothstep(R - px, R + px, r);
    float w = 0.016 + px;
    float ring = exp(-(r - R) * (r - R) / (w * w));
    float bead = pow(max(dot(d, turn(float2(-0.62, 0.78), -iTime * 0.22 - spin)), 0.0), 22.0);
    float3 light = hue * corona * (0.95 + 0.6 * iLevel) * iGlow * outside;
    light += mix(hue, float3(1.0), 0.55) * ring * (0.65 + 0.35 * iLevel);
    light += float3(1.0) * bead * exp(-abs(r - R) * 20.0) * (0.85 + 0.4 * iSurge);
    float in1 = clamp(r / R, 0.0, 1.0);
    float3 body = float3(0.022, 0.024, 0.038) + hue * 0.30 * pow(in1, 6.0) * (0.55 + iLevel);
    light = roll(light);
    float disc = 1.0 - outside;
    return float4(body * disc + light, disc + lum(light)) * grow;
}
""",
        // mother of pearl in soft daylight: the colour changes with the angle you see it from
        "pearl" to """
float4 shade(float2 p) {
    float grow = smoothstep(0.0, 0.55, iIntro);
    float R = 0.79 * mix(0.90, 1.0, grow) + 0.02 * iLevel + 0.02 * iSurge;
    float2 n = p / R;
    float t = iPhase * 0.34;
    float ang = atan(n.y, n.x);
    n *= 1.0 + 0.030 * iLevel * sin(ang * 3.0 + t * 5.0) + 0.020 * iLevel * sin(ang * 4.0 - t * 6.0);
    float r = length(n);
    float px = 2.5 / iResolution.x;
    float disc = 1.0 - smoothstep(1.0 - 2.0 * px, 1.0 + px, r);
    float z = sqrt(max(1.0 - r * r, 0.0));
    float2 q = turn(n, 0.4 + iSwirl * iTime * 0.8) * mix(1.3, 0.8, z);
    q += 0.42 * sin(q.yx * 2.1 + float2(t, -t * 0.8));
    q += 0.24 * sin(q.yx * 3.4 + float2(-t * 0.7, t * 1.1) + 1.7);
    float film = 0.34 * q.x + 0.26 * q.y + 0.55 * z + 0.025 * iTime + 0.18 * iLevel * sin(q.x * 3.0 + t * 2.0);
    float3 tint = pal(film);
    float3 white = float3(0.985, 0.975, 1.0);
    float3 L = normalize(float3(-0.48, 0.70, 0.66));
    float ndl = dot(float3(n, z), L);
    float lit = smoothstep(-0.55, 1.0, ndl);
    float edge = pow(1.0 - z, 1.6);
    float3 skin = mix(white, tint, clamp(0.26 + 0.50 * edge + 0.25 * iLevel, 0.0, 0.9));
    float3 shadow = mix(pal(film + 0.36), float3(0.20, 0.20, 0.34), 0.45) * 0.52;
    float3 col = mix(shadow, skin, lit);
    col += tint * 0.22 * edge * iGlow * (1.0 - lit);                 // light bounced back into the dark side
    float2 h = n - float2(-0.33, 0.48);
    col += white * (0.50 * exp(-dot(h, h) * 34.0) + 0.10 * exp(-dot(h, h) * 5.0));
    col = min(col, float3(1.0));
    float o = max(length(p) - R, 0.0);
    float3 a = pal(ang * 0.15915494 + iTime * 0.04) * exp(-o * 14.0) * (0.12 + 0.45 * iLevel + 0.3 * iSurge) * iGlow * (1.0 - disc);
    return float4(col * disc + a, disc + lum(a)) * grow;
}
""",
        // liquid that holds together in silence and pulls apart into drops as you speak
        "droplet" to """
float field(float2 p, float t, float open) {
    float f = 0.085 / (dot(p, p) + 0.02);
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float a = k * 1.5707963 + t * 0.55 + 0.45 * sin(t * 0.7 + k * 1.7);
        float2 v = p - float2(cos(a), sin(a)) * open * (0.86 + 0.14 * sin(t * 1.3 + k * 1.9));
        f += (0.050 + 0.007 * k) / (dot(v, v) + 0.012);
    }
    return f;
}
float4 shade(float2 p) {
    float grow = smoothstep(0.0, 0.6, iIntro);
    float t = iPhase * 0.75 + iSwirl * iTime * 1.2;
    float open = (0.24 + 0.36 * iLevel + 0.10 * iSurge + 0.24 * iSwirl) * grow;
    float cut = 1.0 + (1.0 - grow) * 2.0;
    float f = field(p, t, open);
    float e = 0.012;
    float2 g = float2(field(p + float2(e, 0.0), t, open) - f, field(p + float2(0.0, e), t, open) - f) / e;
    float gl = max(length(g), 0.02);
    float s = (f - cut) / gl;                            // about the distance to the edge
    float px = 2.5 / iResolution.x;
    float body = smoothstep(-px, px, s);
    float h = 1.0 - exp(-max(f - cut, 0.0) * 1.1);
    float3 n = normalize(float3(-g / gl * (1.0 - h) * 1.2, 0.28 + h));
    float where = 0.30 * p.x - 0.36 * p.y + 0.10 * sin(p.x * 3.0 + t) + 0.03 * iTime;
    float3 base = pal(where);
    float3 L = normalize(float3(-0.45, 0.75, 0.65));
    float lit = clamp(dot(n, L), 0.0, 1.0);
    float rim = pow(1.0 - clamp(n.z, 0.0, 1.0), 2.0);
    float3 col = base * (0.26 + 0.78 * lit) + pal(where + 0.33) * 0.55 * rim * iGlow;
    float sp = clamp(dot(n, normalize(L + float3(0.0, 0.0, 1.0))), 0.0, 1.0);
    col += float3(1.0) * (0.75 * pow(sp, 60.0) + 0.16 * pow(sp, 9.0));
    col = roll(col * (1.0 + 0.25 * iLevel + 0.3 * iSurge));
    float3 a = base * exp(min(s, 0.0) * 12.0) * (0.18 + 0.35 * iLevel + 0.25 * iSurge) * iGlow * (1.0 - body);
    return float4(col * body + a, body + lum(a)) * grow;
}
""",
        // heat rising in a round window: dark at the top, white-hot at the bottom, higher the louder you speak
        "ember" to """
float4 shade(float2 p) {
    float grow = smoothstep(0.0, 0.55, iIntro);
    float R = 0.79 * mix(0.90, 1.0, grow) + 0.025 * iLevel + 0.02 * iSurge;
    float2 n = turn(p / R, iSwirl * iTime * 0.9);
    float r = length(p) / R;
    float px = 2.5 / iResolution.x;
    float disc = 1.0 - smoothstep(1.0 - 2.0 * px, 1.0 + px, r);
    float t = iPhase * 0.42;
    float2 q = n;
    q.x += 0.22 * sin(q.y * 2.6 - t * 1.6) + 0.10 * sin(q.y * 5.0 - t * 2.6 + 1.0);
    float a = noise(float2(q.x * 1.7, q.y * 1.1 - t * 1.1) + 3.0);
    float b = noise(float2(q.x * 2.9 + a, q.y * 1.7 - t * 1.8) + 11.0);
    float heat = 0.44 - 0.62 * n.y + 0.55 * (a - 0.5) + 0.32 * (b - 0.5) + 0.42 * iLevel + 0.2 * iSurge;
    float drift = 0.03 * iTime + 0.12 * n.x;
    float3 dark = pal(0.66 + drift) * 0.16 + float3(0.02, 0.02, 0.04);
    float3 mid = pal(0.52 + drift);
    float3 hot = pal(0.10 + drift);
    float3 col = mix(dark, mid * 0.85, smoothstep(0.02, 0.48, heat));
    col = mix(col, hot, smoothstep(0.38, 0.82, heat));
    col = mix(col, mix(hot, float3(1.0), 0.80), smoothstep(0.74, 1.22, heat));
    float z = sqrt(max(1.0 - r * r, 0.0));
    float ang = atan(p.y, p.x) * 0.15915494;
    col += pal(ang + iTime * 0.04) * pow(1.0 - z, 3.0) * 0.45 * iGlow;
    col = roll(col);
    float o = max(length(p) - R, 0.0);
    float3 aura = mix(mid, hot, 0.5 - 0.5 * n.y) * exp(-o * 13.0) * (0.22 + 0.5 * iLevel + 0.3 * iSurge) * iGlow * (1.0 - disc);
    return float4(col * disc + aura, disc + lum(aura)) * grow;
}
""",
    )
}
