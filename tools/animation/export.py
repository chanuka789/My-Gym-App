import os
import sys; sys.argv=["x","--","none","0"]
src=open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"pecdeck.py")).read().split('if __name__')[0]; exec(src)
import os
def ease(t): return t*t*(3-2*t)
sc.render.fps=30; END=96
def ph(f):
    if f<=33: return ease(f/33)
    if f<=42: return 1.0
    if f<=87: return 1-ease((f-42)/45)
    return 0.0
objs=[arms["l"],arms["r"],stack]
for f in range(0,END+1,3):
    pose(ph(f))
    for b in B: b.rotation_mode='QUATERNION'; b.keyframe_insert("rotation_quaternion",frame=f); b.keyframe_insert("location",frame=f)
    for o in objs: o.keyframe_insert("location",frame=f); o.keyframe_insert("rotation_euler",frame=f)
sc.frame_start=0; sc.frame_end=END
av=bpy.data.objects["Avatar"]
for a in list(av.data.attributes):
    if a.name in("orig","lip","fm"): av.data.attributes.remove(a)
bpy.data.objects.remove(bpy.data.objects["floor"])
bpy.ops.export_scene.gltf(filepath=S+"/pecdeck.glb",export_format='GLB',export_animations=True,export_animation_mode='SCENE',export_yup=True,export_texcoords=True,export_image_format='JPEG',export_image_quality=88,export_apply=False,export_force_sampling=False,export_optimize_animation_size=True,export_skins=True,export_morph=False)
print("GLB",os.path.getsize(S+"/pecdeck.glb"),"tris",sum(len(p.vertices)-2 for p in av.data.polygons))
