import os
import bpy,bmesh,math,random,sys
from mathutils import Vector as V, Matrix, noise
from mathutils.bvhtree import BVHTree
import numpy as np
S=os.environ["SPOTTER_WORK"]
bpy.ops.wm.open_mainfile(filepath=S+"/human0.blend")
b=bpy.data.objects["Human"]; rig=[o for o in bpy.data.objects if o.type=='ARMATURE'][0]
random.seed(4)
def mat(n,c,r=.6,m=0,e=0):
    x=bpy.data.materials.new(n); x.use_nodes=True; p=x.node_tree.nodes["Principled BSDF"]
    p.inputs["Base Color"].default_value=(*c,1); p.inputs["Roughness"].default_value=r; p.inputs["Metallic"].default_value=m
    p.inputs["Specular IOR Level"].default_value={"skin":.16,"face":.16,"tee":.08,"shorts":.12,"glasses":.35,"eyes":.5}.get(n,.3); x.diffuse_color=(*c,1); return x
SK=mat("skin",(.36,.165,.085),.5); TEE=mat("tee",(.018,.019,.022),.8); SHO=mat("shorts",(.012,.012,.014),.65)
HR=mat("hair",(.0045,.0038,.0036),.5); WH=mat("white",(.85,.85,.86),.6); GR=mat("shoe",(.42,.43,.45),.6); DG=mat("shoe2",(.13,.135,.145),.6)
EY=mat("eyewhite",(.9,.9,.9),.2); IR=mat("iris",(.03,.015,.01),.15); GL=mat("glasses",(.02,.02,.025),.25,.3); LP=mat("lip",(.27,.10,.07),.45)
# bake evaluated body, keep weights
b.modifiers["Hide helpers"].show_viewport=False; b.modifiers["Armature"].show_viewport=False if "Armature" in b.modifiers else True
dg=bpy.context.evaluated_depsgraph_get(); me=bpy.data.meshes.new_from_object(b.evaluated_get(dg),preserve_all_data_layers=True,depsgraph=dg)
body=bpy.data.objects.new("body",me); bpy.context.scene.collection.objects.link(body)
for g in b.vertex_groups: body.vertex_groups.new(name=g.name) if g.name not in body.vertex_groups else None
gi={g.name:g.index for g in body.vertex_groups}; bones={x.name:x for x in rig.data.bones}
bm=bmesh.new(); bm.from_mesh(me); D=bm.verts.layers.deform.verify()
bmesh.ops.delete(bm,geom=[v for v in bm.verts if v[D].get(gi["body"],0)<.5],context='VERTS')
fmi=bm.faces.layers.int.new("fm"); ox=bm.verts.layers.float_vector.new("orig"); lipl=bm.verts.layers.float.new("lip")
from scipy.interpolate import RBFInterpolator
lt=np.load(S+"/img/tmpl.npy"); lr=np.load(S+"/img/tf2.npy"); O=.36; ZE0=1.62
bm.normal_update(); bv0=BVHTree.FromBMesh(bm); src=[];tgt=[]
s_=(np.linalg.norm(lt[10,:2]-lt[152,:2])*O)/np.linalg.norm(lr[10,:2]-lr[152,:2])
ue,ve=(lr[468,:2]+lr[473,:2])/2; ze=ZE0-((lt[468,1]+lt[473,1])/2-.5)*O; EC=[33,133,362,263]
zt0,zr0=lt[EC,2].mean(),lr[EC,2].mean()
for i in range(468):
    x,z=(lt[i,0]-.5)*O,ZE0-(lt[i,1]-.5)*O; h=bv0.ray_cast(V((x,-1,z)),V((0,1,0)))[0]
    if h is None or h.y>.0: continue
    dy=.6*((lr[i,2]-zr0)*s_-(lt[i,2]-zt0)*O); src.append(h[:]); tgt.append(((lr[i,0]-ue)*s_,h.y+max(-.012,min(.012,dy)),ze-(lr[i,1]-ve)*s_))
jw=abs(lr[454,0]-lr[234,0])*s_/2; print("scale",round(s_,4),"half face",round(jw,4),"pts",len(src))
for sg in(1,-1):
    for y,z,w0,w1 in((-.045,1.60,.086,.262*s_),(-.03,1.66,.074,.080),(.01,1.62,.070,.078),(.0,1.70,.055,.060)): src.append((sg*w0,y,z)); tgt.append((sg*w1,y+.004,z+.002))
