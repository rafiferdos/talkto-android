import pickle,json,zlib,sys,numpy as np
from scipy.optimize import minimize
lo=lambda p: np.log(p.astype(np.float32)+3e-3)
def silw(v,n,w):
    v=np.concatenate([np.zeros(12),v.astype(np.float32),np.zeros(24)]); m=np.convolve(v,np.ones(w)/w,'same'); l=np.log((m+.01)/(1-m+.01)); return np.array([l[12+b*8-4:12+b*8+12].max() for b in range(n)])
SP=[0,1,2,3,4,5,7]
def feat(a,v): n=len(a); return np.concatenate([np.stack([lo(a[:,SP].sum(1)),silw(v,n,1),silw(v,n,5),silw(v,n,14)],1),lo(a)],1)
RAW=pickle.load(open('data2.pkl','rb')); E=[]; mem={}
for k,c,s,A,B in RAW:
    for tag,q in (('',A),('~',B)):
        if q is None: continue
        f=mem.setdefault(id(q),None)
        if f is None: f=mem[id(q)]=feat(*q)
        E.append((k,c,tag,f[s[0]//4096:min(len(f)-1,(s[1]-1)//4096)+1]))
fam=lambda k,c: 'expresso' if c.startswith('ex0') else c.split('_')[0] if k.split(':')[1] in('cough','laughter','sneeze','sniff','throatclearing','sigh') else c
gs=np.array([e[0] for e in E]); tag=np.array([e[2] for e in E]); isx=np.array([e[1].startswith('ex0') for e in E]); fold=np.array([zlib.crc32(fam(e[0],e[1]).encode())%5 for e in E]); good=np.array([g.split(':')[0] not in('no','near') for g in gs]); G=sorted(set(gs))
allf=np.concatenate([e[3] for e in E if not e[1].startswith('ex0')]); mu,sd=allf.mean(0),np.maximum(allf.std(0),0.5); ln=np.array([len(e[3]) for e in E]); X=np.concatenate([(e[3]-mu)/sd for e in E]).astype(np.float64); st=np.r_[0,np.cumsum(ln)[:-1]]
W=np.zeros(len(E)); wt=lambda g: .3 if g.startswith('tiny') else .5 if g=='no:pc-noise' else 1.
for g in G: i=(gs==g)&~isx; W[i]=wt(g)/max(1,i.sum())
W[good]/=W[good].sum(); W[~good]/=W[~good].sum()
def train(I,l2,pos=1.):
    d=X.shape[1]; reg=np.r_[0,np.full(4,1e-3),np.full(d-4,l2)]; w=W*I*np.where(good,pos,1)
    act=np.repeat(w>0,ln); Xs=X[act]; idx=np.where(w>0)[0]; l=ln[idx]; s0=np.r_[0,np.cumsum(l)[:-1]]; Yi,wi=good[idx],w[idx]
    def f(p):
        z=Xs@p[1:]+p[0]; m=np.maximum.reduceat(z,s0); am=np.array([s+np.argmax(z[s:s+n]) for s,n in zip(s0,l)]); g=np.where(Yi,-1/(1+np.exp(m)),1/(1+np.exp(-m)))*wi
        return (wi*np.where(Yi,np.logaddexp(0,-m),np.logaddexp(0,m))).sum()+(reg*p*p).sum(),np.r_[g.sum(),Xs[am].T@g]+2*reg*p
    p0=np.zeros(d+1); p0[:5]=[0,1,.3,1,.3]; return minimize(f,p0,jac=True,method='L-BFGS-B',options=dict(maxiter=200)).x
sc=lambda p: np.maximum.reduceat(X@p[1:]+p[0],st)
def cv(l2,hide=None):
    s=np.full(len(E),np.nan)
    for k in range(5): p=train((fold!=k)&~isx,l2); m=sc(p); q=(fold==k)|isx; s[q]=np.where(np.isnan(s[q]),m[q],s[q]) if k==0 else np.where(isx[q],s[q],m[q])
    return s
def show(s,name,T):
    r=lambda sel: f'{np.mean(s[sel]>=T):.0%}'; print(f'{name} T {T}: '+' '.join(f'{g} {r((gs==g)&(tag==""))}'+('' if isx[gs==g].all() else f'({r((gs==g)&(tag=="~"))})') for g in G))
if __name__=='__main__':
    l2=float(sys.argv[1]); s=cv(l2); pickle.dump(s,open(f'fit-{l2}.pkl','wb')); av=lambda pre,T,x=None: np.mean([np.mean(s[(gs==g)&(isx if x else ~isx)]>=T) for g in G if g.split(':')[0] in pre and ((gs==g)&(isx if x else ~isx)).any()])
    for T in (-1,-.5,0,.5,1): print(f'l2 {l2} T {T}: speech kept {av(("yes","slow","word"),T):.1%} | UNSEEN Expresso: talk {np.mean(s[gs=="yes:laugh-talk"]>=T):.0%} whisper {np.mean(s[gs=="yes:whisper"]>=T):.0%} slow whisper {np.mean(s[gs=="slow:whisper"]>=T):.0%} word whisper {np.mean(s[gs=="word:whisper"]>=T):.0%} slow laugh-talk {np.mean(s[gs=="slow:laugh-talk"]>=T):.0%} | noise alone {av(("no",),T):.1%} near {av(("near",),T):.1%}')
    if l2==.01: show(s,'detail',0); show(s,'detail',-.5)
