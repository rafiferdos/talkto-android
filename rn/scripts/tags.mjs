// Which controls of the old pages have no place in the new ones yet. Every control of 1.1.4 that a test or a person can touch has a test tag.
// node rn/scripts/tags.mjs --take        once, in phase 1: writes docs/rn/tags-1.1.4.json from the Kotlin files
// node rn/scripts/tags.mjs ui/tasks      after a page is ported: lists the old tags of that folder or file that no file in rn/src (or a native view in rn/) uses
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const root = fileURLToPath(new URL('../../', import.meta.url)), list = root + 'docs/rn/tags-1.1.4.json', base = root + 'app/src/main/java/app/talkto/';
const files = (dir, ext) => readdirSync(dir, { recursive: true, withFileTypes: true }).filter((f) => f.isFile() && ext.test(f.name)).map((f) => (f.parentPath + '/' + f.name).replaceAll('\\', '/'));
if (process.argv[2] === '--take') {
  const all = {};
  for (const f of files(base, /\.kt$/)) {
    const tags = new Set();
    // every "word-word" of a file that sets test tags: they are often handed on to a helper ("format-bold", "drawer-notes")
    const kt = readFileSync(f, 'utf8'); if (kt.includes('testTag')) for (const line of kt.split('\n')) if (!/key = "|label = "|\$\{?[a-z.]+\}?-asr/.test(line) || line.includes('testTag')) for (const [, s] of line.matchAll(/"((?!act-|tpl-)[a-z][a-z0-9]{2,}(?:-[a-z0-9$][^"\s]*)+)"/g)) tags.add(s.replace(/\$.*$/, '*'));
    if (tags.size) all[f.slice(base.replaceAll('\\', '/').length)] = [...tags].sort();
  }
  writeFileSync(list, JSON.stringify(all, null, 1) + '\n'); console.log(`${Object.keys(all).length} files, ${new Set(Object.values(all).flat()).size} tags`);
} else {
  const old = JSON.parse(readFileSync(list, 'utf8')), code = [...files(root + 'rn/src', /\.tsx?$/), ...files(base + 'rn', /\.kt$/)].map((f) => readFileSync(f, 'utf8')).join('\n');
  const want = Object.entries(old).filter(([f]) => f.startsWith(process.argv[2] ?? '')); if (!want.length) { console.error('no old file starts with ' + process.argv[2]); process.exit(2); }
  const missing = want.flatMap(([f, tags]) => tags.filter((t) => !code.includes(t.endsWith('*') ? t.slice(0, -1) : t)).map((t) => `${f}  ${t}`));
  console.log(missing.length ? missing.join('\n') + `\n${missing.length} of ${want.flatMap(([, t]) => t).length} missing` : `all ${want.flatMap(([, t]) => t).length} there`); process.exit(missing.length ? 1 : 0);
}
