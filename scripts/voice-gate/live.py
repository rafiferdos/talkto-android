import sys,os,pickle,time,numpy as np; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from sil6np import Sil; import sherpa_onnx as so
t=so.AudioTagging(so.AudioTaggingConfig(so.AudioTaggingModelConfig(ced='dl/ced/model.int8.onnx',num_threads=1),labels='dl/ced/class_labels_indices.csv',top_k=527))
def tag(x):
    s=t.create_stream(); s.accept_waveform(16000,x); o=np.zeros(527,np.float32)
    for e in t.compute(s): o[e.index]=e.prob
    return o
def gof(x):
    b=np.bincount(np.minimum(1024,(np.abs(x)*1024).astype(int)),minlength=1025); c=np.cumsum(b[::-1]); top=1024-int(np.argmax(c>int(len(x)*.002))); pk=(top+1)/1024
    return 1. if pk<.003 else min(20,max(1,.9/pk))
def raw(pcm,mode):
    """per block of 8 steps: 527 probabilities; per step: silero"""
    x=pcm.astype(np.float32)/32768; m=(len(x)+511)//512; x=np.pad(x,(0,m*512-len(x))); s=Sil(); v=np.zeros(m,np.float32); a=[]
    for b in range(0,m,8):
        w=x[max(0,b-12)*512:min(m,b+20)*512]; a.append(tag(np.clip(w*(gof(w) if mode!='raw' else 1),-1,1)))
        g={'raw':1,'win':gof(x[max(0,b-56)*512:min(m,b+8)*512])}[mode]
        for k in range(b,min(m,b+8)): v[k]=s(np.clip(x[k*512:k*512+512]*g,-1,1))
    return np.array(a),v
if __name__=='__main__':
    mode,part=sys.argv[1],int(sys.argv[2]); S=pickle.load(open('sets.pkl','rb')); o={}; T=time.time()
    for k,c in [(k,c) for k in S for c in S[k]][part::4]: o[k,c]=raw(S[k][c],mode)
    pickle.dump(o,open(f'live-{mode}-{part}.pkl','wb')); print(mode,part,f'{time.time()-T:.0f}s')
