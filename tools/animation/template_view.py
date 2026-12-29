import os
import bpy,sys
S=os.environ["SPOTTER_WORK"]; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from mathutils import Vector as V
bpy.ops.wm.open_mainfile(filepath=S+"/human0.blend"); sc=bpy.context.scene
from studio import studio
studio((0,-3,1.62),(0,0,1.62),res=(900,900)); c=sc.camera.data; c.type='ORTHO'; c.ortho_scale=.36
b=bpy.data.objects["Human"]; m=bpy.data.materials.new("s"); m.use_nodes=True; m.node_tree.nodes["Principled BSDF"].inputs[0].default_value=(.45,.25,.16,1); b.data.materials.clear(); b.data.materials.append(m)
for p in b.data.polygons: p.use_smooth=True
# eyes + brows so the detector finds a face
import bmesh
for sg in(1,-1):
    for r,o,col in((.0142,0,(.9,.9,.9)),(.008,-.0085,(.02,.01,.01))):
        x=bmesh.new(); bmesh.ops.create_uvsphere(x,u_segments=20,v_segments=12,radius=r); k=bpy.data.meshes.new("e"); x.to_mesh(k); mm=bpy.data.materials.new("e"); mm.use_nodes=True; mm.node_tree.nodes["Principled BSDF"].inputs[0].default_value=(*col,1); k.materials.append(mm); e=bpy.data.objects.new("e",k); e.location=(.0295*sg,-.1265+o,1.6205); sc.collection.objects.link(e)
sc.render.filepath=S+"/img/tmpl.png"; bpy.ops.render.render(write_still=True)
