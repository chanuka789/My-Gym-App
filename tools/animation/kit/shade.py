"""Corner shade for every vertex, calculated by Blender's light simulator (Cycles)."""
import numpy as np
import bpy
_ready = False
def _setup():
    global _ready
    if _ready: return
    bpy.ops.wm.read_factory_settings(use_empty=True); s = bpy.context.scene; s.render.engine = "CYCLES"; s.cycles.device = "CPU"; s.render.threads_mode = "FIXED"; s.render.threads = 4; w = bpy.data.worlds.new("w"); s.world = w; _ready = True
def bake(V, I, samples=40, dist=.45, ground=True):
    _setup(); s = bpy.context.scene; s.cycles.samples = samples; s.world.light_settings.distance = dist; P = np.c_[V[:, 0], -V[:, 2], V[:, 1]].astype(np.float32); F = I.reshape(-1, 3).astype(np.int32)
    me = bpy.data.meshes.new("m"); me.vertices.add(len(P)); me.vertices.foreach_set("co", P.ravel()); me.loops.add(F.size); me.loops.foreach_set("vertex_index", F.ravel()); me.polygons.add(len(F)); me.polygons.foreach_set("loop_start", np.arange(0, F.size, 3, dtype=np.int32)); me.polygons.foreach_set("use_smooth", np.ones(len(F), bool)); me.update(); 
    a = me.color_attributes.new("ao", "FLOAT_COLOR", "POINT"); me.color_attributes.active_color = a; o = bpy.data.objects.new("m", me); s.collection.objects.link(o); objs = [o]
    if ground: bpy.ops.mesh.primitive_plane_add(size=12, location=(0, 0, -.001)); objs.append(bpy.context.object)
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True); bpy.context.view_layer.objects.active = o; bpy.ops.object.bake(type="AO", target="VERTEX_COLORS")
    out = np.empty(len(P) * 4, np.float32); me.color_attributes["ao"].data.foreach_get("color", out)
    for x in objs: d = x.data; bpy.data.objects.remove(x); bpy.data.meshes.remove(d)
    return np.clip(out.reshape(-1, 4)[:, 0], 0, 1)
