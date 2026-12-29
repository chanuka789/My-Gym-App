import os
import bpy,bmesh,math,sys,os
from mathutils import Vector as V, Matrix
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from studio import studio
S=os.environ["SPOTTER_WORK"]
bpy.ops.wm.open_mainfile(filepath=S+"/avatar.blend"); sc=bpy.context.scene
rig=bpy.data.objects[[o.name for o in bpy.data.objects if o.type=='ARMATURE'][0]]
def mat(n,c,r=.5,m=0):
    x=bpy.data.materials.new(n); x.use_nodes=True; p=x.node_tree.nodes["Principled BSDF"]; p.inputs["Base Color"].default_value=(*c,1); p.inputs["Roughness"].default_value=r; p.inputs["Metallic"].default_value=m; return x
FR=mat("frame",(.30,.32,.35),.38,.25); PAD=mat("pad",(.55,.018,.022),.42); BK=mat("black",(.02,.02,.022),.5); ST=mat("steel",(.6,.6,.62),.22,.9); YL=mat("pin",(.9,.6,.02),.4)
def box(n,c,s,m,parent=None,bev=.012,rot=None):
    x=bmesh.new(); bmesh.ops.create_cube(x,size=1); 
    for v in x.verts: v.co=V((v.co.x*s[0],v.co.y*s[1],v.co.z*s[2]))
    if bev: bmesh.ops.bevel(x,geom=x.edges[:],offset=min(bev,min(s)*.45),segments=3,affect='EDGES',profile=.6)
    if rot: x.transform(rot.to_4x4())
    x.transform(Matrix.Translation(V(c))); k=bpy.data.meshes.new(n); x.to_mesh(k); x.free(); k.materials.append(m); [setattr(p,"use_smooth",True) for p in k.polygons]
    o=bpy.data.objects.new(n,k); sc.collection.objects.link(o); o.parent=parent; return o
def beam(n,a,b,w,m,parent=None,d=None):
    a,b=V(a),V(b); q=(b-a).to_track_quat('Z','Y').to_matrix(); return box(n,(a+b)/2,(w,d or w,(b-a).length),m,parent,.01,q)
def tube(n,pts,r,m,parent=None):
    cu=bpy.data.curves.new(n,'CURVE'); cu.dimensions='3D'; cu.bevel_depth=r; cu.bevel_resolution=3; cu.use_fill_caps=True; sp=cu.splines.new('POLY'); sp.points.add(len(pts)-1)
    for q,p in zip(sp.points,pts): q.co=(*p,1)
    t=bpy.data.objects.new(n,cu); sc.collection.objects.link(t); k=bpy.data.meshes.new_from_object(t.evaluated_get(bpy.context.evaluated_depsgraph_get())); bpy.data.objects.remove(t)
    k.materials.clear(); k.materials.append(m); [setattr(p,"use_smooth",True) for p in k.polygons]; o=bpy.data.objects.new(n,k); sc.collection.objects.link(o); o.parent=parent; return o
B=rig.pose.bones; R0={b.name:b.matrix_local.copy() for b in rig.data.bones}; hd=lambda n:rig.data.bones[n].head_local.copy(); tl=lambda n:rig.data.bones[n].tail_local.copy()
SEAT=.412; hipz=SEAT+.115; dz=hipz-hd("thigh_l").z; root=V((0,.0,dz))
sh={s:hd("upperarm_"+s)+root for s in "lr"}; Lu=(tl("upperarm_l")-hd("upperarm_l")).length; Lf=(tl("lowerarm_l")-hd("lowerarm_l")).length
print("shoulder",sh["l"][:],Lu,Lf)
# --- machine
box("floor",(0,.1,-.03),(4.5,4.5,.03),mat("floor",(.10,.10,.105),.8),None,0)
box("seat",(0,-.10,SEAT-.035),(.36,.40,.07),PAD,None,.03); box("back",(0,.135,SEAT+.42),(.28,.075,.66),PAD,None,.03)
beam("post",(0,-.06,-.01),(0,-.06,SEAT-.07),.075,FR); beam("backpost",(0,.21,0),(0,.21,1.05),.075,FR); beam("base",(0,-.35,.03),(0,.75,.03),.07,FR); beam("cross",(-.98,.29,.03),(.45,.29,.03),.07,FR); beam("seatlink",(0,-.06,.27),(0,.21,.27),.06,FR)
sx=-.98; [beam("tower",(sx+d,.29,0),(sx+d,.29,1.75),.05,FR) for d in(-.17,.17)]; beam("ttop",(sx-.19,.29,1.75),(sx+.19,.29,1.75),.08,FR)
[tube("rod",[(sx+d,.29,.06),(sx+d,.29,1.72)],.008,ST) for d in(-.07,.07)]
N=15; sel=5; stack=bpy.data.objects.new("lift",None); sc.collection.objects.link(stack)
for i in range(N):
    z=.10+.036*i; box("plate",(sx,.29,z),(.26,.13,.032),BK,stack if i>=N-sel else None,.004)
