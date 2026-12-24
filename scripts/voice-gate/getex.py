import json,urllib.request as u,urllib.parse as q,os,sys
from concurrent.futures import ThreadPoolExecutor as T
os.chdir(os.path.dirname(os.path.abspath(__file__)))
def get(url,n=5):
    import time
    for i in range(n):
        try: return u.urlopen(u.Request(url,headers={'User-Agent':'python'}),timeout=50).read()
        except Exception as e: err=e; time.sleep(2)
    raise err
S='https://datasets-server.huggingface.co/filter?dataset=ylacombe/expresso&config=read&split=train&'
refs={}
def one(a):
    style,off=a; r=json.loads(get(S+q.urlencode({'where':f'"style"=\'{style}\'','offset':off,'length':5})))
    for x in r['rows']:
        x=x['row']; p='dl/ex/%s.wav'%x['id']
        if not os.path.exists(p): open(p,'wb').write(get(x['audio'][0]['src']))
        refs[x['id']]=dict(text=x['text'],style=x['style'],spk=x['speaker_id'])
    return r['num_rows_total']
print(one(('whisper',0)),one(('laughing',0)))
jobs=[('whisper',o) for o in range(100,1300,240)]+[('laughing',o) for o in range(100,1000,220)]
with T(6) as t: list(t.map(one,jobs))
json.dump(refs,open('ex.json','w'),indent=0); import collections; print(collections.Counter((v['style'],v['spk']) for v in refs.values()), sum(os.path.getsize('dl/ex/'+f) for f in os.listdir('dl/ex'))//1000,'KB')
