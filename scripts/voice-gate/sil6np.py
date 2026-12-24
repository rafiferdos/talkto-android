# Silero v6 step by step in numpy, from the PC version's weight file, so that the live path can be tried in the sherpa venv
import numpy as np
W=np.fromfile('D:/dev/personal/desktop/talkto/src/Talkto.Core/Audio/silero-vad-v6.bin','<f2').astype(np.float32); pos=0
def R(*s):
    global pos; n=int(np.prod(s)); a=W[pos:pos+n].reshape(s); pos+=n; return a
L=[(R(b,a,3),R(b),st) for a,b,st in ((129,128,1),(128,64,2),(64,64,2),(64,128,1))]
WI,WH,GB,LA,LB=R(512,128),R(512,128),R(1024),R(128),R(1)[0]; assert pos==len(W)
n=np.arange(256); H=.5-.5*np.cos(2*np.pi*n/256)
class Sil:
    def __init__(s): s.h=np.zeros(128,np.float32); s.c=np.zeros(128,np.float32); s.t=np.zeros(64,np.float32)
    def __call__(s,x):
        i=np.concatenate([s.t,x]); s.t=x[-64:]; i=np.concatenate([i,i[-2:-130:-1]]); z=np.abs(np.fft.rfft(np.stack([i[k*128:k*128+256] for k in range(4)])*H,axis=1)).astype(np.float32).T
        for w,b,st in L:
            p=np.pad(z,((0,0),(1,1))); z=np.maximum(0,np.stack([np.tensordot(w,p[:,t:t+3],((1,2),(0,1)))+b for t in range(0,p.shape[1]-2,st)],1))
        g=WI@z[:,0]+WH@s.h+GB[:512]+GB[512:]; sg=lambda v:1/(1+np.exp(-v)); i,o,f,c=g.reshape(4,128)
        s.c=sg(f)*s.c+sg(i)*np.tanh(c); s.h=sg(o)*np.tanh(s.c); return float(sg(np.maximum(0,s.h)@LA+LB))