for q in((0,.055,1.64),(0,.04,1.70),(0,-.03,1.735),(0,.03,1.55),(.055,.0,1.47),(-.055,0,1.47),(0,-.06,1.45),(0,.05,1.45),(.06,-.03,1.45),(-.06,-.03,1.45)): src.append(q); tgt.append((q[0]*1.06,q[1]*1.05,q[2]))
rbf=RBFInterpolator(np.array(src),np.array(tgt)-np.array(src),kernel='thin_plate_spline',smoothing=2e-6)
HS=1.13; piv=V((0,-.03,1.50))
def hs(p,w=1.0): return piv+(p-piv)*(1+(HS-1)*w)
vs=[v for v in bm.verts if v.co.z>1.44]; dl=rbf(np.array([v.co[:] for v in vs])); warp={}
for v,d in zip(vs,dl):
    k=min(1,max(0,(v.co.z-1.46)/.05)); warp[v]=V(d)*k*k*(3-2*k)
for v in bm.verts:
    v[ox]=v.co; v[lipl]=v[D].get(gi["lips"],0)
    if v in warp: v.co=v.co+warp[v]
bm.normal_update()
# --- texture atlas from front + side reference
from PIL import Image
srgb=lambda a:np.where(a<=.04045,a/12.92,((a+.055)/1.055)**2.4)
IF=np.asarray(Image.open(S+"/img/tf2.png").convert("RGB")).astype(np.float32)/255; IS=np.asarray(Image.open(S+"/img/ts2.png").convert("RGB")).astype(np.float32)/255
nose=min((v.co.y for v in bm.verts if abs(v.co.x)<.012 and ze-.06<v.co.z<ze-.02)); EF=-.062
UN,UE=.838,.512; bs=(UN-UE)/(EF-nose); print("nose y",round(nose,3),"side scale",round(1/bs,3))
def samp(I,u,v):
    h,w=I.shape[:2]; x=np.clip(u*w-.5,0,w-1.001); y=np.clip(v*h-.5,0,h-1.001); xi=x.astype(int); yi=y.astype(int); fx=(x-xi)[:,None]; fy=(y-yi)[:,None]
    return (I[yi,xi]*(1-fx)+I[yi,xi+1]*fx)*(1-fy)+(I[yi+1,xi]*(1-fx)+I[yi+1,xi+1]*fx)*fy
cheek=samp(IF,np.array([.36,.64,.5,.38,.62]),np.array([.55,.55,.30,.52,.52])); SKC=np.median(cheek,0); print("skin",SKC.round(3))
HAIRC=np.array([.055,.05,.05])
def albedo(P,N,ear=None):
    vv=ve+(ze-P[:,2])/s_; f=samp(IF,ue+P[:,0]/s_,vv); d=samp(IS,UN-(P[:,1]-nose)*bs,vv)
    wf=np.clip((-N[:,1]-.30)/.45,0,1)**1.5; ws=np.clip((np.abs(N[:,0])-.25)/.5,0,1)**1.5+np.clip(N[:,1],0,1)+1e-4
    ok=lambda c:1-np.clip((c.min(1)-.60)/.06,0,1)
    wf=wf*ok(f); ws=ws*ok(d)*(1-.92*np.clip(wf*1.3,0,1)); t=wf+ws; c=(f*wf[:,None]+d*ws[:,None]+HAIRC*1e-3)/(t+1e-3)[:,None]
    nk=np.clip((1.505-P[:,2])/.03,0,1)[:,None]; c=c*(1-nk)+SKC*nk
    if ear is not None: c=c*(1-ear[:,None])+SKC*np.array([.93,.88,.86])*ear[:,None]
    return np.clip(c,0,1)
