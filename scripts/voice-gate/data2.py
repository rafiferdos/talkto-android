import pickle,sys,os,re,glob,wave,json,time,numpy as np; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from scipy.signal import lfilter,butter,sosfilt; from concurrent.futures import ProcessPoolExecutor as X
from live import raw
A='D:/dev/lab/talkto-eval/ami/'; FILL={'um','uh','hmm','mm','mm-hmm','uh-huh','mhm','ah','oh','er','erm','huh','eh','mmm','ooh','hm'}
def ami():
    o=[]; r=np.random.default_rng(4)
    for m in ('EN2002a','ES2004a','TS3003a'):
        w=wave.open(A+m+'.wav'); pcm=np.frombuffer(w.readframes(w.getnframes()),'<i2'); ev=[]
        for f in glob.glob(A+f'manual/words/{m}.*.words.xml'):
            for t in re.finditer(r'<(w|vocalsound|nonvocalsound)\s([^>]*?)(/>|>([^<]*)<)',open(f,encoding='latin1').read()):
                a=dict(re.findall(r'(\w+)="([^"]*)"',t[2]))
                if 'starttime' in a and 'endtime' in a and a.get('punc')!='true': ev.append((float(a['starttime']),float(a['endtime']),f.split('.')[-3],t[1],(t[4] or '').strip().lower()))
        ev.sort(); runs=[]
        for sp in {e[2] for e in ev}:
            L=[e for e in ev if e[2]==sp]; i=0
            while i<len(L):
                j=i
                while j+1<len(L) and L[j+1][0]-L[j][1]<.3 and L[j+1][3]=='w' and L[j][3]=='w': j+=1
                if L[i][3]=='w' and not all(x[4] in FILL for x in L[i:j+1]): runs.append((L[i][0],L[j][1],sp))
                i=j+1
        free=lambda s,e,sp: not any(x[2]!=sp and x[0]<e and x[1]>s for x in ev)
        S=[q for q in runs if .25<q[1]-q[0]<1.2 and free(q[0]-.2,q[1]+.2,q[2])]; Lg=[q for q in runs if 1.5<q[1]-q[0]<6 and free(*q)]
        for k,Q,n in (('yes:ami-short',S,70),('yes:ami-long',Lg,25)):
            for z in r.permutation(len(Q))[:n]: s,e,_=Q[z]; o.append((k,f'{m}@{s:.1f}',pcm[int((s-.25)*16000):int((e+.25)*16000)]))
        end=0; gaps=[]
        for s,e,*_ in ev:
            if s-end>1.6: gaps.append((end+.3,min(s-.3,end+4.3)))
            end=max(end,e)
        for z in r.permutation(len(gaps))[:30]: s,e=gaps[z]; o.append(('no:ami-room',f'{m}@{s:.1f}',pcm[int(s*16000):int(e*16000)]))
    return o
def augment(x,seed,room):
    r=np.random.default_rng(seed); y=x.astype(float); t=r.uniform(-.75,.75); y=lfilter([1,-t],1,y) if t>0 else lfilter([1],[1,t],y)
    y=sosfilt(butter(2,[r.uniform(60,250),r.uniform(4500,7800)],'band',fs=16000,output='sos'),y)
    if r.random()<.5: n=int(16000*r.uniform(.05,.25)); h=np.exp(-np.arange(n)/(n/5))*r.normal(0,1,n)*r.uniform(.02,.12); h[0]=1; y=np.convolve(y,h)[:len(y)]
    p=np.sqrt(np.mean(np.sort(y**2)[-len(y)//5:])); q=room[r.integers(len(room))].astype(float) if r.random()<.6 else np.cumsum(r.normal(0,1,len(y)))*.05+r.normal(0,1,len(y)); q=np.resize(q-q.mean(),len(y)); y=y+q/(np.sqrt(np.mean(q**2))+1e-9)*p*10**(-r.uniform(12,30)/20)
    return np.clip(y/np.abs(y).max()*10**r.uniform(-1.8,-.1)*32767,-32768,32767).astype(np.int16)
def one(x): a,v=raw(x,'raw'); return a.astype(np.float16),v.astype(np.float16)
if __name__=='__main__':
    from wh import whisper
    S=pickle.load(open('sets.pkl','rb')); L=[]   # set, id, sound, event span in samples
    for k in S:
        if k=='yes:ami-word': continue
        for c,x in S[k].items():
            if c!='m2534_0_sigh': L.append((k,c,x,(0,len(x))))
    A0=ami(); L+=[(k,c,x,(0,len(x))) for k,c,x in A0]; room=[x for k,c,x in A0 if k=='no:ami-room']
    for k,n in (('yes:read',30),('yes:quiet-en',25),('yes:one-word',48)):
        for c,x in list(S[k].items())[:n]: y=whisper(x.astype(float)+1e-3); L.append((k+'-made-whisper',c,y,(0,len(y))))
    for k,c,x,at in pickle.load(open('ctxraw.pkl','rb')):
        if c!='m2534_0_sigh': L+=[(('slow:' if k[0]=='y' else 'near:')+k.split(':')[1],c,x,s) for s in at]
    O,_=pickle.load(open('slow.pkl','rb')); L+=[(('word:' if q-p>4800 else 'tiny:')+k.split(':')[1],c,x,(p,q)) for (k,c),(x,at) in O.items() for w,p,q in at]
    uniq={}; [uniq.setdefault((k.split(':')[0] in('word','tiny') and 'w' or k,c),x) for k,c,x,s in L]; keys=list(uniq); J=[uniq[q] for q in keys]; exp=lambda c:c.startswith('ex0')
    Jx=[augment(x,i,room) if not exp(q[1]) else None for i,(q,x) in enumerate(zip(keys,J))]
    T=time.time()
    with X(6) as p: F=list(p.map(one,J+[x for x in Jx if x is not None],chunksize=8))
    FA=dict(zip(keys,F)); FB=dict(zip([q for q,x in zip(keys,Jx) if x is not None],F[len(J):])); K=lambda k,c:(k.split(':')[0] in('word','tiny') and 'w' or k,c)
    pickle.dump([(k,c,s,FA[K(k,c)],FB.get(K(k,c))) for k,c,x,s in L],open('data2.pkl','wb')); import collections; print(collections.Counter(l[0] for l in L)); print(sum(map(len,J))/16000,'s of sound,',f'{time.time()-T:.0f}s')
