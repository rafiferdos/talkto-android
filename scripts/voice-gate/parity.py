import sys,os,glob,json,wave,numpy as np
from concurrent.futures import ProcessPoolExecutor
W=np.fromfile('voice.bin','<f4'); lo=lambda p:np.log(p+.003); SP=[0,1,2,3,4,5,7]
def score(a,v):
    P=np.concatenate([np.zeros(12,np.float32),v,np.zeros(24,np.float32)]); out=[]
    ms=[np.convolve(P,np.ones(w)/w,'same') for w in(1,5,14)]
    for b in range(len(a)):
        s=[float(m[12+b*8-4:12+b*8+12].max()) for m in ms]
        out.append(W[0]+W[1:]@np.concatenate([[lo(a[b][SP].sum())],[np.log((x+.01)/(1.01-x)) for x in s],lo(a[b])]))
    return np.array(out)
def rd(f):
    w=wave.open(f); assert w.getframerate()==16000; return np.frombuffer(w.readframes(w.getnframes()),np.int16)
def one(f):
    import live
    a,v=live.raw(rd(f),'raw'); return os.path.basename(f),score(a,v).tolist()
if __name__=='__main__':
    fx='D:/dev/personal/android/talkto/core/speech/src/androidTest/assets/fixtures/tts-10s.wav'
    import live; f=rd(fx); a,v=live.raw(f,'raw'); c=rd('vs16/f0124_0_cough.wav'); ac,vc=live.raw(c,'raw')
    k=int(np.argmin(score(ac,vc))); print('speech',score(a,v).round(1)[:12],'cough',score(ac,vc).round(1))
    os.makedirs('D:/dev/personal/android/talkto/core/model/src/test/resources/voice',exist_ok=True)
    np.stack([a[10],ac[k]]).astype('<f4').tofile('D:/dev/personal/android/talkto/core/model/src/test/resources/voice/ced-answers.bin')
    with ProcessPoolExecutor(4) as p: r=dict(p.map(one,[fx]+sorted(glob.glob('vs16/*.wav')),chunksize=16))
    json.dump(r,open('parity.json','w')); print(len(r),'pass at -.75:',{t:sum(max(x)>=-.75 for n,x in r.items() if n.endswith(t+'.wav')) for t in('cough','laughter','sigh','sneeze','sniff','throatclearing')})
