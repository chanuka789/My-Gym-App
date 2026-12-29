"""Muscle figure: a neutral grey mannequin rendered front and back, plus one soft mask per muscle group."""
import os,sys,math,bpy,bmesh
import numpy as np
from mathutils import Vector as V
S=os.environ["SPOTTER_WORK"]; OUT=sys.argv[-1]
bpy.ops.wm.open_mainfile(filepath=S+"/human0.blend"); sc=bpy.context.scene
b=bpy.data.objects["Human"]; rig=[o for o in bpy.data.objects if o.type=='ARMATURE'][0]; B=rig.data.bones
b.modifiers["Hide helpers"].show_viewport=False
dg=bpy.context.evaluated_depsgraph_get(); me=bpy.data.meshes.new_from_object(b.evaluated_get(dg),preserve_all_data_layers=True,depsgraph=dg)
o=bpy.data.objects.new("fig",me); sc.collection.objects.link(o); names=[g.name for g in b.vertex_groups]
bm=bmesh.new(); bm.from_mesh(me); D=bm.verts.layers.deform.verify(); gb=names.index("body")
bmesh.ops.delete(bm,geom=[v for v in bm.verts if v[D].get(gb,0)<.5],context='VERTS'); bm.normal_update()
W={n:np.array([v[D].get(names.index(n),0) for v in bm.verts]) for n in names if n in B}
P=np.array([v.co[:] for v in bm.verts]); N=np.array([v.normal[:] for v in bm.verts]); x,y,z=np.abs(P[:,0]),P[:,1],P[:,2]; nx=N[:,0]*np.sign(P[:,0]+1e-9); ny=N[:,1]; nz=N[:,2]
st=lambda a,lo,hi:np.clip((a-lo)/(hi-lo),0,1)**2*(3-2*np.clip((a-lo)/(hi-lo),0,1))
bx=lambda a,lo,hi,s=.018:st(a,lo-s,lo+s)*(1-st(a,hi-s,hi+s))
def seg(n): # position along a limb bone, 0..1, both sides
    t=np.zeros(len(P))
    for s,sg in(("l",1),("r",-1)):
        h,e=np.array(B[n+"_"+s].head_local),np.array(B[n+"_"+s].tail_local); d=e-h; m=P[:,0]*sg>=0; t[m]=((P[m]-h)@d)/(d@d)
    return t
def w(n): return W[n+"_l"]+W[n+"_r"]
ua,la,th,ca=seg("upperarm"),seg("lowerarm"),seg("thigh"),seg("calf"); arm=np.clip(w("upperarm")+w("lowerarm")+w("hand"),0,1); torso=np.clip(1-arm*1.4-np.clip(w("thigh")+w("calf")+w("foot"),0,1)*1.2-W["head"]*2,0,1)
front=st(-ny,-.05,.35); back=st(ny,-.05,.35); out=st(nx,.2,.75); inn=st(-nx,.15,.7); up=st(nz,.1,.7)
sh=np.array(B["upperarm_l"].head_local); hip=np.array(B["thigh_l"].head_local); wa=w("upperarm")
M={}
M["chest"]=torso*front*bx(z,1.205,1.375,.02)*(1-st(x,.17,.215))
M["front_delts"]=np.clip(wa*1.6+bx(x,.155,.24)*bx(z,1.30,1.43),0,1)*(1-st(ua,.38,.55))*st(-ny,-.1,.5)*st(x,.14,.17)
M["side_delts"]=np.clip(wa*1.6,0,1)*(1-st(ua,.42,.6))*st(nx*.8+nz*.6,.55,.85)
M["rear_delts"]=np.clip(wa*1.6+bx(x,.155,.24)*bx(z,1.30,1.43),0,1)*(1-st(ua,.38,.55))*st(ny,-.05,.5)*st(x,.14,.17)
arm_f=np.zeros(len(P))
for s,sg in(("l",1),("r",-1)): # flexor side of the arm, found from the elbow bend
    u=np.array((B["upperarm_"+s].tail_local-B["upperarm_"+s].head_local).normalized()); f=np.array((B["lowerarm_"+s].tail_local-B["lowerarm_"+s].head_local).normalized()); q=f-(f@u)*u; q/=np.linalg.norm(q); m=P[:,0]*sg>=0; arm_f[m]=N[m]@q
M["biceps"]=wa*bx(ua,.34,.95,.08)*st(arm_f,.0,.5); M["triceps"]=wa*bx(ua,.24,.97,.08)*st(-arm_f,.0,.5)
M["forearms"]=np.clip(w("lowerarm")*1.3,0,1)*bx(la,.05,.80,.1)
M["abs"]=torso*front*bx(z,.965,1.20)*(1-st(x,.065,.10)); M["obliques"]=torso*bx(z,.985,1.19)*st(x,.085,.12)*st(-ny,-.55,.1)
M["traps"]=np.clip(torso+W["neck_01"],0,1)*(back*bx(z,1.27,1.46)*(1-st(x,.02+.16*st(z,1.27,1.42),.05+.16*st(z,1.27,1.42)))+up*bx(z,1.40,1.50)*(1-st(x,.12,.16))*st(y,-.06,-.01)*.9)
M["mid_back"]=torso*back*bx(z,1.19,1.35)*(1-st(x,.085,.125)); M["lats"]=torso*st(ny,-.35,.25)*bx(z,1.03,1.29,.03)*st(x,.065+.05*st(z,1.1,1.25),.10+.05*st(z,1.1,1.25))
M["lower_back"]=torso*back*bx(z,.965,1.09)*(1-st(x,.07,.11))
leg=np.clip(w("thigh")*1.3,0,1); pel=np.clip(W["pelvis"]*1.5+leg,0,1)
M["glutes"]=pel*back*bx(z,.80,.965,.025)*st(x,.0,.02); M["hip_abductors"]=pel*st(nx,.45,.85)*bx(z,.82,.98,.025)
M["hip_flexors"]=pel*front*bx(z,.85,.955)*bx(x,.05,.15,.02); M["quads"]=leg*bx(th,.16,.93,.05)*st(-ny,-.12,.35)*(1-inn*.75); M["hamstrings"]=leg*bx(th,.18,.93,.05)*st(ny,-.02,.45)
M["adductors"]=leg*bx(th,.10,.62,.06)*st(-nx,.25,.7); M["calves"]=np.clip(w("calf")*1.3,0,1)*bx(ca,.06,.66,.08)*st(ny,-.35,.3); M["shins"]=np.clip(w("calf")*1.3,0,1)*bx(ca,.08,.75,.08)*st(-ny,.0,.5)
bm.to_mesh(me); bm.free(); [setattr(p,"use_smooth",True) for p in me.polygons]
for n,a in M.items():
    c=me.color_attributes.new("m_"+n,'FLOAT_COLOR','POINT'); a=np.clip(a,0,1); c.data.foreach_set("color",np.stack([a,a,a,np.ones_like(a)],1).astype(np.float32).ravel())
