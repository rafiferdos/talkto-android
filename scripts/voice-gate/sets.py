import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from silero import load,gain; import numpy as np,glob,json,soundfile as sf,wave
from scipy.signal import resample_poly,lfilter; from scipy.linalg import solve_toeplitz
N='<clips>/noise/'; BN='<clips>/data/clips/'
def rd(p):
    x,r=sf.read(p,dtype='float64'); x=x if x.ndim==1 else x.mean(1)
    if r!=16000: from math import gcd; g=gcd(r,16000); x=resample_poly(x,16000//g,r//g)
    return (np.clip(x,-1,1)*32767).astype('<i2')
def whisper(s,o=18,N=480,H=120,rng=np.random.default_rng(1)):
    x=s/32768; y=np.zeros(len(x)+N); win=np.hanning(N); x=lfilter([1,-.9],1,x)
    for i in range(0,len(x)-N,H):
        f=x[i:i+N]*win; r=np.correlate(f,f,'full')[N-1:N+o]
        if r[0]<1e-7: continue
        r[0]*=1.001; a=solve_toeplitz(r[:o],r[1:o+1]); g=np.sqrt(max(1e-12,r[0]-a@r[1:o+1])/N); y[i:i+N]+=lfilter([1],np.r_[1,-a],rng.normal(0,g,N))*win*.4
    y=y[:len(x)]; return (y/np.abs(y).max()*.05*32767).astype('<i2')
def sets():
    S={}; T={}
    for p in sorted(glob.glob('vs16/*.wav')): S.setdefault('no:'+os.path.basename(p)[:-4].split('_')[2],{})[os.path.basename(p)[:-4]]=load(p)
    for d in json.load(open('ami.json')):
        k={'vocalsound':'no:ami-laugh','word':'yes:ami-word'}.get(d['kind'])
        if k: S.setdefault(k,{})[d['name']]=load('ami/'+d['name']+'.wav')
    st=json.load(open(N+'set.json'))
    for p in sorted(glob.glob(N+'clips/*.wav')):
        n=os.path.basename(p)[:-4]
        if st.get(n,{}).get('kind') in('noise','hum') and not n.startswith('ami'): S.setdefault('no:pc-noise',{})[n]=load(p)
    for k,v in json.load(open('ex.json')).items(): S.setdefault('yes:'+('whisper' if v['style']=='whisper' else 'laugh-talk'),{})[k]=rd(f'dl/ex/{k}.wav'); T[k]=v['text']
    for p in sorted(glob.glob('<clips>/ls/wav/*.wav'))[:30]: S.setdefault('yes:read',{})[os.path.basename(p)[:-4]]=load(p)[:16000*8]
    for p in sorted(glob.glob('D:/dev/lab/talkto-eval/en/clips-en/*.wav')): S.setdefault('yes:quiet-en',{})[os.path.basename(p)[:-4]]=rd(p)[:16000*8]
    for p in sorted(glob.glob(BN+'*.wav'))[:40]: x=rd(p)[:16000*8]; n=os.path.basename(p)[:-4]; S.setdefault('yes:bangla',{})[n]=x
    for n,x in list(S['yes:bangla'].items())[:20]: S.setdefault('yes:bangla-made-whisper',{})[n]=whisper(x)
    for p in sorted(glob.glob(N+'short/*.wav')): S.setdefault('yes:one-word',{})[os.path.basename(p)[:-4]]=load(p)
    return S
if __name__=='__main__':
    S=sets(); print({k:(len(v),round(sum(map(len,v.values()))/16000)) for k,v in S.items()}); import pickle; pickle.dump(S,open('sets.pkl','wb'))
