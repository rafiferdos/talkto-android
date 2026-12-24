import pickle,numpy as np,collections; from concurrent.futures import ProcessPoolExecutor as X
T=-.5
def one(a):
    g,k,x=a; import live; from parity import W,lo,SP; from sil6np import Sil
    x=x.astype(np.float32)/32768; m=len(x)//512; s=Sil(); v=np.array([s(x[i*512:i*512+512]) for i in range(m)])
    def sc(b,end):   # score of block b when only `end` steps are recorded
        P=np.concatenate([np.zeros(12),v[:end],np.zeros(40)]); ms=[np.convolve(P,np.ones(w)/w,'same') for w in(1,5,14)]; p=live.tag(x[max(0,b*8-12)*512:min(end,b*8+20)*512])
        f=[max(0,float(M[12+b*8-4:12+b*8+12].max())) for M in ms]; return float(W[0]+W[1:]@np.concatenate([[lo(p[SP].sum())],[np.log((q+.01)/(1.01-q)) for q in f],lo(p)]))
    full=[sc(b,m) for b in range((m+7)//8)]; looks=[]
    for end in range(20,m,25): looks.append((end,[(b,sc(b,end)) for b in range(max(0,(end-20)//8+1),(end+7)//8)]))
    return g,k,m,full,looks
if __name__=='__main__':
    S=pickle.load(open('sets.pkl','rb')); L=[(g,k,x[:16000*5]) for g in('no:cough','no:laughter','no:sigh','no:sneeze','no:sniff','no:throatclearing') for k,x in S[g].items()]+[(g,k,x[:16000*5]) for g in('yes:whisper','yes:laugh-talk','yes:read') for k,x in S[g].items()]
    with X(4) as p: R=list(p.map(one,L,chunksize=8))
    pickle.dump(R,open('flash.pkl','wb'))
    for name,extra,skip in(('as built',0,0),('unsettled +1',1,0),('unsettled +2',2,0),('unsettled +3',3,0),('newest block ignored',0,1),('two newest ignored',0,2),('settled only',99,0)):
        c=collections.defaultdict(list); d=[]
        for g,k,m,full,looks in R:
            final=max(full)>=T; first=None
            for end,u in looks:
                u=u[:len(u)-skip] if skip else u; done=[full[b] for b in range(0,(end-20)//8+1)]
                if (done and max(done)>=T) or any(q>=T+extra for _,q in u): first=end; break
            if g[:3]=='no:' and not final: c['noise'].append(first is not None)
            if g[:3]=='yes' and final: d.append((first or m)*.032)
        print(f"{name:22} blocked noises that flash: {np.mean(c['noise']):.1%} of {len(c['noise'])} | speech first seen after {np.mean(d):.2f} s (median {np.median(d):.2f})")