box("pinknob",(sx,.21,.10+.036*(N-sel)),(.03,.045,.022),YL,stack,.008); tube("cable",[(sx,.29,.10+.036*N),(sx,.29,1.15)],.004,ST,stack); tube("cable2",[(sx,.292,.9),(sx,.292,1.72)],.004,ST)
arms={}
PR=.035 # pad half depth
for s,sg in(("l",1),("r",-1)):
    e=bpy.data.objects.new("arm_"+s,None); sc.collection.objects.link(e); px,py=sh[s].x,sh[s].y; e.location=(px,py,0); arms[s]=e
    ez=sh[s].z-.03; r=Lu*sg; f=-.075  # local: arm points +x*sg ; body side faces -y(local front) => pad sits in front of forearm
    box("fpad",(r,f-.02,ez+.13),(.15,.065,.30),PAD,e,.028); box("fplate",(r+.0*sg,f-.062,ez+.13),(.12,.018,.24),FR,e,.006)
    beam("arm1",(0,.0,.36),(r*.9,f-.07,ez-.12),.05,FR,e); beam("arm2",(r*.9,f-.07,ez-.14),(r,f-.075,ez+.30),.042,FR,e)
    tube("handle",[(r,f-.075,ez+.28),(r,f-.05,ez+.36),(r,f+.005,ez+.385),(r,f+.075,ez+.385) ],.015,BK,e)
    tube("grip",[(r-.055,-.052,ez+.385),(r+.055,-.052,ez+.385)],.016,BK,e)
    beam("pivot",(px,py,.30),(px,py,.39),.07,FR); beam("pl",(px,py,.33),(0,.21,.33),.05,FR)
# --- pose helpers
def frame(u,h): u=u.normalized(); h=(h-h.dot(u)*u).normalized(); return Matrix((u,h,u.cross(h))).transposed()
def rot(u0,h0,u1,h1): return frame(u1,h1)@frame(u0,h0).inverted()
def put(n,R,head=None):
    m=(R@R0[n].to_3x3()).to_4x4(); m.translation=head if head is not None else V(); pb=B[n]
    if head is None: m.translation=pb.parent.matrix@pb.parent.bone.matrix_local.inverted()@R0[n].translation
    pb.matrix=m; bpy.context.view_layer.update()
dirn=lambda n:(tl(n)-hd(n)).normalized()
FING=["index","middle","ring","pinky"]
def pose(p):
    ang=math.radians(-8+90*p)   # 0 = arm straight out to the side, + = forward
    I=Matrix.Identity(3); put("pelvis",I,hd("pelvis")+root)
    put("spine_03",Matrix.Rotation(math.radians(2-3*p),3,'X')); put("head",Matrix.Rotation(math.radians(1.5),3,'X'))
    for s,sg in(("l",1),("r",-1)):
        u=V((sg*math.cos(ang),-math.sin(ang),-.03)).normalized(); f=V((0,0,1)); fw=V((-sg*math.sin(ang),-math.cos(ang),0))
        u0,f0=dirn("upperarm_"+s),dirn("lowerarm_"+s); h0=u0.cross(f0)
        put("clavicle_"+s,Matrix.Rotation(-sg*math.radians(12*p-2),3,'Z')@Matrix.Rotation(-sg*math.radians(4),3,'Y'))
        put("upperarm_"+s,rot(u0,h0,u,u.cross(f))); 
        # hand: palm normal from rest fingers
        k0=(hd("middle_01_"+s)-hd("hand_"+s)).normalized(); a0=(hd("index_01_"+s)-hd("pinky_01_"+s)); pn=k0.cross(a0)*sg; pn.normalize()
        Rh=rot(k0,pn,f,fw)
        Rf_h=rot(u0,h0,u,u.cross(f)); Rf=rot(f0,h0,f,u.cross(f)); pr=rot(f0,pn,f,fw)
        q=Rf.to_quaternion().slerp(pr.to_quaternion(),.6).to_matrix(); put("lowerarm_"+s,rot(f0,q.inverted()@V(u),f,V(u))); put("hand_"+s,Rh)
        side=f.cross(fw)  # curl axis
        for g in FING:
            for j,a in((1,62),(2,78),(3,45)):
                n=f"{g}_0{j}_{s}"; tot=sum(x for i,x in((1,62),(2,78),(3,45)) if i<=j); put(n,Matrix.Rotation(math.radians(tot),3,side)@Rh)
        for j,a in((1,18),(2,40),(3,60)): put(f"thumb_0{j}_{s}",Matrix.Rotation(math.radians(a),3,side)@Rh)
        t1=V((sg*.17,-1,-.03)); c1=V((sg*.03,-.02,-1)); t0,c0=dirn("thigh_"+s),dirn("calf_"+s); hx=V((1,0,0))
        put("thigh_"+s,rot(t0,hx,t1,V((1,sg*.17,0)))); put("calf_"+s,rot(c0,hx,c1,V((1,sg*.17,0)))); put("foot_"+s,Matrix.Rotation(sg*math.radians(8),3,'Z'))
        arms[s].rotation_euler=(0,0,-sg*ang)
    stack.location.z=.24*p
if __name__=="__main__":
    a=sys.argv; mode=a[a.index("--")+1]; fr=[float(x) for x in a[a.index("--")+2].split(",")]
    cams={"q":((1.75,-3.3,1.55),(-.17,0,.80),52),"f":((-.1,-4,1.15),(-.17,0,.82),58),"s":((3.6,-.9,1.3),(0,-.1,.8),55)}
    studio(*cams[mode],res=(600,640)); print("foot z",)
    for p in fr:
        pose(p); print(p,"ankle",[round(x,3) for x in B["foot_l"].head],"hand",[round(x,3) for x in B["hand_l"].head]); sc.render.filepath=S+f"/fr/{mode}_{int(p*1000):04d}.png"; bpy.ops.render.render(write_still=True)
