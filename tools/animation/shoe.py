"""The user's training shoe: lofted from a side profile and a top outline, with a drawn texture."""
import numpy as np, math
from PIL import Image, ImageDraw, ImageFilter
W,H=1024,512
C=dict(over=(104,110,116),dark=(58,62,74),mesh=(70,74,90),collar=(78,76,86),light=(150,156,162),edge=(205,212,220),sole=(74,80,87),pod=(158,166,174),stitch=(140,146,152),lace=(88,93,102),label=(158,163,170))
def spl(P,n=12):
    P=np.array(P,float); out=[]
    Q=np.vstack([P[-1:],P,P[:2]])
    for i in range(1,len(P)+1):
        a,b,c,d=Q[i-1],Q[i],Q[i+1],Q[(i+2)%len(Q)] if i+2<len(Q) else Q[-1]
        for t in np.linspace(0,1,n,endpoint=False): out.append(.5*((2*b)+(-a+c)*t+(2*a-5*b+4*c-d)*t*t+(-a+3*b-3*c+d)*t**3))
    return [tuple(p) for p in out]
def meshfill(im,poly,base,sc):
    m=Image.new('L',im.size,0); ImageDraw.Draw(m).polygon(poly,fill=255); a=np.array(im).astype(float); yy,xx=np.mgrid[0:im.size[1],0:im.size[0]]
    w=((np.sin(xx*2*math.pi/7)*np.sin(yy*2*math.pi/7))>0)*10-5; k=np.array(m)[...,None]/255.; a=a*(1-k)+(np.array(base)+w[...,None])*k; return Image.fromarray(a.clip(0,255).astype(np.uint8))
def side(swoosh=True):
    """u: heel 0 .. toe 1, v: ground 0 .. 1 (top of the tongue)."""
    s=2; im=Image.new('RGB',(W*s,H*s),C['over']); P=lambda L:[(x*W*s,(1-y)*H*s) for x,y in L]; d=ImageDraw.Draw(im)
    yy=np.linspace(0,1,H*s)[:,None,None]; a=np.array(im).astype(float)*(1.06-.16*yy); im=Image.fromarray(a.clip(0,255).astype(np.uint8))
    for poly in ([(.60,.66),(.64,.40),(.60,.36),(.565,.44)],[(.52,.76),(.575,.50),(.535,.44),(.49,.54)],[(.44,.82),(.51,.58),(.47,.50),(.41,.62)],[(.36,.84),(.44,.66),(.40,.58),(.33,.70)],[(.675,.50),(.70,.30),(.66,.22),(.645,.32)],[(.74,.44),(.80,.40),(.84,.27),(.76,.23),(.72,.27)],[(.24,.60),(.33,.56),(.31,.47),(.24,.50)]):
        im=meshfill(im,spl(P(poly),8),C['mesh'],s)
    d=ImageDraw.Draw(im)
    if swoosh:
        sw=P([(.23,.62),(.30,.50),(.40,.385),(.52,.29),(.605,.25),(.665,.29),(.675,.40),(.655,.55),(.635,.44),(.60,.375),(.54,.37),(.44,.43),(.34,.52)])
        c=spl(sw,10); d.polygon(c,fill=(126,132,138)); d.line(c+c[:2],fill=C['edge'],width=5*s,joint='curve')
    d.polygon(P([(0,1),(0,.62),(.10,.66),(.22,.70),(.33,.86),(.36,1)]),fill=C['collar'])
    d.line(P([(0,.60),(.10,.64),(.23,.68),(.34,.84)]),fill=C['stitch'],width=2*s)
    d.polygon(P([(0,0),(0,.20),(.10,.235),(.3,.215),(.5,.17),(.7,.15),(.86,.17),(1,.24),(1,0)]),fill=C['sole'])
    d.line(P([(0,.235),(.1,.27),(.3,.25),(.5,.205),(.7,.185),(.86,.205),(1,.275)]),fill=C['stitch'],width=2*s)
    d.polygon(spl(P([(.05,.185),(.12,.20),(.26,.18),(.33,.13),(.24,.09),(.08,.08)]),8),fill=(34,37,42))
    return im.resize((W,H),Image.LANCZOS).filter(ImageFilter.SMOOTH)
def top():
    """u: heel 0 .. toe 1, v: 0 left .. 1 right."""
    s=2; im=Image.new('RGB',(W*s,H*s),C['over']); P=lambda L:[(x*W*s,(1-y)*H*s) for x,y in L]
    for poly in ([(.725,.43),(.725,.57),(.90,.555),(.915,.50),(.90,.445)],[(.70,.64),(.72,.90),(.83,.82),(.90,.66),(.885,.615)],[(.70,.36),(.72,.10),(.83,.18),(.90,.34),(.885,.385)]): im=meshfill(im,spl(P(poly),8),C['mesh'],s)
    im=meshfill(im,P([(.30,.27),(.30,.73),(.62,.67),(.655,.60),(.655,.40),(.62,.33)]),(76,82,98),s); d=ImageDraw.Draw(im)
    d.line(P([(.665,.30),(.675,.5),(.665,.70)]),fill=C['stitch'],width=3*s)
    for y in (.0,): d.rectangle([0,0,int(.30*W*s),H*s],fill=C['collar'])
    return im.resize((W,H),Image.LANCZOS)
def atlas(path):
    a=Image.new('RGB',(1024,1024)); a.paste(side().resize((1024,512)),(0,0)); a.paste(top().resize((1024,512)),(0,512)); a.save(path)
def loft(L=.300,nu=40,nv=28):
    """Returns vertices (x right, y toward heel (+), z up), quads, uvs. Toe at y=-L/2. Lateral side is +x."""
    t=np.linspace(0,1,nu) # heel..toe
    top_=np.interp(t,[0,.05,.16,.28,.36,.45,.56,.68,.80,.92,1],[.074,.082,.083,.090,.108,.096,.080,.066,.058,.049,.026])
    lat=np.interp(t,[0,.04,.12,.28,.45,.62,.76,.88,.96,1],[.012,.030,.036,.038,.043,.051,.052,.044,.027,.008])
    med=np.interp(t,[0,.04,.12,.28,.45,.62,.76,.88,.96,1],[.012,.029,.035,.034,.035,.043,.047,.043,.028,.008])
    V=[];UV=[]
    for i,u in enumerate(t):
        y=L/2-L*u; h=top_[i]; toe=max(0,(u-.86)/.14); heel=max(0,(.05-u)/.05); lift=.010*toe**2
        for j in range(nv):
            a=math.pi*(j/(nv-1)); c,s_=math.cos(a),math.sin(a); e=.62+.25*max(0,(u-.30))
            w=(lat if c>0 else med)[i]; x=w*math.copysign(abs(c)**.55,c)*(1-.30*max(0,s_-.35)*(1.25-u)); z=.012+lift+(h-.012-lift)*abs(s_)**e
            V.append((x,y,z)); n_up=s_**2.2*(1 if u>.34 else .0)
            if n_up>.42: UV.append((u,.5*(.5+x/(.108))))
            else: UV.append((u,.5+.5*min(1,z/.112)))
    F=[(i*nv+j,i*nv+j+1,(i+1)*nv+j+1,(i+1)*nv+j) for i in range(nu-1) for j in range(nv-1)]
    return np.array(V),F,np.array(UV),t,lat,med
if __name__=='__main__':
    import os; S=os.environ.get("SPOTTER_WORK","."); atlas(S+"/shoetex.png")
