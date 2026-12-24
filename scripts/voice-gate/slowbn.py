# more slow speech for teaching: chunks between the quietest points of Bangla and English reading, 0.7 to 1.5 s apart, also whispered
import pickle,sys,os,numpy as np; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from concurrent.futures import ProcessPoolExecutor as X
from live import raw
def one(x): return raw(x,'raw')
def pieces(x,r):
    e=np.sqrt(np.convolve(x.astype(float)**2,np.ones(480)/480,'same')); lim=max(np.percentile(e,95)*.12,1); on=e>lim; seg=[]; i=0; n=len(x); 
    while i<n:
        if on[i]:
            j=i
            while j<n and (on[j] or on[j:j+800].any()) and j-i<11000: j+=160
            j=min(j,n)
            if j-i>3000: seg.append((max(0,i-400),min(n,j+400)))
            i=j
        else: i+=80
    return seg[:6]
if __name__=='__main__':
    S=pickle.load(open('sets.pkl','rb')); r=np.random.default_rng(9); L=[]
    for k in ('yes:bangla','yes:read','yes:whisper','yes:laugh-talk','yes:bangla-made-whisper'):
        for c,x in list(S[k].items())[:20]:
            room=float(np.percentile(np.abs(x),5))+1; seq=[r.normal(0,room,12000)]; at=[]
            for a,b in pieces(x,r): p=sum(map(len,seq)); at.append((p,p+b-a)); seq+=[x[a:b],r.normal(0,room,int(16000*r.uniform(.7,1.5)))]
            if len(at)>1: L.append((k,c,np.concatenate(seq).astype(np.int16),at))
    # laughs and coughs near speech: the same reading with a sound a little before or after
    N=[(k,c) for k in S if k[:2]=='no' and k not in('no:pc-noise',) for c in list(S[k])[1::5]]; R=[x for k in('yes:read','yes:bangla','yes:whisper') for x in list(S[k].values())[:20]]
    from mix import trim
    for i,(k,c) in enumerate(N):
        n=trim(S[k][c],2.); x=R[i%len(R)][:16000*3]; g=np.zeros(int(16000*r.uniform(.5,2.))); f=np.abs(x.astype(int)).max()/max(1,np.abs(n.astype(int)).max()); n=n*min(1.,f*r.uniform(.3,1.)); q=np.concatenate([x,g,n,g]).astype(np.int16); L.append((k,c,q,[(len(x)+len(g),len(x)+len(g)+len(n))]))
    with X(5) as p: F=list(p.map(one,[l[2] for l in L],chunksize=4))
    pickle.dump([(k,c,at,f) for (k,c,x,at),f in zip(L,F)],open('ctx.pkl','wb')); pickle.dump(L,open('ctxraw.pkl','wb')); import collections; print(collections.Counter(l[0] for l in L),sum(len(l[2]) for l in L)/16000,'s')
