import numpy as np; from scipy.signal import lfilter; from scipy.linalg import solve_toeplitz
def whisper(s,o=18,N=480,H=120,rng=np.random.default_rng(1)):
    x=s/32768; y=np.zeros(len(x)+N); win=np.hanning(N); x=lfilter([1,-.9],1,x)
    for i in range(0,len(x)-N,H):
        f=x[i:i+N]*win; r=np.correlate(f,f,'full')[N-1:N+o]
        if r[0]<1e-7: continue
        r[0]*=1.001; a=solve_toeplitz(r[:o],r[1:o+1]); g=np.sqrt(max(1e-12,r[0]-a@r[1:o+1])/N); y[i:i+N]+=lfilter([1],np.r_[1,-a],rng.normal(0,g,N))*win*.4
    y=y[:len(x)]; return (y/np.abs(y).max()*.05*32767).astype('<i2')
