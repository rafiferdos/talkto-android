import sys,os,json,numpy as np; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from live import raw; J=json.load(open('w.json')); WW=np.array(J['w']); BB=J['b']
SP=[0,1,2,3,4,5,7]; LA=[16,17,18,19,20,21]; NO=[26,38,39,41,42,43,44,45,46,47,48,49,50]; lo=lambda p: np.log(p+3e-3)
def scores(pcm):
    a,v=raw(pcm,'raw'); v=np.concatenate([np.zeros(4),v,np.zeros(16)]); m=np.convolve(v,np.ones(5)/5,'same'); l=np.log((m+.01)/(1-m+.01))
    f=np.stack([lo(a[:,SP].sum(1)),lo(a[:,15]),lo(a[:,LA].max(1)),lo(a[:,NO].max(1)),[l[4+b*8-4:4+b*8+12].max() for b in range(len(a))]],1); return f@WW+BB
def clean(pcm,z,T=-1,dil=1,mode='zero'):
    k=z>=T
    if not k.any(): return None
    k=np.convolve(k,np.ones(2*dil+1),'same')>0; g=np.repeat(k,8*512)[:len(pcm)].astype(np.float32)
    if len(g)<len(pcm): g=np.pad(g,(0,len(pcm)-len(g)),'edge')
    if mode=='cut': return pcm[g>0]
    n=160; g=np.convolve(np.pad(g,n,'edge'),np.ones(2*n+1)/(2*n+1),'same')[n:-n]; return (pcm*g).astype(np.int16)
def hush(pcm,z,T=-1,dil=1):
    """only what is loud and not a voice goes down to the level of the room; pauses stay as they are"""
    k=z>=T
    if not k.any(): return None
    k=np.convolve(k,np.ones(2*dil+1),'same')>0; x=pcm.astype(np.float32); n=(len(x)+511)//512; r=np.array([np.sqrt((x[i*512:i*512+512]**2).mean()) for i in range(n)])
    room=np.percentile(r,10)+1; voice=np.repeat(k,8)[:n]; lim=max(room*2,.05*np.percentile(r[voice],80)); g=np.where(voice|(r<=lim),1.,np.minimum(1,room/np.maximum(r,1)))
    if g.min()==1: return pcm
    a=np.repeat(g,512)[:len(x)].astype(np.float32); m=160; a=np.convolve(np.pad(a,m,'edge'),np.ones(2*m+1)/(2*m+1),'same')[m:-m]; return (x*a).astype(np.int16)
def steps(pcm):
    from sil6np import Sil
    s=Sil(); x=pcm.astype(np.float32)/32768; m=(len(x)+511)//512; x=np.pad(x,(0,m*512-len(x))); return np.array([s(x[i*512:i*512+512]) for i in range(m)])
def sharp(pcm,z,v,T=-1,low=.1,run=6):
    """hush d1, and also runs of loud steps the voice detector is sure about, when this speaker has a voice (not a whisper)"""
    k=z>=T
    if not k.any(): return None
    d=np.convolve(k,np.ones(3),'same')>0; x=pcm.astype(np.float32); n=len(v); r=np.array([np.sqrt((x[i*512:i*512+512]**2).mean()) for i in range(n)]); voice=np.repeat(d,8)[:n].copy()
    if np.median(v[np.repeat(k,8)[:n]])>=.8:
        i=0
        while i<n:
            j=i
            while j<n and v[j]<low: j+=1
            if j-i>=run: voice[i+(1 if i else 0):j-(1 if j<n else 0)]=False
            i=max(j,i+1)
    if not voice.any(): return None
    room=np.percentile(r,10)+1; lim=max(room*2,.05*np.percentile(r[voice],80)); g=np.where(voice|(r<=lim),1.,np.minimum(1,room/np.maximum(r,1)))
    if g.min()==1: return pcm
    a=np.repeat(g,512)[:len(x)].astype(np.float32); m=160; a=np.convolve(np.pad(a,m,'edge'),np.ones(2*m+1)/(2*m+1),'same')[m:-m]; return (x*a).astype(np.int16)