SKT=np.array([.555,.372,.285]); GAIN=SKT/SKC
uvl=bm.loops.layers.uv.active or bm.loops.layers.uv[0]; earg=gi["ears"]
HF=[f for f in bm.faces if min(v.co.z for v in f.verts)>1.465 and all(v[D].get(gi["head"],0)+v[D].get(gi["neck_01"],0)>.5 for v in f.verts)]
uvs=np.array([l[uvl].uv[:] for f in HF for l in f.loops]); lo,hi=uvs.min(0),uvs.max(0); N_=1024; print("uv box",lo.round(3),hi.round(3))
isear={v:v[D].get(earg,0) for f in HF for v in f.verts}
pos=np.zeros((N_,N_,3),np.float32); nor=pos.copy(); er=np.zeros((N_,N_),np.float32); cov=np.zeros((N_,N_),bool)
for f in HF:
    L=list(f.loops)
    for l in L: l[uvl].uv=[(l[uvl].uv[i]-lo[i])/(hi[i]-lo[i])*.98+.01 for i in(0,1)]
    for t in range(1,len(L)-1):
        T=(L[0],L[t],L[t+1]); q=np.array([l[uvl].uv[:] for l in T])*N_; x0,y0=np.maximum(np.floor(q.min(0)).astype(int)-1,0); x1,y1=np.minimum(np.ceil(q.max(0)).astype(int)+2,N_)
        gx_,gy_=np.meshgrid(np.arange(x0,x1)+.5,np.arange(y0,y1)+.5); e0,e1=q[1]-q[0],q[2]-q[0]; det=e0[0]*e1[1]-e0[1]*e1[0]
        if abs(det)<1e-9: continue
        dx,dy=gx_-q[0,0],gy_-q[0,1]; a1=(dx*e1[1]-dy*e1[0])/det; a2=(dy*e0[0]-dx*e0[1])/det; m=(a1>-.12)&(a2>-.12)&(a1+a2<1.12)
        w=np.stack([1-a1-a2,a1,a2],-1)[m]; yy,xx=np.nonzero(m); yy+=y0; xx+=x0
        pos[yy,xx]=w@np.array([l.vert.co[:] for l in T]); nor[yy,xx]=w@np.array([l.vert.normal[:] for l in T]); er[yy,xx]=w@np.array([isear[l.vert] for l in T]); cov[yy,xx]=True
tex=np.zeros((N_,N_,3),np.float32)+SKC; nn=nor[cov]; nn/=np.linalg.norm(nn,axis=1)[:,None]+1e-9; tex[cov]=albedo(pos[cov],nn,np.clip(er[cov],0,1))
def img(name,A,flip=True):
    Image.fromarray((np.clip(A[::-1] if flip else A,0,1)*255).astype(np.uint8)).save(S+f"/{name}.png"); i=bpy.data.images.load(S+f"/{name}.png",check_existing=False); i.name=name; i.pack(); return i
def texmat(n,i,r):
    x=mat(n,(1,1,1),r); t=x.node_tree.nodes.new("ShaderNodeTexImage"); t.image=i; x.node_tree.links.new(t.outputs[0],x.node_tree.nodes["Principled BSDF"].inputs["Base Color"]); return x
tex*=GAIN; FACE=texmat("face",img("facetex",tex),.62); SK.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value=(*srgb(SKT),1); SK.node_tree.nodes["Principled BSDF"].inputs["Roughness"].default_value=.62
HFs=set(HF)
# per-vertex albedo for the hair and beard masks
hv=[v for v in bm.verts if v.co.z>1.47]; Pv=np.array([v.co[:] for v in hv]); Nv=np.array([v.normal[:] for v in hv]); lum=albedo(Pv,Nv)@np.array([.3,.59,.11]); LUM={v:float(l) for v,l in zip(hv,lum)}
for _ in range(2): LUM={v:(l+sum(LUM.get(e.other_vert(v),l) for e in v.link_edges)/max(1,len(v.link_edges)))/2 for v,l in LUM.items()}
bd={}
for v,l in LUM.items():
    if v.co.z<ze-.035 and v.co.y<-.045 and v[lipl]<.3: bd[v]=min(1,max(0,(.36-l)/.18))
for v,k in bd.items(): v.co+=v.normal*.0042*k
hairv=[]
for v,l in LUM.items():
    if isear.get(v,0)>.2: continue
    if l<.30 and (v.co.z>ze+.034 or (v.co.y>-.025 and v.co.z>1.572)): hairv.append(v)
print("hair verts",len(hairv),"beard",sum(k>.5 for k in bd.values()))
HP=[(v.co.copy(),v.normal.copy()) for v in hairv]; hset=set(hairv); HFA=[[ (x.co.copy(),x.normal.copy()) for x in f.verts] for f in bm.faces if all(x in hset for x in f.verts)]
eyeC=[V(((lr[i,0]-ue)*s_,0,ze-(lr[i,1]-ve)*s_)) for i in(468,473)]
for v in bm.verts:
    v.co=hs(v.co,min(1,v[D].get(gi["head"],0)))
    for g in list(v[D].keys()):
        if body.vertex_groups[g].name not in bones: del v[D][g]

for f in HF: f[fmi]=1
bm.normal_update(); bm.to_mesh(me); me.update(); me.materials.clear()
for m in (SK,FACE): me.materials.append(m)
for p in me.polygons: p.use_smooth=True
bvh=BVHTree.FromBMesh(bm)
armg={gi[n] for n in gi if n.startswith(("upperarm","lowerarm","hand","index","middle","ring","pinky","thumb"))}
ua={s:(bones["upperarm_"+s].head_local,bones["upperarm_"+s].tail_local) for s in "lr"}
def armw(v): return sum(w for g,w in v[D].items() if g in armg)
def armt(c):
    a,t=ua["l" if c.x>0 else "r"]; d=t-a; return (c-a).dot(d)/d.length_squared
