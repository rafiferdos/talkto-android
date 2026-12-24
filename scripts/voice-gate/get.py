import json,urllib.request as u,urllib.parse as q,os,random,hashlib,sys
from concurrent.futures import ThreadPoolExecutor as T
H='https://huggingface.co/'; os.chdir(os.path.dirname(os.path.abspath(__file__)))
def get(url,n=4):
    for i in range(n):
        try: return u.urlopen(u.Request(url,headers={'User-Agent':'python'}),timeout=60).read()
        except Exception as e: err=e
    raise err
def save(url,p):
    if not os.path.exists(p): open(p,'wb').write(get(url))
    return os.path.getsize(p)
R='k2-fsa/sherpa-onnx-ced-tiny-audio-tagging-2024-04-19'; rev=json.loads(get(H+'api/models/'+R))['sha']; print('ced rev',rev)
for f in ('model.int8.onnx','class_labels_indices.csv'): print(f,save(f'{H}{R}/resolve/{rev}/{f}','dl/ced/'+f),hashlib.sha256(open('dl/ced/'+f,'rb').read()).hexdigest())
D='maoxx241/audio_vocalsound_16k_subset'; files=[]
for k in range(1,6):
    for e in json.loads(get(f'{H}api/datasets/{D}/tree/main/subset{k}?limit=1000')): files.append(e['path'])
by={}
for f in files: s,_,c=os.path.basename(f)[:-4].split('_'); by.setdefault((os.path.dirname(f),s),{})[c]=f
random.seed(7); full=[k for k,v in sorted(by.items()) if len(v)==6]; pick=random.sample(full,50); L=[f for k in pick for f in by[k].values()]
with T(12) as t: print('vocalsound',len(L),sum(t.map(lambda f: save(f'{H}datasets/{D}/resolve/main/{f}','dl/vs/'+os.path.basename(f)),L))//1000,'KB', 'speakers',len(pick))
