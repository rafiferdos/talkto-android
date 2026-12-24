import sys,pickle,json,re,numpy as np,jiwer; from asr import M,gain; from gate import hush
mid=sys.argv[1]; m=M(mid); X=pickle.load(open('m3.pkl','rb')); nz=lambda s: re.sub(r"[^a-z0-9' ]",' ',s.lower()).split(); T=json.load(open('ex.json')); res={}; ref={}
for g,i,q,x,z in X:
    if g=='mix-hush': ref[i]=nz(m(gain(x)))
for g,i,q,x,z in X:
    if g=='mix-hush': continue
    plain=nz(m(gain(x))); r=ref[i] if g=='mix-noise' else nz(T[i]['text']) if i in T and g[:4]!='slow' else nz(q) if g[:4]=='slow' else plain
    if not r: continue
    seen={}
    for t in (None,-.5,-1,-2,-3):
        y=x if t is None else hush(x,z,t); h=plain if y is x else (seen.get(y.tobytes()) or seen.setdefault(y.tobytes(),nz(m(gain(y))))) if y is not None else (plain if z.max()>=-3 and len(set(plain))>=3 else [])
        o=jiwer.process_words(' '.join(r),' '.join(h) or '-'); a=res.setdefault(g,{}).setdefault(t,[0,0,0]); a[0]+=o.insertions+o.substitutions; a[1]+=o.deletions; a[2]+=len(r)
for g,v in res.items(): print(f'{mid[:12]:12} {g:16}',' | '.join(f"{'plain' if t is None else t}: new {a[0]/a[2]:.1%} lost {a[1]/a[2]:.1%}" for t,a in v.items()))
