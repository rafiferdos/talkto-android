import pickle,json,numpy as np; from concurrent.futures import ProcessPoolExecutor as X
def z(x):
    import live; from parity import score
    return score(*live.raw(x,'raw'))
if __name__=='__main__':
    S=pickle.load(open('sets.pkl','rb')); O=pickle.load(open('slow.pkl','rb'))[0]; L=[]
    for m in pickle.load(open('mix.pkl','rb')): L.append(('mix-'+m[3],m[0],m[2],m[4]))
    for g in('yes:whisper','yes:laugh-talk','yes:read'): L+=[(g[4:],k,0,x) for k,x in S[g].items()]
    L+=[('slow-'+k[0][4:],k[1],' '.join(w for w,_,_ in at),x) for k,(x,at) in O.items()]
    with X(4) as p: Z=list(p.map(z,[l[3] for l in L],chunksize=6))
    pickle.dump([l+(q,) for l,q in zip(L,Z)],open('m3.pkl','wb')); print(len(L))
