// The app's words live in one place, strings.xml (the keyboard, the orb and the notifications use them too). This turns them into rn/src/strings.ts.
// Run: node rn/scripts/strings.mjs            Check only: node rn/scripts/strings.mjs --check
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const at = (p) => fileURLToPath(new URL(p, import.meta.url));
const xml = readFileSync(at('../../app/src/main/res/values/strings.xml'), 'utf8').replace(/<!--[\s\S]*?-->/g, '');
const text = (s) => s.replace(/<\/?[a-z][^>]*>/g, '').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&amp;/g, '&').replace(/\\u([0-9a-fA-F]{4})/g, (_, h) => String.fromCharCode(parseInt(h, 16))).replace(/\\n/g, '\n').replace(/\\(['"@?\\])/g, '$1');
const strings = [...xml.matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)].map(([, k, v]) => [k, text(v)]);
const plurals = [...xml.matchAll(/<plurals name="([^"]+)"[^>]*>([\s\S]*?)<\/plurals>/g)].map(([, k, v]) => [k, Object.fromEntries([...v.matchAll(/<item quantity="([^"]+)">([\s\S]*?)<\/item>/g)].map(([, q, t]) => [q, text(t)]))]);
const out = `// Made by rn/scripts/strings.mjs from strings.xml. Do not edit.
export const S = ${JSON.stringify(Object.fromEntries(strings), null, 2)} as const;
export const P = ${JSON.stringify(Object.fromEntries(plurals), null, 2)} as const;
/** fmt(S.voice_saved_tone, 'Happy') */
export function fmt(s: string, ...args: (string | number)[]) { let i = 0; return s.replace(/%(?:(\\d+)\\$)?(\\.\\d+)?([sdf])|%%/g, (m, n, p, k) => m === '%%' ? '%' : k === 'f' && p ? Number(args[n ? +n - 1 : i++]).toFixed(+p.slice(1)) : String(args[n ? +n - 1 : i++])); }
/** plural(P.selected_count, 3) */
export function plural(p: { one?: string; other: string }, n: number, ...args: (string | number)[]) { return fmt(n === 1 && p.one ? p.one : p.other, ...(args.length ? args : [n])); }
`;
if (process.argv.includes('--check')) { if (readFileSync(at('../src/strings.ts'), 'utf8') !== out) { console.error('rn/src/strings.ts is old: run node rn/scripts/strings.mjs'); process.exit(1); } }
else writeFileSync(at('../src/strings.ts'), out);
console.log(`${strings.length} strings, ${plurals.length} plurals`);