def dup(name,keep,mats):
    m2=me.copy(); o=bpy.data.objects.new(name,m2); bpy.context.scene.collection.objects.link(o)
    for g in body.vertex_groups: o.vertex_groups.new(name=g.name)
    x=bmesh.new(); x.from_mesh(m2); d=x.verts.layers.deform.verify(); l=x.verts.layers.float_vector["orig"]
    bmesh.ops.delete(x,geom=[f for f in x.faces if not all(keep(v,V(v[l]),v[d]) for v in f.verts)],context='FACES')
    m2.materials.clear(); [m2.materials.append(k) for k in mats]
    return o,x
def fin(o,x,thick=0,sub=0):
    x.normal_update(); x.to_mesh(o.data); x.free()
    for p in o.data.polygons: p.use_smooth=True
    bpy.context.view_layer.objects.active=o
    for n,k in (("sol",thick),("sub",sub)):
        if not k: continue
        if n=="sol": q=o.modifiers.new(n,"SOLIDIFY"); q.thickness=k; q.offset=0
        else: q=o.modifiers.new(n,"SUBSURF"); q.levels=k
        with bpy.context.temp_override(object=o,active_object=o): bpy.ops.object.modifier_apply(modifier=n)
def cut(x,co,no,sel=None):
    g=[*x.verts,*x.edges,*x.faces] if sel is None else [e for f in x.faces if all(sel(v) for v in f.verts) for e in (f,*f.edges,*f.verts)]
    bmesh.ops.bisect_plane(x,geom=list(set(g)),plane_co=co,plane_no=no,clear_outer=True,dist=1e-5)
def smooth(x,n,f=.5):
    for _ in range(n): bmesh.ops.smooth_vert(x,verts=[v for v in x.verts if not v.is_boundary],factor=f,use_axis_x=True,use_axis_y=True,use_axis_z=True)
def aw(d): return sum(w for g,w in d.items() if g in armg)
neck=gi["neck_01"]; head=gi["head"]
# T-shirt
tee,x=dup("tee",lambda v,c,d: c.z>.80 and (armt(c)<.95 or aw(d)<.35) and not(aw(d)<.35 and abs(c.x)>.3) and d.get(head,0)<.45 and c.z<1.54 and not (aw(d)>.6 and armt(c)>.9) ,[TEE])
d=x.verts.layers.deform.verify(); l=x.verts.layers.float_vector["orig"]
for s,sg in (("l",1),("r",-1)):
    a,t=ua[s]; dr=(t-a); cut(x,a+dr*.70,dr.normalized(),lambda v,sg=sg:v.co.x*sg>.17 and aw(v[d])>.25)
cut(x,V((0,0,.865)),V((0,0,-1))); CP=lambda y,o=0:NB+o+.42*y
NB=bones['neck_01'].head_local.z+.004; cut(x,V((0,0,NB)),V((0,-.42,1)).normalized())
x.normal_update(); smooth(x,5); x.normal_update()
for v in x.verts:
    k=min(1,max(0,(1.36-v.co.z)/.4)); arm=min(1,aw(v[d])); v.co+=v.normal*(.013+.012*k*(1-arm)+.010*arm*max(0,armt(v.co)))
smooth(x,3)
COL=sorted([v.co.copy() for v in x.verts if v.is_boundary and v.co.z>1.40 and abs(v.co.x)<.13],key=lambda c:math.atan2(c.y,c.x)); print('collar',len(COL)); fin(tee,x,.007)
# shorts
sh,x=dup("shorts",lambda v,c,d: .46<c.z<1.02 and aw(d)<.3,[SHO])
cut(x,V((0,0,.975)),V((0,0,1))); cut(x,V((0,0,.545)),V((0,0,-1))); x.normal_update(); smooth(x,8); x.normal_update()
for v in x.verts:
    k=min(1,max(0,(.92-v.co.z)/.35)); n=v.normal.copy()
    if abs(v.co.x)<.05: n*=.4
    v.co+=n*(.011+.020*k)
