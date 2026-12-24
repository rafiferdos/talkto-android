# slow speech: single words cut from real sentences, one second of room between them; and whole sentences at half speed
import pickle,sys,os,subprocess,json,numpy as np; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from concurrent.futures import ProcessPoolExecutor as X
from gate import scores
def words(S):
    from asr import M,gain; m=M('parakeet-v2'); out={}; r=np.random.default_rng(5)
    for k in ('yes:read','yes:whisper','yes:laugh-talk'):
        for c,x in list(S[k].items())[:24]:
            st=m.r.create_stream(); st.accept_waveform(16000,gain(x)); m.r.decode_stream(st); R=st.result; W=[]
            for t,a in zip(R.tokens,R.timestamps):
                if t.startswith(' ') or t.startswith('▁') or not W: W.append([t.strip(' ▁'),a])
                else: W[-1][0]+=t
            W=[(w,a,(W[i+1][1] if i+1<len(W) else len(x)/16000)) for i,(w,a) in enumerate(W)]; W=[w for w in W if .12<w[2]-w[1]<1.2]
            if len(W)<3: continue
            room=float(np.percentile(np.abs(x),5))+1; seq=[r.normal(0,room,16000)]; at=[]
            for w,a,b in W[:6]: seg=x[max(0,int((a-.04)*16000)):int((b+.02)*16000)]; p=sum(map(len,seq)); at.append((w,p,p+len(seg))); seq+=[seg,r.normal(0,room,16000)]
            out[k,c]=(np.concatenate(seq).astype(np.int16),at)
    return out
def half(x): return np.frombuffer(subprocess.run(['ffmpeg','-v','error','-f','s16le','-ar','16000','-ac','1','-i','-','-filter:a','atempo=0.5','-f','s16le','-'],input=x.tobytes(),capture_output=True).stdout,'<i2')
if __name__=='__main__':
    S=pickle.load(open('sets.pkl','rb')); O=words(S); H={(k,c):half(x) for k in('yes:read','yes:whisper','yes:bangla') for c,x in list(S[k].items())[:10]}
    with X(4) as p: Z=list(p.map(scores,[v[0] for v in O.values()]+list(H.values()),chunksize=3))
    T=-1; res={}; miss=[]
    for ((k,c),(x,at)),z in zip(O.items(),Z):
        for w,a,b in at: q=z[a//4096:b//4096+1].max(); res.setdefault(k,[]).append(q); (q<T) and miss.append((k[4:],w,round(float(q),1)))
    print('one word at a time:',{k:f'{np.mean(np.array(v)>=T):.0%} of {len(v)}' for k,v in res.items()}); print(miss)
    h={}; [h.setdefault(k,[]).append(z) for (k,c),z in zip(H,Z[len(O):])]; print('half speed, sentences kept / share of blocks kept:',{k:(f'{np.mean([z.max()>=T for z in v]):.0%}',f'{np.mean(np.concatenate(v)>=T):.0%}') for k,v in h.items()}); pickle.dump((O,Z[:len(O)]),open('slow.pkl','wb'))
