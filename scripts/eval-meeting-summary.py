"""Runs the app's own meeting prompts (core/model/src/main/resources/meeting) through a LiteRT-LM model on AMI transcripts and checks every line it cites.
   <venv>/python -I scripts/eval-meeting-summary.py <ami dir> <model.litertlm> <meeting id> <out dir> [parts]
"Valid": the cited line exists in that part. "Supported (words)": at least half of the item's content words, by stem, are in the cited lines or the one before and after.
That is a floor made by counting, not a judgement: read the written file for that."""
import glob, os, re, sys, time
import xml.etree.ElementTree as ET
import litert_lm as lm

ami, model, mid, out = sys.argv[1:5]; parts = int(sys.argv[5]) if len(sys.argv) > 5 else 99
here = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'core', 'model', 'src', 'main', 'resources', 'meeting')
prompt = lambda n: open(os.path.join(here, n), encoding='utf-8').read().replace('{LANGUAGE}', 'English').strip()
NAMES = dict(A='Anna', B='Ben', C='Clara', D='David', E='Emma')
STOP = set('the and that this with have was were will they them their there what when which who for from are not but you your our his her its can could would should about into than then also been being has had one some any all more most very just like said says meeting'.split())
stem = lambda w: re.sub(r"(ing|ed|es|s|ly|er)$", '', w)[:6]
bag = lambda t: {stem(w) for w in re.findall(r"[a-z0-9]{3,}", t.lower()) if w not in STOP}

def lines():
    """The transcript as the app would number it: one line per turn of a speaker, cut at a second of quiet."""
    words = []
    for f in sorted(glob.glob(f'{ami}/manual/words/{mid}.*.words.xml')):
        who = f.split('.')[-3]
        for w in ET.parse(f).getroot():
            if w.tag.endswith('w') and w.get('starttime') and w.get('endtime') and w.text: words.append((float(w.get('starttime')), float(w.get('endtime')), who, w.text, w.get('punc')))
    turns, last = [], {}
    for a, b, who, t, punc in sorted(words, key=lambda x: (x[2], x[0])):
        cur = last.get(who)
        if cur and a - cur[1] < 1.0: cur[1] = b; cur[3] += t if punc else ' ' + t
        else: cur = [a, b, who, t]; last[who] = cur; turns.append(cur)
    return [f'{NAMES[w]}: {t}' for a, b, w, t in sorted(turns) if len(t.split()) > 2]

all_lines = lines(); chunks, cur, n = [], [], 0
for i, l in enumerate(all_lines, 1):
    if n > 1100: chunks.append(cur); cur, n = cur[-2:], sum(len(x[1].split()) for x in cur[-2:])
    cur.append((i, l)); n += len(l.split())
chunks.append(cur); chunks = chunks[:parts]
cache = os.path.abspath(os.path.join(out, 'cache')); os.makedirs(cache, exist_ok=True)
t0 = time.time(); engine = lm.Engine(model, backend=lm.Backend.CPU(thread_count=6), max_num_tokens=4096, cache_dir=cache); load = time.time() - t0

def ask(system, text, limit):
    with engine.create_conversation(messages=[{'role': 'system', 'content': [{'type': 'text', 'text': system}]}], sampler_config=lm.SamplerConfig(top_k=1, temperature=0.0),
                                    thinking_config=lm.ThinkingConfig(enable_thinking=False), max_output_tokens=limit) as c:
        r = c.send_message(text); return ''.join(p.get('text', '') for p in r['content']) if isinstance(r['content'], list) else r['content']

refs = lambda s: [int(x) for x in re.findall(r'\d+', ' '.join(re.findall(r'\[([^\]]*)\]', s)))]
total = valid = words_ok = 0; notes = []; log = []; t0 = time.time()
for c in chunks:
    known = dict(c); s = time.time(); reply = ask(prompt('part.txt'), '\n'.join(f'{i} {l}' for i, l in c), 700)
    log.append(f'--- lines {c[0][0]} to {c[-1][0]}, {time.time() - s:.0f} s\n{reply}\n')
    for item in reply.splitlines():
        if not re.match(r'\W*(DECISION|ACTION|QUESTION|KEY)\W', item): continue
        total += 1; r = refs(item); good = [x for x in r if x in known]; body = re.sub(r'\[[^\]]*\]|^\W*[A-Z]+\W+', '', item)
        if not r or len(good) < len(r): log.append(f'    BAD LINE NUMBER: {item}')
        if not good: continue
        valid += 1; notes.append(item); near = ' '.join(known.get(y, '') for x in good for y in (x - 1, x, x + 1)); w = bag(body)
        if w and len(w & bag(near)) * 2 >= len(w): words_ok += 1
        else: log.append(f'    FEW SHARED WORDS: {item}\n        ' + '\n        '.join(f'{x} {known[x][:200]}' for x in good))
merged = ask(prompt('merge.txt'), '\n'.join(notes), 400) if notes else ''
name = os.path.splitext(os.path.basename(model))[0]; head = f'{name} {mid}: load {load:.0f} s, {len(chunks)} parts in {time.time() - t0:.0f} s; {total} items, {valid} with a valid line, {words_ok} supported by words'
open(os.path.join(out, f'{name}-{mid}.txt'), 'w', encoding='utf-8').write(head + '\n' + '\n'.join(log) + '\n=== merged\n' + merged + '\n\n=== transcript\n' + '\n'.join(f'{i} {l}' for i, l in enumerate(all_lines, 1)))
print(head)