fin(sh,x,.007)
# socks
so,x=dup("socks",lambda v,c,d: .078<c.z<.24,[WH]); cut(x,V((0,0,.175)),V((0,0,1))); x.normal_update()
for v in x.verts: v.co+=v.normal*.006
fin(so,x,.004)
# hair: thousands of small curls merged into one volume
rng=np.random.default_rng(7); ar=np.array([sum(((q[0][0]-q[i][0]).cross(q[0][0]-q[i+1][0])).length/2 for i in range(1,len(q)-1)) for q in HFA]); pick=rng.choice(len(HFA),3400,p=ar/ar.sum())
top=max(p.z for p,_ in HP); hb=bmesh.new()
def thick(p,n): return .0030+.019*max(0,n.z)**.9+(.004 if p.y<-.07 and n.z>.2 else 0)
for i in pick:
    q=HFA[i]; w=rng.dirichlet(np.ones(len(q))); p=sum((c*float(k) for (c,_),k in zip(q,w)),V()); n=sum((m*float(k) for (_,m),k in zip(q,w)),V()).normalized(); t=thick(p,n); r=rng.uniform(.0034,.0056)
    d=(n+V((0,-.10,.30))*min(1,t/.02)).normalized(); 
    for h in (t*rng.uniform(.72,1.12),t*.40): bmesh.ops.create_icosphere(hb,subdivisions=1,radius=r if h>t*.5 else .0065,matrix=Matrix.Translation(hs(p+d*max(h,.001)))@Matrix.Diagonal((1,1,1,1)))
hm=bpy.data.meshes.new("hair"); hb.to_mesh(hm); hair=bpy.data.objects.new("hair",hm); bpy.context.scene.collection.objects.link(hair)
def app(o,t,**k):
    q=o.modifiers.new("m",t); [setattr(q,a,z) for a,z in k.items()]
    with bpy.context.temp_override(object=o,active_object=o): bpy.ops.object.modifier_apply(modifier="m")
app(hair,"REMESH",mode="VOXEL",voxel_size=.0024,use_smooth_shade=True); app(hair,"SMOOTH",factor=.3,iterations=1); app(hair,"DECIMATE",ratio=.18)
HR.node_tree.nodes["Principled BSDF"].inputs["Roughness"].default_value=.82; HR.node_tree.nodes["Principled BSDF"].inputs["Specular IOR Level"].default_value=.10; hair.data.materials.append(HR); print("hair tris",len(hair.data.polygons))
def rigid(o,bone):
    g=o.vertex_groups.get(bone) or o.vertex_groups.new(name=bone); g.add(range(len(o.data.vertices)),1,'REPLACE')
rigid(hair,"head"); parts=[tee,sh,so,hair]
def add(name,fn,m,bone,smoothf=True):
    x=bmesh.new(); fn(x); k=bpy.data.meshes.new(name); x.to_mesh(k); o=bpy.data.objects.new(name,k); bpy.context.scene.collection.objects.link(o)
    k.materials.append(m); [setattr(p,"use_smooth",smoothf) for p in k.polygons]; rigid(o,bone); parts.append(o); return o
def tube(name,pts,r,m,bone,cyc=False):
    cu=bpy.data.curves.new(name,'CURVE'); cu.dimensions='3D'; cu.bevel_depth=r; cu.bevel_resolution=2; sp=cu.splines.new('POLY'); sp.points.add(len(pts)-1); sp.use_cyclic_u=cyc
    for q,p in zip(sp.points,pts): q.co=(*p,1)
    t=bpy.data.objects.new(name,cu); bpy.context.scene.collection.objects.link(t); dg=bpy.context.evaluated_depsgraph_get(); k=bpy.data.meshes.new_from_object(t.evaluated_get(dg)); bpy.data.objects.remove(t)
    o=bpy.data.objects.new(name,k); bpy.context.scene.collection.objects.link(o); k.materials.clear(); k.materials.append(m); [setattr(p,"use_smooth",True) for p in k.polygons]; rigid(o,bone); parts.append(o); return o

EYEM=texmat("eyes",img("eyetex",(IF*.92)[int(.385*IF.shape[0]):int(.505*IF.shape[0]),int(.30*IF.shape[1]):int(.70*IF.shape[1])],False),.25)
for k,(c0,rx) in enumerate(zip(eyeC,(1,1))):
    h=bvh.ray_cast(hs(V((c0.x,-1,c0.z))),V((0,1,0)))[0]; ey=V((c0.x,-.1265 if h is None else 0,c0.z)); lid=min((v.co.y for v in bm.verts if (v.co-hs(V((c0.x,v.co.y,c0.z)))).length<.02 and abs(v.co.z-hs(c0).z)<.02 and v.co.y<-.08),default=-.13)
    R_=.0150*HS; cen=hs(c0); cen.y=lid+R_+.0032
    def mk(x): bmesh.ops.create_uvsphere(x,u_segments=24,v_segments=16,radius=R_,matrix=Matrix.Translation(cen))
    o=add("eye",mk,EYEM,"head"); uv=o.data.uv_layers.new(name=me.uv_layers[0].name)
    for lp in o.data.loops:
        p=o.data.vertices[lp.vertex_index].co; x=piv.x+(p.x-piv.x)/HS; z=piv.z+(p.z-piv.z)/HS; uv.data[lp.index].uv=((ue+x/s_-.30)/.40,1-(ve+(ze-z)/s_-.385)/.12)