short=torso*0+np.clip(pel*bx(z,.74,.975,.004),0,1); c=me.color_attributes.new("shorts",'FLOAT_COLOR','POINT'); c.data.foreach_set("color",np.stack([short,short,short,np.ones_like(short)],1).astype(np.float32).ravel())
for obj in list(sc.objects):
    if obj not in(o,): obj.hide_render=True
sub=o.modifiers.new("s","SUBSURF"); sub.render_levels=1
sc.render.engine='CYCLES'; sc.cycles.samples=24; sc.cycles.use_denoising=True; sc.render.film_transparent=True; sc.render.resolution_x=660; sc.render.resolution_y=1000; sc.view_settings.view_transform='Standard'
w_=bpy.data.worlds.new("w"); sc.world=w_; w_.use_nodes=True; w_.node_tree.nodes["Background"].inputs[0].default_value=(1,1,1,1); w_.node_tree.nodes["Background"].inputs[1].default_value=.35
cam=bpy.data.objects.new("c",bpy.data.cameras.new("c")); sc.collection.objects.link(cam); sc.camera=cam; cam.data.type='ORTHO'; cam.data.ortho_scale=1.86
l=bpy.data.objects.new("l",bpy.data.lights.new("l","AREA")); l.data.energy=170; l.data.size=2.5; sc.collection.objects.link(l)
mt=bpy.data.materials.new("m"); mt.use_nodes=True; nt=mt.node_tree; bs=nt.nodes["Principled BSDF"]; bs.inputs["Roughness"].default_value=.55; at=nt.nodes.new("ShaderNodeVertexColor"); at.layer_name="shorts"; mix=nt.nodes.new("ShaderNodeMix"); mix.data_type='RGBA'; mix.inputs[6].default_value=(.50,.51,.53,1); mix.inputs[7].default_value=(.045,.045,.05,1); nt.links.new(at.outputs[0],mix.inputs[0]); nt.links.new(mix.outputs[2],bs.inputs["Base Color"])
em=bpy.data.materials.new("e"); em.use_nodes=True; et=em.node_tree; et.nodes.clear(); ea=et.nodes.new("ShaderNodeVertexColor"); ee=et.nodes.new("ShaderNodeEmission"); eo=et.nodes.new("ShaderNodeOutputMaterial"); et.links.new(ea.outputs[0],ee.inputs[0]); et.links.new(ee.outputs[0],eo.inputs[0])
me.materials.clear(); me.materials.append(mt)
os.makedirs(S+"/muscle",exist_ok=True)
for side,s in(("front",-1),("back",1)):
    cam.location=(0,s*4,.875); cam.rotation_euler=(V((0,0,.875))-cam.location).to_track_quat('-Z','Y').to_euler(); l.location=(1.6*-s*-1,s*2.6,2.6); l.rotation_euler=(V((0,0,1))-l.location).to_track_quat('-Z','Y').to_euler()
    me.materials[0]=mt; sc.cycles.samples=24; sc.cycles.use_denoising=True; sc.render.filepath=f"{S}/muscle/{side}_base.png"; bpy.ops.render.render(write_still=True)
    me.materials[0]=em; sc.cycles.samples=6; sc.cycles.use_denoising=False; w_.node_tree.nodes["Background"].inputs[1].default_value=0
    for n in M: ea.layer_name="m_"+n; sc.render.filepath=f"{S}/muscle/{side}_{n}.png"; bpy.ops.render.render(write_still=True)
    w_.node_tree.nodes["Background"].inputs[1].default_value=.35
from PIL import Image
os.makedirs(OUT,exist_ok=True); kept=[]
for side in("front","back"):
    base=Image.open(f"{S}/muscle/{side}_base.png"); bb=(10,10,650,990); base.crop(bb).save(f"{OUT}/{side}_base.webp",quality=88); A=np.array(base)[...,3]
    for n in M:
        m=np.array(Image.open(f"{S}/muscle/{side}_{n}.png").convert("L")).astype(float)*(A/255.)
        if m.max()<60 or (m>90).sum()<350: continue
        im=np.full((*m.shape,4),255,np.uint8); im[...,3]=m.clip(0,255); Image.fromarray(im).crop(bb).resize((320,490),Image.LANCZOS).save(f"{OUT}/{side}_{n}.webp",quality=70); kept.append(side+"_"+n)
print(len(kept),kept)
