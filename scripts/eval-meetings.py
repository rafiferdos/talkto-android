"""Speaker error on AMI meetings (CC BY 4.0, room microphone Array1-01; audio is never committed).
usage: python -I eval-meetings.py <ami dir with <id>.wav and manual/> <results dir with <system>/<id>.txt> [ids]
A result line is "start -- end speaker_NN" (sherpa-onnx's format). DER as usual: missed + false + wrong speaker over the reference speech, overlap counted, no collar.
AMI's word times run on into the pause after the word, so "missed" is far too high; the number to read is the share of words under the right person."""
import re, sys, glob, os, xml.etree.ElementTree as ET
import numpy as np
from scipy.optimize import linear_sum_assignment

GAP = float(os.environ.get("GAP", "0.3"))

def reference(ami, mid):
    """Words of each person, joined over gaps under half a second."""
    out = {}
    for f in sorted(glob.glob(f'{ami}/manual/words/{mid}.*.words.xml')):
        who = f.split('.')[-3]; seg = []
        for w in ET.parse(f).getroot():
            if not w.tag.endswith('w') or w.get('punc') or not w.get('starttime') or not w.get('endtime'): continue
            a, b = float(w.get('starttime')), float(w.get('endtime'))
            if seg and a - seg[-1][1] < GAP: seg[-1][1] = max(b, seg[-1][1])
            else: seg.append([a, b])
        if seg: out[who] = seg
    return out

def words(ami, mid):
    """(who, middle of the word) for every spoken word."""
    return [(f.split('.')[-3], (float(w.get('starttime')) + float(w.get('endtime'))) / 2) for f in sorted(glob.glob(f'{ami}/manual/words/{mid}.*.words.xml'))
            for w in ET.parse(f).getroot() if w.tag.endswith('w') and not w.get('punc') and w.get('starttime') and w.get('endtime')]

def words_right(spoken, hyp, names):
    """Share of words whose person is the one the system puts there: speaking at that moment, else the nearest turn within a second (what the app does when it cuts turns)."""
    right = lost = 0
    for who, t in spoken:
        near = {s: min(max(a - t, t - b, 0) for a, b in v) for s, v in hyp.items()}; best = min(near.values())
        if best > 1: lost += 1
        elif near.get(names.get(who), 9) <= best: right += 1
    return right / len(spoken), lost / len(spoken)

def grid(segs, n):
    g = np.zeros((len(segs), n), bool)
    for i, s in enumerate(segs):
        for a, b in s: g[i, int(a * 100):int(b * 100)] = True
    return g

def score(ref, hyp, end):
    n = int(end * 100); R, H = grid(list(ref.values()), n), grid(list(hyp.values()), n)
    both = R.astype(np.int32) @ H.T.astype(np.int32); i, j = linear_sum_assignment(-both); hit = both[i, j].sum()
    r, h = R.sum(0), H.sum(0); total = r.sum()
    miss = np.maximum(r - h, 0).sum(); false = np.maximum(h - r, 0).sum(); wrong = np.minimum(r, h).sum() - hit
    names = {list(ref)[a]: list(hyp)[b] for a, b in zip(i, j)}
    return dict(names=names, der=(miss + false + wrong) / total, miss=miss / total, false=false / total, wrong=wrong / total, right=hit / total, people=len(ref), found=len(hyp))

if __name__ == '__main__':
    ami, res = sys.argv[1:3]
    for system in sorted(os.listdir(res)):
        rows = []
        for f in sorted(glob.glob(f'{res}/{system}/*.txt')):
            mid = os.path.basename(f)[:-4]; hyp = {}
            for a, b, s in re.findall(r'([\d.]+) -- ([\d.]+) (speaker_\d+)', open(f, errors='ignore').read()): hyp.setdefault(s, []).append((float(a), float(b)))
            ref = reference(ami, mid)
            if not hyp: print(system, mid, 'no output'); continue
            end = max(b for v in list(ref.values()) + list(hyp.values()) for _, b in v) + 1; r = score(ref, hyp, end); r['words'], r['lost'] = words_right(words(ami, mid), hyp, r['names']); rows.append(r)
            print(f"{system:34} {mid} DER {r['der']:.1%} (missed {r['miss']:.1%}, invented {r['false']:.1%}, wrong person {r['wrong']:.1%}) right person {r['right']:.1%}, {r['found']} of {r['people']} people; WORDS under the right person {r['words']:.1%}, under nobody {r['lost']:.1%}")
        if rows: print(f"{system:34} MEAN    DER {np.mean([r['der'] for r in rows]):.1%}, words right {np.mean([r['words'] for r in rows]):.1%}")
