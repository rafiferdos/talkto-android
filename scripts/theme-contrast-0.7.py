import math,json
def s2l(c): c/=255; return c/12.92 if c<=0.04045 else ((c+0.055)/1.055)**2.4
def l2s(c): c=max(0,min(1,c)); return round(255*(12.92*c if c<=0.0031308 else 1.055*c**(1/2.4)-0.055))
def hex2rgb(h): h=h.lstrip('#'); return tuple(int(h[i:i+2],16) for i in (0,2,4))
def rgb2hex(r): return '#%02X%02X%02X'%tuple(r)
def lum(r): R,G,B=[s2l(x) for x in r]; return 0.2126*R+0.7152*G+0.0722*B
def cr(a,b):
    la,lb=lum(a),lum(b); 
    if la<lb: la,lb=lb,la
    return (la+0.05)/(lb+0.05)
def oklab(r):
    R,G,B=[s2l(x) for x in r]
    l=0.4122214708*R+0.5363325363*G+0.0514459929*B; m=0.2119034982*R+0.6806995451*G+0.1073969566*B; s=0.0883024619*R+0.2817188376*G+0.6299787005*B
    l,m,s=[x**(1/3) for x in (l,m,s)]
    return (0.2104542553*l+0.7936177850*m-0.0040720468*s,1.9779984951*l-2.4285922050*m+0.4505937099*s,0.0259040371*l+0.7827717662*m-0.8086757660*s)
def rgb_ok(L,a,b):
    l=(L+0.3963377774*a+0.2158037573*b)**3; m=(L-0.1055613458*a-0.0638541728*b)**3; s=(L-0.0894841775*a-1.2914855480*b)**3
    return (4.0767416621*l-3.3077115913*m+0.2309699292*s,-1.2684380046*l+2.6097574011*m-0.3413193965*s,-0.0041960863*l-0.7034186147*m+1.7076147010*s)
def oklch(r): L,a,b=oklab(r); return L,math.hypot(a,b),math.degrees(math.atan2(b,a))%360
def from_oklch(L,C,h):
    # reduce chroma until in gamut
    while True:
        a,b=C*math.cos(math.radians(h)),C*math.sin(math.radians(h)); rgb=rgb_ok(L,a,b)
        if all(-0.0005<=x<=1.0005 for x in rgb): return tuple(l2s(x) for x in rgb)
        C*=0.97
DARK=["#090A0E","#0C0D12","#12141A","#171A21","#1E222B","#262B36","#2B303C","#5E6579","#9BA2B4","#E8EBF2"]
LIGHT=["#FFFFFF","#F3F5F9","#F8F9FC","#EEF0F5","#E7EAF0","#DFE3EA","#D3D8E2","#7C8398","#4F566A","#14171E"]
print("base hue", [round(oklch(hex2rgb(h))[2]) for h in DARK[:9]])
THEMES={"Session":(None,"#1FBF9A","Aurora"),"Harbour":(235,"#1E7CE0","Ocean"),"Moss":(150,"#3F9B4F","Forest"),"Plum":(305,"#7B61FF","Violet"),"Ember":(55,"#E0A100","Amber"),"Rosewood":(10,"#E0457B","Rose")}
def ramp(base,hue):
    if hue is None: return base
    out=[]
    for h in base:
        L,C,H=oklch(hex2rgb(h))
        out.append(rgb2hex(from_oklch(L,max(C,0.012)*1.0 if L>0.97 else C,hue)))
    return out
TONES={"angry":"#D92D2D","shouting":"#C62020","annoyed":"#F26B1D","laughing":"#FFD43B","happy":"#34C77B","excitement":"#FF9A2E","surprised":"#E0509B","sad":"#3B6FE0","fearful":"#7A5AE6","disgusted":"#9BBF2E","whispering":"#B9B4FF","rushed":"#FFBE3D","slow":"#4FC3F7"}
def blend(fg,bg,a): return tuple(round(f*a+b*(1-a)) for f,b in zip(fg,bg))
def maxalpha(text,ground,tone):
    best=0
    for i in range(0,101):
        a=i/100
        if cr(text,blend(hex2rgb(tone),ground,a))>=4.5: best=a
        else: break
    return best
res={}
for name,(hue,acc,accname) in THEMES.items():
    d=ramp(DARK,hue); l=ramp(LIGHT,hue)
    res[name]={"dark":d,"light":l,"accent":acc,"accentName":accname}
    print("\n##",name,accname,acc)
    for mode,rp in(("dark",d),("light",l)):
        g=hex2rgb(rp[1]); t9=hex2rgb(rp[9]); t8=hex2rgb(rp[8]); t7=hex2rgb(rp[7]); hi=hex2rgb(rp[4])
        print(mode,rp)
        print("  on-surface/bg %.1f  variant/bg %.1f  variant/highest(n5 or n4) %.1f  outline/bg %.2f hairline/bg %.2f"%(cr(t9,g),cr(t8,g),cr(t8,hex2rgb(rp[5] if mode=='dark' else rp[4])),cr(t7,g),cr(hex2rgb(rp[6]),g)))
        ma={k:maxalpha(t9,g,v) for k,v in TONES.items()}
        print("  max underlay alpha per tone:",ma, "-> min", min(ma.values()))
        res[name][mode+"MinAlpha"]=min(ma.values())
        # accent
        L,C,H=oklch(hex2rgb(acc)); aL=0.80 if mode=="dark" else 0.48
        ac=from_oklch(aL,C,H); print("  accent role %s ratio on bg %.2f; onAccent(n0/white?)"%(rgb2hex(ac),cr(ac,g)))
        res[name][mode+"Accent"]=rgb2hex(ac); res[name][mode+"AccentRatio"]=round(cr(ac,g),2)
