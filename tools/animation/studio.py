import os
import bpy,sys
from mathutils import Vector as V
def studio(cam,look,lens=60,res=(480,600),bg=.62):
    sc=bpy.context.scene; sc.render.engine='CYCLES'; sc.cycles.samples=20; sc.cycles.use_denoising=True; sc.render.resolution_x,sc.render.resolution_y=res; sc.view_settings.view_transform='Standard'
    w=bpy.data.worlds.new("w"); sc.world=w; w.use_nodes=True; w.node_tree.nodes["Background"].inputs[0].default_value=(bg,bg,bg*1.01,1); w.node_tree.nodes["Background"].inputs[1].default_value=.75
    c=bpy.data.objects.new("cam",bpy.data.cameras.new("cam")); c.data.lens=lens; sc.collection.objects.link(c); sc.camera=c; c.location=cam; c.rotation_euler=(V(look)-V(cam)).to_track_quat('-Z','Y').to_euler()
    for p,e,s in (((2.2,-2.6,3.2),170,2),((-2.8,-1.5,2.2),70,2.5),((-1.2,2.6,2.8),150,1.5)):
        l=bpy.data.objects.new("l",bpy.data.lights.new("l","AREA")); l.data.energy=e; l.data.size=s; l.location=p; l.rotation_euler=(V(look)-V(p)).to_track_quat('-Z','Y').to_euler(); sc.collection.objects.link(l)
if __name__=="__main__":
    S=os.environ["SPOTTER_WORK"]; bpy.ops.wm.open_mainfile(filepath=S+"/avatar.blend")
    k=sys.argv[-1]; a={"full":((1.3,-4.6,1.3),(0,0,.90),82,(480,760)),"face":((0,-2.2,1.62),(0,0,1.60),170,(560,560)),"hero":((.95,-3.4,1.45),(0,0,1.28),105,(1100,1100)),"feet":((1.15,-.95,.42),(.05,-.06,.05),62,(900,560)),"tq":((1.1,-1.9,1.68),(0,0,1.60),170,(560,560))}[k]
    studio(*a); bpy.context.scene.render.filepath=S+f"/img/av_{k}.png"; bpy.ops.render.render(write_still=True)
