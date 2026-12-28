// The orb's motion, the same numbers as OrbDynamics in core/model/Orb.kt (the floating orb uses that one). Pure, so jest tests it.
export type Rgb = [number, number, number];
export type OrbMode = 'idle' | 'listening' | 'thinking';
export type Palette = [Rgb, Rgb, Rgb];
export type OrbState = { time: number; phase: number; level: number; surge: number; intro: number; swirl: number; tint: Rgb; mix: number };
export const rest = (): OrbState => ({ time: 9, phase: 9, level: 0, surge: 0, intro: 1, swirl: 0, tint: [0.36, 1, 0.78], mix: 0 });
export function approach(v: number, to: number, dt: number, tau: number) { 'worklet'; return v + (to - v) * (1 - Math.exp(-dt / tau)); }
export function lerp3(a: Rgb, b: Rgb, t: number): Rgb { 'worklet'; return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t]; }
/** A colour on the loop a, b, c, a; x in turns. */
export function sample(p: Palette, x: number): Rgb {
  'worklet';
  let f = x - Math.floor(x); if (f >= 1) f = 0;
  const s = f * 3, i = Math.floor(s); let t = s - i; t = t * t * (3 - 2 * t);
  return i === 0 ? lerp3(p[0], p[1], t) : i === 1 ? lerp3(p[1], p[2], t) : lerp3(p[2], p[0], t);
}
export function step(s: OrbState, dtRaw: number, mode: OrbMode, raw: number, tone: Rgb | null, speed: number): OrbState {
  'worklet';
  const dt = Math.min(Math.max(Number.isFinite(dtRaw) ? dtRaw : 0, 0), 0.25), r = Number.isFinite(raw) ? raw : 0;
  const want = mode === 'listening' ? Math.sqrt(Math.min(Math.max(r * 3, 0), 1)) : mode === 'thinking' ? 0.38 : 0;
  const level = approach(s.level, want, dt, want > s.level ? 0.04 : 0.25);
  return {
    time: s.time + dt * speed, phase: s.phase + dt * speed * (1 + 1.6 * level), level, surge: approach(s.surge, 0, dt, 0.5), intro: Math.min(1, s.intro + dt / 2.2),
    swirl: approach(s.swirl, mode === 'thinking' ? 1 : 0, dt, 0.4), tint: tone ? lerp3(s.tint, tone, 1 - Math.exp(-dt / 0.35)) : s.tint, mix: approach(s.mix, tone ? 1 : 0, dt, 0.35),
  };
}
/** The uniforms every orb shader takes (OrbShaders.kt). */
export function uniforms(s: OrbState, px: number, p: Palette, glow: number) {
  'worklet';
  const drift = s.time * 0.02 - 0.18, m = s.mix * 0.7;
  return { iResolution: [px, px], iTime: s.time, iPhase: s.phase, iLevel: s.level, iSurge: s.surge, iIntro: s.intro, iSwirl: s.swirl, iGlow: glow, c0: lerp3(sample(p, drift), s.tint, m), c1: lerp3(sample(p, drift + 1 / 3), s.tint, m), c2: lerp3(sample(p, drift + 2 / 3), s.tint, m) };
}