# glasses, measured on the approved portrait
GLm=lambda u,v:hs(V(((u-ue)*s_,0,ze-(v-ve)*s_)))
fy=min(v.co.y for v in bm.verts if abs(v.co.z-hs(V((0,0,ze))).z)<.012 and abs(v.co.x)<.012)-.004
for sg,uc in((-1,.379),(1,.6185)):
    c=GLm(uc,.4735); W=.096*s_*HS; H=.0735*s_*HS; ring=[]
    for i in range(48):
        a=2*math.pi*i/48; ca,sa=math.cos(a),math.sin(a); f=lambda q,p:math.copysign(abs(q)**p,q); y_=f(sa,.80); w_=W*(1-.15*max(0,-y_)); ring.append((c.x+w_*f(ca,.78)+sg*.0012*max(0,-y_),fy+.010*(max(0,ca*sg))**2,c.z+H*y_+(.0015 if sa>0 else 0)))
    tube("rim",ring,.0021,GL,"head",True); outx=c.x+sg*W
    ear=hs(V((sg*(.262*s_-.006),-.050,ze+.004))); tube("temple",[(outx,fy+.010,c.z+H*.55),(outx+sg*.004,fy+.018,c.z+H*.55),(ear.x+sg*.002,ear.y-.03,ear.z+.006),(ear.x+sg*.002,ear.y,ear.z)],.0021,GL,"head")
a,b_=GLm(.44,.402),GLm(.557,.402); tube("br1",[(a.x,fy,a.z),(b_.x,fy,b_.z)],.0019,GL,"head")
a,b_,m_=GLm(.470,.452),GLm(.527,.452),GLm(.4985,.436); tube("br2",[(a.x,fy,a.z),(m_.x,fy-.001,m_.z),(b_.x,fy,b_.z)],.0019,GL,"head")
# gold chain + white bracelet
GO=mat("gold",(.75,.50,.14),.28,.9); cz=1.452; ch=[]
tube("rib",[c+V((0,0,.001)) for c in COL],.0050,TEE,"spine_03",True)
for i in range(44):
    a=2*math.pi*i/44; dr=V((math.cos(a),math.sin(a),0)); z=CP(.075*math.sin(a),.010+.006*abs(math.cos(a))); h=bvh.ray_cast(V((0,-.01,z))+dr*.4,-dr)[0]; ch.append((h+dr*.0022) if h else V((0,-.01,z))+dr*.07)
