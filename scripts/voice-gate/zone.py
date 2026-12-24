import sys; src=open('fit.py').read().split("if __name__")[0]; exec(src)
import json,pickle,re,collections
cv=pickle.load(open('fit-0.01.pkl','rb')); live=json.load(open('parity-speech.json')); ids=np.array([e[1] for e in E])
LAB=re.compile(r'\[[^\]]*\]|\([^)]*\)|\*[^*]*\*')
def words(t): return re.findall(r"[^\W_]+(?:'[^\W_]+)?",LAB.sub(' ',t).lower())
def ok(t,n): w=words(t); return len(set(w))>=n
N={}   # noise clips: cross-validated highest score
for g in ('cough','laughter','sigh','sneeze','sniff','throatclearing'):
    for i in np.where((gs=='no:'+g)&(tag==''))[0]: N[ids[i]]=max(N.get(ids[i],-99),cv[i])
print('noise clips',len(N))
for m in ('sense-voice','whisper-tiny-en','parakeet-v2'):
    a=json.load(open(f'asr-{m}.json')); b=json.load(open(f'asrsp-{m}.json')); print('\n'+m)
    sp={g:{k.split('__')[1][:-4]:max(v) for k,v in live.items() if k.startswith(g+'__')} for g in('whisper','laugh-talk','one-word')}
    has=lambda t: bool(words(t))
    for T,Z,n in ((-.75,-.75,0),(-.75,-2,2),(-.75,-2,3),(-.75,-2,4),(-.75,-3,3),(-.75,-3,4),(-.5,-3,3),(0,-3,3),(0,-3,4)):
        f=lambda s,t: has(t) and (s>=T or s>=Z and ok(t,n))
        print(f'sure {T} unsure {Z} words {n}: noise written {sum(f(s,a[k]) for k,s in N.items() if k in a)}/{len(N)} | '+' '.join(f'{g} {sum(f(s,b[k]) for k,s in d.items() if k in b)}/{sum(has(b[k]) for k in d if k in b)}' for g,d in sp.items()))
