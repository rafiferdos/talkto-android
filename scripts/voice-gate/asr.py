# what a speech model writes for each sound, as the phone does it today (whole clip, Gain, Stuck left out)
import sys,os,glob,json,re,time; sys.path.insert(0,'D:/dev/personal/android/talkto/scripts'); sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
import importlib.util,numpy as np,wave; from pathlib import Path
s=importlib.util.spec_from_file_location('ev','D:/dev/personal/android/talkto/scripts/eval-bangla.py'); ev=importlib.util.module_from_spec(s); s.loader.exec_module(ev)
def load(p): w=wave.open(p,'rb'); return np.frombuffer(w.readframes(w.getnframes()),'<i2').copy()
def gain(s):
    b=np.bincount(np.minimum(1024,np.abs(s.astype(int))//32),minlength=1025); c=np.cumsum(b[::-1]); top=1024-int(np.argmax(c>int(len(s)*.002))); pk=(top+1)/1024
    g=1 if pk<.003 else min(20,max(1,.9/pk)); return np.clip(s.astype(np.float32)/32768*g,-1,1)
class M:
    def __init__(s,mid,lang='en',root=None):
        d=next(Path(r)/mid for r in ([root] if root else ['D:/dev/lab/talkto-eval/en/models','D:/dev/lab/talkto-eval/smoke/models','D:/dev/lab/talkto-eval/mix/models']) if (Path(r)/mid).exists()); s.r=ev.recognizer(mid,d,3,lang); s.on=isinstance(s.r,ev.so.OnlineRecognizer)
    def __call__(s,x):
        st=s.r.create_stream(); st.accept_waveform(16000,x)
        if s.on:
            st.accept_waveform(16000,np.zeros(8000,np.float32)); st.input_finished()
            while s.r.is_ready(st): s.r.decode_stream(st)
            return s.r.get_result(st)
        s.r.decode_stream(st); return st.result.text
if __name__=='__main__':
    m=M(sys.argv[1]); out={}; t=time.time()
    for p in sorted(glob.glob('vs16/*.wav')): out[os.path.basename(p)[:-4]]=m(gain(load(p))).strip()
    json.dump(out,open(f'asr-{sys.argv[1]}.json','w'),indent=0); c={}
    for k,v in out.items(): c.setdefault(k.split('_')[2],[]).append(any(ch.isalnum() for ch in v))
    print(sys.argv[1],{k:f'{sum(v)}/{len(v)}' for k,v in c.items()},f'{time.time()-t:.0f}s')