tube("chain",ch,.0016,GO,"neck_01",True)
# shoes: the user's own trainers (see shoe.py)
import shoe
shoe.atlas(S+"/shoetex.png"); si=bpy.data.images.load(S+"/shoetex.png"); si.name="shoetex"; si.pack(); SHM=texmat("shoetex",si,.75)
SHOE={}
POD=mat("shoepod",tuple(srgb(np.array(shoe.C["pod"])/255)),.7); LAC=mat("shoelace",tuple(srgb(np.array(shoe.C["lace"])/255)),.8); COLL=mat("shoecollar",tuple(srgb(np.array(shoe.C["collar"])/255)),.85); LAB=mat("shoelabel",tuple(srgb(np.array(shoe.C["label"])/255)),.6); MIDS=mat("shoemid",tuple(srgb(np.array(shoe.C["sole"])/255)),.7)
for s,sg in (("l",1),("r",-1)):
    f=np.array([v.co[:] for v in bm.verts if v.co.x*sg>0 and v.co.z<.075]); y0,y1=f[:,1].min(),f[:,1].max()
    toe=f[f[:,1]<y0+.06].mean(0); hl=f[f[:,1]>y1-.05].mean(0); d=np.array([toe[0]-hl[0],toe[1]-hl[1]]); ang=math.atan2(d[0],-d[1]); Ln=(y1-y0)+.030
    cen_=np.array([(toe[0]+hl[0])/2,(y0+y1)/2-.004]); ca,sa=math.cos(ang),math.sin(ang)
    def W(p,o=0.0): # shoe space (lateral +x) -> body space
        x,y,z=p[0]*sg,p[1],p[2]; return V((cen_[0]+x*ca-y*sa,cen_[1]+x*sa+y*ca,z-.012+o))
    p0_=len(parts); sv,sf,suv,t_,lat_,med_=shoe.loft(Ln); k=bpy.data.meshes.new("shoe"); k.from_pydata([W(p) for p in sv],[],[q if sg>0 else q[::-1] for q in sf]); o=bpy.data.objects.new("shoe",k); bpy.context.scene.collection.objects.link(o); k.materials.append(SHM)
    uv=k.uv_layers.new(name=me.uv_layers[0].name)
    for p in k.polygons:
        p.use_smooth=True; us=[suv[k.loops[i].vertex_index] for i in p.loop_indices]; tp=[q[1]<.5 for q in us]; mixed=any(tp) and not all(tp)
        for i,q in zip(p.loop_indices,us):
            vi=sv[k.loops[i].vertex_index]
            uv.data[i].uv=(q[0],.5*(.5+vi[0]/.108)) if (sum(tp)>=2) else (q[0],.5+.5*min(1,vi[2]/.112))
    k.validate(); rigid(o,"foot_"+s); parts.append(o)
    # rubber pods and midsole edge
    for i,u in enumerate(np.linspace(.035,.955,11)):
        for side_ in (1,-1):
            w=float(np.interp(u,t_,lat_ if side_>0 else med_)); c=W((side_*(w*.66),Ln/2-Ln*u,.0095+.010*max(0,(u-.86)/.14)**2)); r=.0155
            add("pod",lambda x:bmesh.ops.create_icosphere(x,subdivisions=2,radius=r,matrix=Matrix.Translation(c)@Matrix.Rotation(ang,4,'Z')@Matrix.Diagonal((1.12,.98,.60,1))),POD,"foot_"+s)
    # padded collar, tongue, label, laces
    ring=[]
    for i in range(24):
        a=2*math.pi*i/24; u=.200+.196*math.cos(a); x=.0375*math.sin(a); z=.080+.022*max(0,math.cos(a))+.014*max(0,-math.cos(a)); ring.append(W((x,Ln/2-Ln*u,z+.006)))
    tube("collar",ring,.0078,COLL,"foot_"+s,True)
    tg=[W((0,Ln/2-Ln*u,z)) for u,z in((.53,.086),(.455,.106),(.395,.130))]
    def tongue(x):
        vs_=[[x.verts.new(c+W((q,0,0))-W((0,0,0))+V((0,0,-.10*abs(q)**1.2*3))) for q in(-.030,-.015,0,.015,.030)] for c in tg]
        for a_,b__ in zip(vs_,vs_[1:]):
            for j in range(4): x.faces.new((a_[j],a_[j+1],b__[j+1],b__[j]))
        bmesh.ops.solidify(x,geom=x.faces[:],thickness=.009)
    add("tongue",tongue,COLL,"foot_"+s)
    def label(x):
        a_=[x.verts.new(W((q,Ln/2-Ln*u-.0055,z+.0135))) for q,u,z in((-.016,.452,.1035),(.016,.452,.1035),(.016,.402,.1235),(-.016,.402,.1235))]; x.faces.new(a_ if sg>0 else a_[::-1]); bmesh.ops.solidify(x,geom=x.faces[:],thickness=-.0015)
    add("label",label,LAB,"foot_"+s,False)
    sb=BVHTree.FromPolygons([v.co[:] for v in k.vertices],[p.vertices[:] for p in k.polygons])
    def on(x,u,up=.0032):
        q=W((x,Ln/2-Ln*u,0)); h=sb.ray_cast(V((q.x,q.y,.4)),V((0,0,-1)))[0]; return (h or V((q.x,q.y,.08)))+V((0,0,up))
    rows=[.475,.515,.555,.595,.635]
    for i,u in enumerate(rows):
        w=.027-.0022*i; tube("lace",[on(w*q,u,.0034) for q in(-1,-.5,0,.5,1)],.0027,LAC,"foot_"+s)
        if i<len(rows)-1:
            for q in(1,-1): tube("lace",[on(w*q*(1-2*z),u+(rows[i+1]-u)*z,.0046) for z in(0,.25,.5,.75,1)],.0025,LAC,"foot_"+s)
    for q in(1,-1): tube("bow",[on(0,.475,.008),on(.016*q,.485,.012),on(.032*q,.52,.006),on(.030*q,.50,.006),on(0,.478,.008)],.0023,LAC,"foot_"+s)
    for q in parts[p0_:]: SHOE[q]=(cen_[0],cen_[1],ca,sa,Ln)
