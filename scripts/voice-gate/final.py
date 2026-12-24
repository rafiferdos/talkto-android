import sys; exec(open('fit.py').read().split("if __name__")[0]); p=train(~isx,.01); s=sc(p); cvs=pickle.load(open('fit-0.01.pkl','rb')); w=p[1:]/sd; b=p[0]-(p[1:]*mu/sd).sum(); print('bias',b,'speech',w[0],'silero 1/5/14',w[1:4])
lab=[l.split(',',2)[2].strip().strip('"') for l in open('dl/ced/class_labels_indices.csv').read().splitlines()[1:]]; o=np.argsort(w[4:]); print('against:',[lab[i] for i in o[:14]]); print('for:',[lab[i] for i in o[-14:]])
np.concatenate([[b],w]).astype('<f4').tofile('voice.bin')
r=lambda S,sel,T: f'{np.mean(S[sel]>=T):.0%}'
for T in (-.5,-1,-2,-3,-4): print('T',T,'unseen Expresso',{g[4:]:r(s,gs==g,T) for g in('yes:whisper','yes:laugh-talk')},'meeting speech (cv)',{g[4:]:r(cvs,(gs==g)&(tag==""),T) for g in('yes:ami-long','yes:ami-short')},'noise (cv)',{g[3:]:r(cvs,(gs==g)&(tag==""),T) for g in G if g[:3]=='no:'})
