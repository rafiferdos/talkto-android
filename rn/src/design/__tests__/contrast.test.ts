import { mix } from '../mix';
import { tint } from '../tokens';
// The colours ShellModule sends for the six themes, dark and light, with the default tone colours (read from the running app).
const looks = require('./looks.json') as { theme: string; mode: 'Dark' | 'Light'; card: string; text: string; quiet: string; tones: Record<string, string> }[];
const lum = (h: string) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16) / 255).map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)).reduce((s, c, i) => s + c * [0.2126, 0.7152, 0.0722][i]!, 0);
const contrast = (a: string, b: string) => { const [x, y] = [lum(a), lum(b)].sort((m, n) => n - m); return (x! + 0.05) / (y! + 0.05); };
const cases = looks.flatMap((l) => Object.entries(l.tones).map(([tone, bg]) => [`${l.theme} ${l.mode} ${tone}`, mix(l.card, bg, l.mode === 'Dark' ? tint.dark : tint.light), l.text, l.quiet] as const));
test('12 looks, 13 tones', () => expect(cases).toHaveLength(12 * 13));
test.each(cases)('%s: a tinted card is readable', (_, card, text, quiet) => { expect(contrast(card, text)).toBeGreaterThanOrEqual(4.5); expect(contrast(card, quiet)).toBeGreaterThanOrEqual(4.5); });