# the front of each shoe follows the toe joint, so the sole bends when the heel lifts
for o in parts:
    g=o.vertex_groups
    for s_,sg in (("l",1),("r",-1)):
        fg=g.get("foot_"+s_)
        if fg is None or o in (so,) or "ball_"+s_ in [q.name for q in g if q.name in bones and o not in SHOE]: continue
        if o not in SHOE: continue
        cx,cy,ca,sa,Ln_=SHOE[o]; bg=g.get("ball_"+s_) or g.new(name="ball_"+s_)
        for v in o.data.vertices:
            y=-(v.co.x-cx)*sa+(v.co.y-cy)*ca; u=(Ln_/2-y)/Ln_; k=min(1,max(0,(u-.655)/.10)); k=k*k*(3-2*k)
            fg.add([v.index],1-k,'REPLACE'); bg.add([v.index],k,'REPLACE')
# watch on left wrist
fa=bones["lowerarm_l"]; ax=(fa.tail_local-fa.head_local).normalized(); wc=fa.head_local.lerp(fa.tail_local,.90)
near=[v.co for v in bm.verts if v.co.x>0 and abs((v.co-wc).dot(ax))<.012 and (v.co-wc).length<.07]; wc=sum(near,V())/len(near); rr=[((p-wc)-(p-wc).dot(ax)*ax).length for p in near]; R=max(rr)*.97+.002
q=ax.to_track_quat('Z','Y').to_matrix().to_4x4()
add("strap",lambda x:bmesh.ops.create_cone(x,cap_ends=False,segments=28,radius1=R,radius2=R,depth=.022,matrix=Matrix.Translation(wc)@q),GL,"lowerarm_l"); app(parts[-1],"SOLIDIFY",thickness=.004,offset=1); rigid(parts[-1],"lowerarm_l")
out=((V((0,0,1))-V((0,0,1)).dot(ax)*ax)+V((.5,0,0))).normalized(); out=(out-out.dot(ax)*ax).normalized()
add("dial",lambda x:bmesh.ops.create_cone(x,cap_ends=True,segments=28,radius1=.021,radius2=.019,depth=.010,matrix=Matrix.Translation(wc+out*(R+.003))@out.to_track_quat('Z','Y').to_matrix().to_4x4()),GL,"lowerarm_l")
fa=bones["lowerarm_r"]; ax=(fa.tail_local-fa.head_local).normalized(); wc=fa.head_local.lerp(fa.tail_local,.93)
near=[v.co for v in bm.verts if v.co.x<0 and abs((v.co-wc).dot(ax))<.012 and (v.co-wc).length<.07]; wc=sum(near,V())/len(near); R=max(((p-wc)-(p-wc).dot(ax)*ax).length for p in near)+.0015
e1=ax.orthogonal().normalized(); e2=ax.cross(e1); tube("bracelet",[wc+(e1*math.cos(t)+e2*math.sin(t))*R for t in [2*math.pi*i/28 for i in range(28)]],.0018,WH,"lowerarm_r",True)
# hide body under clothes
bmesh.ops.delete(bm,geom=[v for v in bm.verts if ((.60<v.co.z<1.38) and armw(v)<.25) or (armw(v)>=.25 and armt(v.co)<.45 and v.co.z>.9 ) or v.co.z<.10],context='VERTS')
bm.to_mesh(me); bm.free()
mx={p.index for p in me.polygons}; la=me.attributes["fm"].data
for p in me.polygons: p.material_index=1 if la[p.index].value else 0; p.use_smooth=True
with bpy.context.temp_override(active_object=body,object=body,selected_editable_objects=[body]+parts,selected_objects=[body]+parts): bpy.ops.object.join()
body.name="Avatar"; body.parent=rig; q=body.modifiers.new("Armature","ARMATURE"); q.object=rig
bpy.data.objects.remove(b)
print("faces",len(body.data.polygons),"mats",len(body.data.materials))
bpy.ops.wm.save_as_mainfile(filepath=S+"/avatar.blend")
for a in list(body.data.attributes):
    if a.name in("orig","lip","fm"): body.data.attributes.remove(a)
bpy.ops.export_scene.gltf(filepath=S+"/avatar_base.glb",export_format='GLB',export_animations=False,export_yup=True,export_texcoords=True,export_image_format='JPEG',export_image_quality=90,export_skins=True,export_morph=False,export_apply=False)
print("base GLB",os.path.getsize(S+"/avatar_base.glb"))
