# isolated laughs / coughs / other sounds, single words and filler from the three local AMI meetings (nobody else making a sound at that moment)
import re,glob,os,wave,json,numpy as np
A='D:/dev/lab/talkto-eval/ami/'; out=os.path.join(os.path.dirname(os.path.abspath(__file__)),'ami'); os.makedirs(out,exist_ok=True)
FILL={'um','uh','hmm','mm','mm-hmm','uh-huh','mhm','ah','oh','er','erm','huh','eh','mmm'}
idx=[]
for m in ('EN2002a','ES2004a','TS3003a'):
    w=wave.open(A+m+'.wav'); pcm=np.frombuffer(w.readframes(w.getnframes()),'<i2')
    ev=[]
    for f in glob.glob(A+f'manual/words/{m}.*.words.xml'):
        sp=f.split('.')[-3]
        for t in re.finditer(r'<(w|vocalsound|nonvocalsound)\s([^>]*?)(/>|>([^<]*)<)',open(f,encoding='latin1').read()):
            a=dict(re.findall(r'(\w+)="([^"]*)"',t[2])); 
            if 'starttime' not in a or 'endtime' not in a or a.get('punc')=='true': continue
            ev.append((float(a['starttime']),float(a['endtime']),sp,t[1],a.get('type') or (t[4] or '').strip(), a.get('trunc')=='true'))
    ev.sort(); n=0
    for i,(s,e,sp,k,txt,tr) in enumerate(ev):
        if e-s<(.25 if k!='w' else .2) or e-s>8 or tr: continue
        pad=.25
        if any(o is not ev[i] and (k=='w' or o[3]=='w') and o[0]<e+(.12 if k!='w' else .3) and o[1]>s-(.12 if k!='w' else .3) and o[1]>o[0] for o in ev[max(0,i-60):i+60]): continue
        kind=k if k!='w' else ('filler' if txt.lower().strip('.') in FILL else 'word')
        name=f'{m}_{i}'; a,b=int((s-pad)*16000),int((e+pad)*16000); x=pcm[max(0,a):b]
        o=wave.open(f'{out}/{name}.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(16000); o.writeframes(x.tobytes()); o.close()
        idx.append(dict(name=name,kind=kind,text=txt,sec=round(e-s,2),peak=round(float(np.abs(x.astype(int)).max()/32768),3)))
json.dump(idx,open(out+'.json','w'),indent=0)
import collections; print(collections.Counter((d['kind'],d['text'] if d['kind']=='vocalsound' else '') for d in idx))
