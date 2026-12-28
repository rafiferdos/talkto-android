import { rest, sample, step, type OrbMode, type Palette } from '../dynamics';
const run = (n: number, mode: OrbMode, raw: number) => { let s = rest(); for (let i = 0; i < n; i++) s = step(s, 0.016, mode, raw, null, 1); return s; };
test('rises fast and falls slowly', () => { const loud = run(15, 'listening', 0.33); expect(loud.level).toBeGreaterThan(0.9); let s = loud; for (let i = 0; i < 10; i++) s = step(s, 0.016, 'idle', 0, null, 1); expect(s.level).toBeGreaterThan(0.4); });
test('a broken number never sticks', () => { const s = step(step(rest(), NaN, 'listening', NaN, null, 1), 0.016, 'listening', 0.2, null, 1); expect(Number.isFinite(s.level) && Number.isFinite(s.time)).toBe(true); });
test('the palette is a loop', () => { const p: Palette = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]; expect(sample(p, 1)).toEqual(sample(p, 0)); expect(sample(p, -1e-17)).toEqual(sample(p, 0)); });
