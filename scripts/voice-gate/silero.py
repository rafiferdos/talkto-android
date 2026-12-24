import wave,numpy as np,glob,os,json,onnxruntime as ort
o=ort.SessionOptions(); o.intra_op_num_threads=1; o.inter_op_num_threads=1
S=ort.InferenceSession('D:/dev/tools/audio-venv/Lib/site-packages/faster_whisper/assets/silero_vad_v6.onnx',o)
def load(p): w=wave.open(p,'rb'); return np.frombuffer(w.readframes(w.getnframes()),'<i2').copy()
def gain(s):
    b=np.bincount(np.minimum(1024,np.abs(s.astype(int))//32),minlength=1025); c=np.cumsum(b[::-1]); top=1024-int(np.argmax(c>int(len(s)*.002))); pk=(top+1)/1024
    g=1 if pk<.003 else min(20,max(1,.9/pk)); return np.clip(s*g,-32768,32767).astype('<i2')
def v6(s):
    x=s.astype(np.float32)/32768; x=np.pad(x,(0,-len(x)%512)).reshape(-1,512); c=np.concatenate([np.zeros((1,64),np.float32),x[:-1,-64:]]); z=np.zeros((1,1,128),np.float32)
    return S.run(None,{'input':np.concatenate([c,x],1),'h':z,'c':z})[0].ravel()
