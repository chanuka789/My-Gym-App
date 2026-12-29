"""Builds the gym room, calculates its light with Cycles (night and day) and writes the files for the app.
Usage: python gym.py <work dir> [preview|bake|probe]      Space: x left, y up, z forward (the stage is at 0,0,0), metres."""
import os, sys, json, math, struct
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path[:0] = [HERE, HERE + "/../animation"]
WORK = sys.argv[1]; MODE = sys.argv[2] if len(sys.argv) > 2 else "preview"; os.environ.setdefault("SPOTTER_WORK", WORK)
import make
from kit import build, mesh
from kit.mesh import *
from kit.mesh import _tan
import bpy
X0, X1, Z0, Z1, H = -7., 7., -6.2, 8.2, 3.9
rng = np.random.default_rng(5); mesh.LOD[0] = 1

# ------------------------------------------------------------------ 1. shapes
PATCH = []   # flat surfaces with a light map: mat, origin, eu, ev, w, h, density
def patch(mat, o, eu, ev, w, h, dens=1., uv0=(0, 0)): PATCH.append(dict(mat=mat, o=A(*o), eu=A(*eu), ev=A(*ev), w=w, h=h, d=dens, uv0=uv0))
R_ = Machine("room"); LED = Machine("led")
# floor, ceiling
patch("floor", (X0, 0, Z0), (1, 0, 0), (0, 0, 1), X1 - X0, Z1 - Z0, 1.25)
patch("ceiling", (X0, H, Z1), (1, 0, 0), (0, 0, -1), X1 - X0, Z1 - Z0, .45)
def wall(mat, o, eu, w, holes, d=.8):
    """Wall rectangle (width along eu, height H) with openings (u0, u1, y0, y1)."""
    us = sorted({0., w, *[h[0] for h in holes], *[h[1] for h in holes]}); o = A(*o); eu = A(*eu)
    for a, b in zip(us, us[1:]):
        ys = [(0., H)]
        for h in holes:
            if h[0] <= a + 1e-6 and h[1] >= b - 1e-6: ys = [(0., h[2]), (h[3], H)]
        for y0, y1 in ys:
            if y1 - y0 > .01: patch(mat, o + eu * a + A(0, y1, 0), eu, (0, -1, 0), b - a, y1 - y0, d, (a, H - y1))
MY0, MY1, MX = .30, 2.80, 5.2                       # mirror opening
wall("brick", (X0, 0, Z0), (1, 0, 0), X1 - X0, [(X0 * -1 - MX, X1 + MX, MY0, MY1)])       # behind: mirrors
wall("brick", (X1, 0, Z0), (0, 0, 1), Z1 - Z0, [])                                                          # logo wall (seen from inside)
wall("concrete", (X0, 0, Z1), (0, 0, -1), Z1 - Z0, [])                                                       # concrete wall
WIN = [(-5.1, 1.35), (-1.75, 1.35), (1.75, 1.35), (5.1, 1.35)]; WY0, WY1 = .35, 3.25
wall("plaster", (X1, 0, Z1), (-1, 0, 0), X1 - X0, [(X1 - c - h, X1 - c + h, WY0, WY1) for c, h in WIN[::-1]])
b, t = R_.box, R_.tube
for a_, b_ in (((X0, Z0), (X1, Z0)), ((X1, Z0), (X1, Z1)), ((X0, Z0), (X0, Z1)), ((X0, Z1), (X1, Z1))):       # skirting boards
    a_, b_ = A(a_[0], .06, a_[1]), A(b_[0], .06, b_[1]); n = max(8, int(np.linalg.norm(b_ - a_) / .8)); [R_.beam(a_ + (b_ - a_) * i / n, a_ + (b_ - a_) * (i + 1) / n, .03, .12, "dark", up=(0, 1, 0)) for i in range(n)]
# mirror frames
for i in range(6): x = -MX + i * 2.08; b((x, (MY0 + MY1) / 2, Z0 + .012), (.035, MY1 - MY0 + .06, .05), "dark", .003)
for y in (MY0, MY1): [b((-MX + 1.04 + i * 2.08, y, Z0 + .012), (2.08, .035, .05), "dark", .003) for i in range(5)]
# window frames
for c, h in WIN:
    for x in (-h, -h / 3, h / 3, h): b((c + x, (WY0 + WY1) / 2, Z1 + .02), (.045 if abs(x) == h else .028, WY1 - WY0, .07), "dark", .004)
    for y in (WY0, WY0 + .98, WY0 + 1.95, WY1): b((c, y, Z1 + .02), (2 * h, .045 if y in (WY0, WY1) else .028, .07), "dark", .004)
    b((c, WY0 - .02, Z1 - .05), (2 * h + .12, .04, .16), "dark", .004)
# ceiling: steel beams, air ducts, cable trays, spots
for z in (-4.4, -1.0, 2.4, 5.8):
    for i in range(10): x = X0 + .7 + i * 1.4; b((x, H - .14, z), (1.4, .26, .012), "dark", .002); b((x, H - .012, z), (1.4, .016, .13), "dark", .002); b((x, H - .27, z), (1.4, .016, .13), "dark", .002)
def duct(p, q, r=.21):
    p, q = A(*p), A(*q); L = np.linalg.norm(q - p); n = int(L / .55); d = (q - p) / L
    for i in range(n): R_.lathe([(r, -.275), (r, .275)], p + d * (i + .5) * L / n, d, "duct", seg=None); R_.lathe([(r, -.012), (r * 1.05, -.012), (r * 1.05, .012), (r, .012)], p + d * i * L / n, d, "duct")
duct((X0, 3.42, -3.1), (X1, 3.42, -3.1)); duct((-4.9, 3.42, -2.9), (-4.9, 3.42, Z1)); duct((X0, 3.42, 4.6), (X1, 3.42, 4.6), .17)
for x in (-2.4, 3.6):
    for i in range(16): b((x, 3.62, Z0 + .45 + i * .9), (.22, .04, .9), "steel", .003)
# hexagon lamps over the stage
hexs = []; a = .70
for i in range(-2, 3):
    for j in range(-1, 2):
        c = A(i * a * 1.5, 0, j * a * np.sqrt(3) + (i % 2) * a * np.sqrt(3) / 2 - .3); hexs.append(c)
E_ = {}
for c in hexs:
    P = [c + A(a * np.cos(k), 3.30, a * np.sin(k)) for k in np.arange(6) * np.pi / 3]
    for p, q in zip(P, P[1:] + P[:1]): k = tuple(sorted((tuple(np.round(p, 2)), tuple(np.round(q, 2))))); E_[k] = (p, q)
for p, q in E_.values(): LED.beam(p, q, .030, .022, "led", trim=False); R_.beam(p + A(0, .017, 0), q + A(0, .017, 0), .034, .012, "dark", trim=False)
for c in hexs[::2]: p = c + A(a, 3.31, 0); t([p, p + A(0, H - 3.31, 0)], .0022, "steel", cap=False)
# line lamps
def line(p, q, w=.035):
    p, q = A(*p), A(*q); n = max(1, int(np.linalg.norm(q - p) / 1.2)); [LED.beam(p + (q - p) * i / n, p + (q - p) * (i + 1) / n, w, w * .6, "led", trim=False) for i in range(n)]
line((-MX, 2.95, Z0 + .05), (MX, 2.95, Z0 + .05)); line((X1 - .04, 3.72, Z0 + .2), (X1 - .04, 3.72, Z1 - .2))
for k in range(5): z = 5.6 - k * 2.15; line((X0 + .03, .35, z), (X0 + .03, 3.55, z - 1.35), .045)
for x in (-3.4, 3.4): line((x, 3.55, 5.2), (x, 3.55, 7.7)); line((x * 1.35, 3.5, -5.4), (x * 1.35, 3.5, -3.7))
# logo: raised letters with a glowing edge
def logo(word, c, h, nrm, right):
    cu = bpy.data.curves.new("logo", "FONT"); cu.body = word; cu.font = bpy.data.fonts.load(HERE + "/../../app/src/main/res/font/archivo_bold.ttf"); cu.size = 1; cu.extrude = .05; cu.align_x = "CENTER"; cu.align_y = "CENTER"; cu.space_character = 1.12; cu.resolution_u = 4
    o = bpy.data.objects.new("logo", cu); bpy.context.scene.collection.objects.link(o); me = bpy.data.meshes.new_from_object(o.evaluated_get(bpy.context.evaluated_depsgraph_get())); V = np.array([v.co[:] for v in me.vertices]); me.calc_loop_triangles(); T = np.array([x.vertices[:] for x in me.loop_triangles]); bpy.data.objects.remove(o); s = h / (V[:, 1].max() - V[:, 1].min()); V *= s; up = A(0, 1, 0); right, nrm = A(*right), A(*nrm); M_ = np.stack([right, up, nrm], 1)
    Q = V @ M_.T + A(*c); f = np.cross(Q[T[:, 1]] - Q[T[:, 0]], Q[T[:, 2]] - Q[T[:, 0]]); f /= np.linalg.norm(f, axis=1)[:, None] + 1e-12; P = Q[T].reshape(-1, 3); N = np.repeat(f, 3, 0); front = f @ nrm > .5
    LED.nodes["base"].add("led", P[np.repeat(front, 3)], N[np.repeat(front, 3)], np.arange(front.sum() * 3)); s_ = ~front; R_.nodes["base"].add("dark", P[np.repeat(s_, 3)], N[np.repeat(s_, 3)], np.arange(s_.sum() * 3))
logo("SPOTTER", (X1 - .06, 2.62, -1.5), .42, (-1, 0, 0), (0, 0, 1))
# dumbbell racks in front of the mirrors
def rack(cx, z):
    for x in (-1.32, 1.32): R_.beam((cx + x, .02, z - .22), (cx + x, .02, z + .26), .06, .04, "dark"); R_.beam((cx + x, .03, z - .16), (cx + x, 1.02, z - .24), .07, .05, "dark")
    for k, (y, dz) in enumerate(((.34, .13), (.66, .02), (.98, -.09))):
        for d in (-.085, .085): R_.beam((cx - 1.34, y + d * .35, z + dz - d), (cx + 1.34, y + d * .35, z + dz - d), .035, .05, "dark", up=(0, 1, .3))
        for i in range(9):
            sz = [1.55 - .05 * i, 1.12 - .03 * i, .85 - .03 * i][k] if cx > 0 else [1.30 - .04 * i, .98 - .03 * i, .72 - .02 * i][k]; make_db(cx - 1.18 + i * .295, y + .035 + .045 * sz, z + dz + .01, sz)
def make_db(x, y, z, s):
    from kit.parts import dumbbell; dumbbell(R_, "base", s, pos=(x, y, z), R=ry(90) @ rz(0) @ rx(-0))
rack(1.75, Z0 + .62); rack(-1.75, Z0 + .62)
# kettlebells, wooden boxes, balls, plate tree
for i in range(6):
    r = .075 + .009 * i; c = A(X1 - .55, r * .98, 3.0 + i * .33); R_.ball(c, r, "plate"); R_.tube([c + A(0, r * .6, -r * .62), c + A(0, r * 1.75, -r * .72), c + A(0, r * 1.75, r * .72), c + A(0, r * .6, r * .62)], .016, "plate", bend=.04)
for i, (w, h, d) in enumerate(((.76, .61, .51), (.61, .51, .46), (.51, .30, .41))): y = sum(((.61, .51, .30)[:i])); b((X1 - .62, y + h / 2, 5.75), (w, h, d), "ply", .004, ry(4 * (-1) ** i))
for i in range(4): b((X0 + .30, .30 + .42 * i, 6.9), (.36, .03, 1.1), "dark", .004); [R_.ball((X0 + .30, .30 + .42 * i + .015 + .13, 6.53 + .37 * j), .13, "saddle") for j in range(3)] if i < 3 else None
for z in (6.33, 7.47): R_.beam((X0 + .30, 0, z), (X0 + .30, 1.6, z), .05, .30, "dark", up=(0, 0, 1))
# oak platforms with barbells
for z in (-3.55, -.35): patch("oak", (4.35, .024, z - 1.18), (1, 0, 0), (0, 0, 1), 2.3, 2.36, 1.); [b((5.5, .012, z + s * 1.21), (2.42, .025, .06), "cap", .004) for s in (-1, 1)]; [b((4.32 + s * 2.36, .012, z), (.06, .025, 2.48), "cap", .004) for s in (0, 1)]
# planters and a waste bin
for x, z in ((6.2, -5.4), (-6.2, 7.3), (-6.25, -5.5)): R_.lathe([(0, .02), (.17, .02), (.215, .44), (.200, .44), (.192, .39), (0, .39)], (x, 0, z), (0, 1, 0), "dark", seg=None); R_.lathe([(0, .395), (.192, .395)][::-1], (x, 0, z), (0, 1, 0), "rubber")
R_.lathe([(0, .01), (.16, .01), (.17, .62), (.155, .62), (.15, .10), (0, .10)], (-3.55, 0, -5.78), (0, 1, 0), "dark"); R_.lathe([(.171, .60), (.174, .60), (.174, .625), (.153, .625)], (-3.55, 0, -5.78), (0, 1, 0), "steel")
# benches
def place(id, x, z, yaw, keep=lambda n: True):
    m = Machine(id); build.EQ[id]["build"](m); Q = ry(yaw); s = A(x, 0, z)
    for n in m.nodes.values():
        if n.optional or not keep(n.name): continue
        t0, Rn, sc = m.rest(n.name)
        for mt, g in n.geo.items(): V = (np.vstack(g[0]) * sc) @ Rn.T + t0; N = np.vstack(g[1]) @ Rn.T; T = np.vstack(g[5]).copy(); T[:, :3] = T[:, :3] @ Rn.T @ Q.T; R_.nodes["base"].add(mt, V @ Q.T + s, N @ Q.T, np.concatenate(g[2]), np.vstack(g[4]), T)
place("squat_rack", 5.55, -3.55, -90); place("squat_rack", 5.55, -.35, -90)
place("lat_pulldown", -5.75, -3.6, 90); place("leg_press_45", -5.2, -.7, 90); place("chest_press", -5.75, 2.3, 90); place("cable_row", -5.6, 4.6, 90)
for x in (-3.3, -1.1, 1.1, 3.3): place("treadmill", x, 6.55, 0)
place("spin_bike", 5.15, 7.0, -20); place("spin_bike", 5.95, 6.75, -20)
place("flat_bench", -3.0, -4.6, 90, lambda n: False)
for x in (-3.4, 3.4): R_.beam((x - .45, .22, -4.45), (x + .45, .22, -4.45), .06, .06, "frame"); [R_.beam((x + s * .45, .02, -4.70), (x + s * .45, .02, -4.20), .05, .04, "frame") for s in (-1, 1)]; [R_.beam((x + s * .42, .03, -4.45), (x + s * .42, .38, -4.45), .05, .05, "frame") for s in (-1, 1)]; R_.box((x, .435, -4.45), (1.22, .08, .29), "saddle", .03)

# ------------------------------------------------------------------ 2. Blender scene
C = bpy.context; D_ = bpy.data
toB = lambda V: np.c_[V[:, 0], -V[:, 2], V[:, 1]]
def start():
    sc = C.scene; sc.render.engine = "CYCLES"; sc.cycles.device = "CPU"; sc.render.threads_mode = "FIXED"; sc.render.threads = 4; sc.view_settings.view_transform = "Standard"; w = D_.worlds.new("w"); sc.world = w; w.use_nodes = True; w.node_tree.nodes["Background"].inputs[0].default_value = (0, 0, 0, 1); sc.cycles.max_bounces = 8; sc.cycles.diffuse_bounces = 5; sc.cycles.glossy_bounces = 3; sc.cycles.sample_clamp_indirect = 6; sc.cycles.use_adaptive_sampling = False
SRC = WORK + "/tex/src/"
PAINT = {  # night colour, day colour, metal, roughness, scan (colour, repeats per metre, tint?)
    "floor": ((.030, .031, .033), (.060, .061, .064), 0, .55, ("Rubber001/Rubber001_2K-JPG_Color.jpg", .8, False)), "ceiling": ((.030, .030, .032), (.62, .62, .61), 0, .8, None), "brick": ((.040, .040, .043), (.70, .70, .69), 0, .6, ("PaintedBricks004/PaintedBricks004_2K-JPG_Color.jpg", .42, True)),
    "concrete": ((.26, .26, .265), (.52, .52, .51), 0, .6, ("Concrete034/Concrete034_2K-JPG_Color.jpg", .33, True)), "plaster": ((.060, .060, .063), (.72, .72, .71), 0, .7, None), "oak": ((.33, .17, .065), (.36, .20, .085), 0, .4, ("laminate_floor_03/laminate_floor_03_diff_2k.jpg", .8, False)),
    "ply": ((.30, .18, .085), (.34, .21, .10), 0, .5, None), "duct": ((.35, .35, .36), (.55, .55, .56), .9, .35, None),
}
KIT = {"frame": ((.32, .33, .35), .5, .4), "dark": ((.022, .023, .026), 0, .45), "pad": ((.36, .012, .016), 0, .45), "piping": ((.12, .01, .01), 0, .5), "saddle": ((.014, .014, .016), 0, .5), "black": ((.018, .018, .02), 0, .5), "cap": ((.014, .014, .015), 0, .5), "steel": ((.75, .75, .76), 1, .15), "bolt": ((.4, .4, .42), 1, .3), "knurl": ((.6, .6, .62), 1, .3), "yellow": ((.8, .4, .01), 0, .4), "rubber": ((.02, .02, .022), 0, .7), "white": ((.7, .7, .7), 0, .5), "screen": ((.02, .02, .025), 0, .2), "belt": ((.022, .022, .024), 0, .7), "wood": ((.32, .2, .1), 0, .5), "plate": ((.035, .035, .038), .2, .5), "platetext": ((.05, .05, .053), .2, .5), "cable": ((.013, .013, .014), 0, .3), "label": ((.7, .7, .7), 0, .5), "blue": ((.03, .1, .3), 0, .5), "mat": ((.03, .03, .035), 0, .8)}
def principled(name, col, metal, rough):
    m = D_.materials.new(name); m.use_nodes = True; p = m.node_tree.nodes["Principled BSDF"]; p.inputs["Base Color"].default_value = (*col, 1); p.inputs["Metallic"].default_value = metal; p.inputs["Roughness"].default_value = rough; return m
def scan(m, path, rep, tint, col):
    n = m.node_tree; i = n.nodes.new("ShaderNodeTexImage"); i.image = D_.images.load(SRC + path); u = n.nodes.new("ShaderNodeUVMap"); u.uv_map = "UV"; mp = n.nodes.new("ShaderNodeVectorMath"); mp.operation = "SCALE"; mp.inputs["Scale"].default_value = rep; n.links.new(u.outputs[0], mp.inputs[0]); n.links.new(mp.outputs[0], i.inputs[0]); p = n.nodes["Principled BSDF"]; mx = n.nodes.new("ShaderNodeVectorMath"); mx.operation = "MULTIPLY"
    a = np.asarray(__import__("PIL.Image", fromlist=["x"]).open(SRC + path).convert("RGB").resize((64, 64))).astype(float) / 255; mean = (np.where(a <= .04045, a / 12.92, ((a + .055) / 1.055) ** 2.4)).reshape(-1, 3).mean(0); mx.inputs[1].default_value = tuple(np.array(col) / mean); n.links.new(i.outputs[0], mx.inputs[0]); n.links.new(mx.outputs[0], p.inputs["Base Color"])
def obj(name, V, N, I, mat, uv=None, lm=None):
    P = toB(V).astype(np.float32); F = I.reshape(-1, 3).astype(np.int32); me = D_.meshes.new(name); me.vertices.add(len(P)); me.vertices.foreach_set("co", P.ravel()); me.loops.add(F.size); me.loops.foreach_set("vertex_index", F.ravel()); me.polygons.add(len(F)); me.polygons.foreach_set("loop_start", np.arange(0, F.size, 3, dtype=np.int32)); me.polygons.foreach_set("use_smooth", np.ones(len(F), bool)); me.update()
    for nm, U in (("UV", uv), ("LM", lm)):
        if U is not None: l = me.uv_layers.new(name=nm); l.data.foreach_set("uv", (U[F.ravel()] * [1, -1] + [0, 1]).astype(np.float32).ravel())
    me.normals_split_custom_set_from_vertices(toB(N).astype(np.float32)); me.materials.append(mat); o = D_.objects.new(name, me); C.scene.collection.objects.link(o); return o
LMS = 1024
def pack_patches(size=LMS, pad=4):
    """Shelf packing of all flat surfaces into one light map."""
    lo, hi = 5., 120.
    def fit(k):
        x = y = sh = 0; out = {}
        for i in sorted(range(len(PATCH)), key=lambda i: -min(PATCH[i]["h"], PATCH[i]["w"]) * PATCH[i]["d"]):
            p = PATCH[i]; w, h = p["w"] * k * p["d"], p["h"] * k * p["d"]; rot = h > w; 
            if rot: w, h = h, w
            w, h = int(np.ceil(w)) + 2 * pad, int(np.ceil(h)) + 2 * pad
            if w > size: return None
            if x + w > size: x, y, sh = 0, y + sh, 0
            if y + h > size: return None
            out[i] = (x + pad, y + pad, w - 2 * pad, h - 2 * pad, rot); x += w; sh = max(sh, h)
        return out
    for _ in range(40):
        m = (lo + hi) / 2; lo, hi = (m, hi) if fit(m) else (lo, m)
    print("light map texels per metre", round(lo, 1)); return fit(lo)
SPOTS = pack_patches()
def patch_mesh(i, step=.9):
    p = PATCH[i]; nu, nv = max(2, int(p["w"] / step) + 1), max(2, int(p["h"] / step) + 1); s, q = np.meshgrid(np.linspace(0, 1, nu), np.linspace(0, 1, nv), indexing="ij"); s, q = s.ravel(), q.ravel(); V = p["o"] + np.outer(s * p["w"], p["eu"]) + np.outer(q * p["h"], p["ev"]); n = np.cross(p["ev"], p["eu"]); N = np.tile(n, (len(V), 1)); U = np.c_[s * p["w"] + p["uv0"][0], q * p["h"] + p["uv0"][1]]
    x, y, w, h, rot = SPOTS[i]; L = np.c_[x + (q if rot else s) * w, y + (s if rot else q) * h] / LMS; I = []
    for a_ in range(nu - 1):
        for b_ in range(nv - 1): a0, a1, a2, a3 = a_ * nv + b_, a_ * nv + b_ + 1, (a_ + 1) * nv + b_ + 1, (a_ + 1) * nv + b_; I += [a0, a1, a2, a0, a2, a3]
    I = np.array(I); f = np.cross(V[I[1]] - V[I[0]], V[I[2]] - V[I[0]])
    if f @ n < 0: I = I.reshape(-1, 3)[:, ::-1].ravel()
    return V, N, _tan(N, p["eu"], p["ev"]), U, L, I
def vertex_parts():
    """All small objects, merged by material, equal vertices joined."""
    out = {}
    for mt, g in R_.nodes["base"].geo.items(): V, N, U, T = np.vstack(g[0]), np.vstack(g[1]), np.vstack(g[4]), np.vstack(g[5]); out[mt] = weld(V, N, U, T, np.ones((len(V), 4)), np.concatenate(g[2]))
    return out
def scene(day):
    for o in list(D_.objects): D_.objects.remove(o)
    mats = {}
    def M_(k):
        if k not in mats:
            if k in PAINT: n, d, me, ro, sc = PAINT[k]; mats[k] = principled(k, d if day else n, me, ro); sc and scan(mats[k], *sc, d if day else n)
            else: mats[k] = principled(k, *KIT[k])
        return mats[k]
    groups = {}
    for i, p in enumerate(PATCH): groups.setdefault(p["mat"], []).append(patch_mesh(i))
    flat = []
    for k, L in groups.items():
        o = 0; V, N, T, U, Q, I = [], [], [], [], [], []
        for v, n, t_, u, q, ii in L: V.append(v); N.append(n); U.append(u); Q.append(q); I.append(ii + o); o += len(v)
        flat.append(obj("flat_" + k, np.vstack(V), np.vstack(N), np.concatenate(I), M_(k), np.vstack(U), np.vstack(Q)))
    small = {k: obj("small_" + k, V, N, I, M_(k)) for k, (V, N, U, T, c, I) in vertex_parts().items()}
    # lamps
    em = D_.materials.new("led"); em.use_nodes = True; nt = em.node_tree; nt.nodes.clear(); e = nt.nodes.new("ShaderNodeEmission"); e.inputs[0].default_value = (1, .985, .96, 1); e.inputs[1].default_value = 9. if day else 26.; ou = nt.nodes.new("ShaderNodeOutputMaterial"); nt.links.new(e.outputs[0], ou.inputs[0]); g = LED.nodes["base"].geo["led"]; obj("led", np.vstack(g[0]), np.vstack(g[1]), np.concatenate(g[2]), em)
    # mirrors
    mi = principled("mirror", (.90, .91, .91), 1, .0); V = A((-MX, MY0, Z0 + .002), (MX, MY0, Z0 + .002), (MX, MY1, Z0 + .002), (-MX, MY1, Z0 + .002)); obj("mirror", V, np.tile(A(0, 0, 1), (4, 1)), np.array([0, 1, 2, 0, 2, 3]), mi)
    # street outside: part of a cylinder with a photo
    V, U, I = [], [], []; n = 40; r = 17.
    for i in range(n + 1):
        an = math.radians(-62 + 124 * i / n)
        for y in (-3., 11.): V.append((r * math.sin(an), y, r * math.cos(an))); U.append((1 - i / n, (y + 3) / 14))
    for i in range(n): I += [2 * i, 2 * i + 1, 2 * i + 3, 2 * i, 2 * i + 3, 2 * i + 2]
    st = D_.materials.new("street"); st.use_nodes = True; nt = st.node_tree; nt.nodes.clear(); e = nt.nodes.new("ShaderNodeEmission"); im = nt.nodes.new("ShaderNodeTexImage"); im.image = D_.images.load(WORK + ("/stage/street_day.png" if day else "/stage/street_night.png")); ou = nt.nodes.new("ShaderNodeOutputMaterial"); nt.links.new(im.outputs[0], e.inputs[0]); e.inputs[1].default_value = 5.5 if day else .9; nt.links.new(e.outputs[0], ou.inputs[0]); V = np.array(V, float); o = obj("street", V, -V * [1, 0, 1] / r, np.array(I), st, np.array(U) * [1, -1] + [0, 1])
    if day:
        l = D_.lights.new("sun", "SUN"); l.energy = 9.; l.angle = math.radians(1.2); l.color = (1, .93, .84); s = D_.objects.new("sun", l); C.scene.collection.objects.link(s); from mathutils import Vector; d = A(-.42, -.62, -1.0); s.rotation_mode = "QUATERNION"; s.rotation_quaternion = Vector(toB(d[None])[0]).to_track_quat("-Z", "Y")
        # sky light through the windows
        for c, h in WIN: l = D_.lights.new("sky", "AREA"); l.shape = "RECTANGLE"; l.size = 2 * h; l.size_y = WY1 - WY0; l.energy = 150.; l.color = (.86, .93, 1.); s = D_.objects.new("sky", l); s.location = (c, -(Z1 + .10), (WY0 + WY1) / 2); C.scene.collection.objects.link(s); s.rotation_mode = "QUATERNION"; s.rotation_quaternion = Vector(toB(A(0, 0, -1)[None])[0]).to_track_quat("-Z", "Y"); s.visible_camera = False; s.visible_glossy = False
    return flat, small
def camera(eye, at, fov=28, size=(640, 640), spp=48):
    from mathutils import Vector
    sc = C.scene; c = D_.cameras.new("c"); c.angle = math.radians(fov); c.clip_start = .05; o = D_.objects.new("c", c); sc.collection.objects.link(o); e, a_ = toB(np.array([eye, at], float)); o.location = e; o.rotation_mode = "QUATERNION"; o.rotation_quaternion = (Vector(a_) - Vector(e)).to_track_quat("-Z", "Y"); sc.camera = o; sc.render.resolution_x, sc.render.resolution_y = size; sc.render.resolution_percentage = 100; sc.cycles.samples = spp; sc.cycles.use_denoising = True
def street():
    """Window view from a 360 degree photo: cut out, softened."""
    from PIL import Image, ImageFilter
    for k, f, turn, ex in (("day", "urban_street_01", .5, .55), ("night", "cobblestone_street_night", .80, 1.1)):
        p = f"{WORK}/stage/street_{k}.png"
        if os.path.exists(p): continue
        i = D_.images.load(f"{WORK}/tex/hdr/{f}.hdr"); w, h = i.size; a_ = np.empty(w * h * 4, np.float32); i.pixels.foreach_get(a_); a_ = a_.reshape(h, w, 4)[::-1, :, :3]; a_ = np.roll(a_, int(w * turn), 1); a_ = a_[int(h * .20):int(h * .60), int(w * .5 - w * .25):int(w * .5 + w * .25)]; a_ = a_ * ex; a_ = a_ * (1 + a_ / 4) / (1 + a_); q = np.where(a_ <= .0031308, a_ * 12.92, 1.055 * np.maximum(a_, 0) ** (1 / 2.4) - .055); Image.fromarray((np.clip(q, 0, 1) * 255).astype(np.uint8)).resize((2048, 820), Image.LANCZOS).filter(ImageFilter.GaussianBlur(1.0)).save(p)
start(); os.makedirs(WORK + "/stage", exist_ok=True); street()
if MODE == "preview":
    print("small triangles", sum(len(v[5]) // 3 for v in vertex_parts().values()), "patches", len(PATCH))
    for day in ((False, True) if len(sys.argv) < 4 else (sys.argv[3] == "day",)):
        scene(day); C.scene.render.image_settings.file_format = "PNG"; C.scene.view_settings.exposure = 0 if day else .6
        for n, (e, a_) in enumerate((((-2.5, 1.65, 3.6), (0, .9, 0)), ((3.6, 1.7, -2.6), (-.2, 1.0, .4)), ((0, 1.7, 7.4), (0, 1.55, 0)))): camera(e, a_, 28 if n < 2 else 62, spp=40); C.scene.render.filepath = f"{WORK}/img/gym_{'day' if day else 'night'}_{n}.png"; bpy.ops.render.render(write_still=True)

PH = [("pachira_aquatica_01", "_d", (6.2, .38, -5.4), 25, 1.05, 15000), ("pachira_aquatica_01", "_c", (-6.2, .38, 7.3), 140, 1.3, 9000), ("pachira_aquatica_01", "_a", (-6.25, .38, -5.5), 60, 1.25, 8000), ("potted_plant_04", "", (-3.42, WY0 + .001, Z1 - .02), 60, 1.25, 2600), ("potted_plant_04", "", (3.42, WY0 + .001, Z1 - .02), 200, 1.25, 2600), ("korean_fire_extinguisher_01", "", (6.74, 0, 1.75), -90, 1., 4000), ("wall_clock", "", (X1 - .03, 2.95, 2.6), -90, 1.25, 2500), ("security_camera_01", "", (X1 - .12, 3.55, 7.9), -135, 1., 1500)]
def ph_parts():
    """Free scanned / modelled objects (Poly Haven, CC0): plants, fire extinguisher, clock. Returns material -> arrays."""
    cache = WORK + "/stage/ph.npz"; out = {}
    if os.path.exists(cache):
        z = np.load(cache); [out.setdefault(k.rsplit("|", 1)[0], {}).__setitem__(k.rsplit("|", 1)[1], z[k]) for k in z.files]; return out
    for name, flt, pos, yaw, sc_, tris in PH:
        old = set(D_.objects); bpy.ops.import_scene.gltf(filepath=f"{WORK}/tex/models/{name}/{name}.gltf"); new = [o for o in D_.objects if o not in old]
        for o in [o for o in new if o.type == "MESH" and flt and not o.name.split(".")[0].endswith(flt)]: new.remove(o); D_.objects.remove(o)
        ms = [o for o in new if o.type == "MESH"]; cx = np.mean([[(o.matrix_world @ v.co).x, (o.matrix_world @ v.co).y] for o in ms if "leaves" not in o.name for v in o.data.vertices], 0) if flt else np.zeros(2)
        for o in [o for o in new if o.type == "MESH"]:
            tot = sum(len(x.data.polygons) for x in new if x.type == "MESH"); q = o.modifiers.new("d", "DECIMATE"); q.ratio = min(1, tris / max(1, tot)); dg = C.evaluated_depsgraph_get(); me = D_.meshes.new_from_object(o.evaluated_get(dg), depsgraph=dg); me.transform(o.matrix_world); me.calc_loop_triangles(); V = np.array([v.co[:] for v in me.vertices]); V[:, :2] -= cx; V = np.c_[V[:, 0], V[:, 2], -V[:, 1]]; uv = np.empty(len(me.loops) * 2); me.uv_layers[0].data.foreach_get("uv", uv); uv = uv.reshape(-1, 2) * [1, -1] + [0, 1]; T = np.array([t_.vertices[:] for t_ in me.loop_triangles]); TL = np.array([t_.loops[:] for t_ in me.loop_triangles]); mi = np.array([me.polygons[t_.polygon_index].material_index for t_ in me.loop_triangles]); n_ = np.zeros_like(V); f = np.cross(V[T[:, 1]] - V[T[:, 0]], V[T[:, 2]] - V[T[:, 0]]); [np.add.at(n_, T[:, k], f) for k in range(3)]; n_ /= np.linalg.norm(n_, axis=1)[:, None] + 1e-12
            for k, m in enumerate(me.materials):
                if "glass" in m.name or not (mi == k).any(): continue
                t_, l_ = T[mi == k], TL[mi == k]; key = np.c_[t_.ravel(), np.round(uv[l_.ravel()] * 1e4)].astype(np.int64); _, fi, inv = np.unique(key, axis=0, return_index=True, return_inverse=True); vi = t_.ravel()[fi]; Q = ry(yaw); P = V[vi] * sc_; low = V[:, 1].min() * sc_ if pos[1] < 1 else 0; P = (P - [0, low, 0]) @ Q.T + pos; N = n_[vi] @ Q.T; U = uv[l_.ravel()[fi]]; I = inv.ravel(); nm = m.name.split(".")[0]; g = out.setdefault(nm, dict(V=np.zeros((0, 3)), N=np.zeros((0, 3)), U=np.zeros((0, 2)), I=np.zeros(0, int))); o_ = len(g["V"]); g["V"] = np.vstack([g["V"], P]); g["N"] = np.vstack([g["N"], N]); g["U"] = np.vstack([g["U"], U]); g["I"] = np.concatenate([g["I"], I + o_])
        print(name, "size", np.ptp(np.vstack([np.array([o.matrix_world @ v.co for v in o.data.vertices]) for o in new if o.type == "MESH"]), axis=0).round(2)); [D_.objects.remove(o) for o in new]
    np.savez(cache, **{f"{k}|{a}": b for k, g in out.items() for a, b in g.items()}); return out
def light_maps(day, spp, points=True, maps=True):
    """Light on every flat surface (picture) and on every point of the small objects."""
    flat, small = scene(day); sc = C.scene; name = "day" if day else "night"
    for m in D_.materials:
        p = m.node_tree.nodes.get("Principled BSDF") if m.node_tree else None
        if p and m.name.split(".")[0] != "mirror": p.inputs["Metallic"].default_value = 0
    im = D_.images.new("LMI", LMS, LMS, alpha=False, float_buffer=True); im.colorspace_settings.name = "Non-Color"
    for o in flat:
        n = o.data.materials[0].node_tree; t_ = n.nodes.new("ShaderNodeTexImage"); t_.image = im; n.nodes.active = t_; t_.select = True; o.data.uv_layers.active = o.data.uv_layers["LM"]
        for l in o.data.uv_layers: l.active_render = l.name == "UV"
    def bake(objs, target, n):
        bpy.ops.object.select_all(action="DESELECT"); [o.select_set(True) for o in objs]; C.view_layer.objects.active = objs[0]; sc.cycles.samples = n; sc.cycles.use_denoising = False
        bpy.ops.object.bake(type="DIFFUSE", pass_filter={"DIRECT", "INDIRECT"}, target=target, margin=3, use_clear=False)
    if points:
      for o in small.values(): a_ = o.data.color_attributes.new("L", "FLOAT_COLOR", "POINT"); o.data.color_attributes.active_color = a_
      bake(list(small.values()), "VERTEX_COLORS", max(48, spp // 2)); V = {}
      for k, o in small.items(): a_ = np.empty(len(o.data.vertices) * 4, np.float32); o.data.color_attributes["L"].data.foreach_get("color", a_); V[k] = a_.reshape(-1, 4)[:, :3]
      np.savez(f"{WORK}/stage/vlight_{name}.npz", **V); print(name, "points done", flush=True)
    if not maps: return
    bake(flat, "IMAGE_TEXTURES", spp); a_ = np.empty(LMS * LMS * 4, np.float32); im.pixels.foreach_get(a_); a_ = a_.reshape(LMS, LMS, 4)[::-1, :, :3]
    np.save(f"{WORK}/stage/lm_{name}.npy", a_); print(name, "map done", a_.max(), np.percentile(a_, [50, 95]), flush=True)
def probe(day, spp=220, size=(1024, 512), at=(0, 1.25, .2)):
    """The room as seen from the stage in all directions: gives reflections and soft light to the machine and the person."""
    scene(day); sc = C.scene; c = D_.cameras.new("p"); c.type = "PANO"
    (c if hasattr(c, "panorama_type") else c.cycles).panorama_type = "EQUIRECTANGULAR"; o = D_.objects.new("p", c); sc.collection.objects.link(o); o.location = toB(A(*at)[None])[0]; o.rotation_euler = (math.pi / 2, 0, math.pi); sc.camera = o; sc.render.resolution_x, sc.render.resolution_y = size; sc.cycles.samples = spp; sc.cycles.use_denoising = True; sc.render.image_settings.file_format = "HDR"; sc.render.filepath = f"{WORK}/stage/probe_{'day' if day else 'night'}.hdr"; bpy.ops.render.render(write_still=True)
if MODE == "bake":
    which = sys.argv[3] == "day"; n = int(sys.argv[4]) if len(sys.argv) > 4 else 160; probe(which, max(60, n)); print("probe done", flush=True); light_maps(which, n)
if MODE == "points": [light_maps(d_, 140, True, False) for d_ in (False, True)]
if MODE == "maps":
    for d_ in (False, True): light_maps(d_, 170, False, True)
    for d_ in (False, True): probe(d_, 170)
if MODE == "bakeph":
    ph = ph_parts()
    for day in (False, True):
        scene(day); objs = {k: obj("ph_" + k, g["V"], g["N"], g["I"], principled(k, (.12, .16, .07) if "leaves" in k or "plant" in k else (.2, .2, .2), 0, .6)) for k, g in ph.items()}
        for o in objs.values(): a_ = o.data.color_attributes.new("L", "FLOAT_COLOR", "POINT"); o.data.color_attributes.active_color = a_
        bpy.ops.object.select_all(action="DESELECT"); [o.select_set(True) for o in objs.values()]; C.view_layer.objects.active = list(objs.values())[0]; C.scene.cycles.samples = 48; bpy.ops.object.bake(type="DIFFUSE", pass_filter={"DIRECT", "INDIRECT"}, target="VERTEX_COLORS"); L = {}
        for k, o in objs.items(): a_ = np.empty(len(o.data.vertices) * 4, np.float32); o.data.color_attributes["L"].data.foreach_get("color", a_); L[k] = a_.reshape(-1, 4)[:, :3]
        np.savez(f"{WORK}/stage/phlight_{'day' if day else 'night'}.npz", **L); print("objects lit", "day" if day else "night", flush=True)

# ------------------------------------------------------------------ 3. files for the app
DOT = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="   # one white pixel: the engine keeps the second picture coordinates only when a texture uses them
def write_glb(path, prims):
    """prims: material -> dict(V N T U Q C I)"""
    buf = bytearray(); views, accs, pr, mats = [], [], [], []
    def push(a, target, stride=None):
        while len(buf) % 4: buf.append(0)
        d = dict(buffer=0, byteOffset=len(buf), byteLength=a.nbytes, target=target); stride and d.__setitem__("byteStride", stride); views.append(d); buf.extend(a.tobytes()); return len(views) - 1
    i8 = lambda a: np.round(np.clip(a, -1, 1) * 127).astype(np.int8)
    for k, g in prims.items():
        n = len(g["V"]); V = g["V"].astype("<f4"); a = len(accs); accs.append(dict(bufferView=push(V, 34962), componentType=5126, count=n, type="VEC3", min=V.min(0).tolist(), max=V.max(0).tolist())); accs.append(dict(bufferView=push(np.c_[i8(g["N"]), np.zeros(n, np.int8)], 34962, 4), componentType=5120, normalized=True, count=n, type="VEC3")); accs.append(dict(bufferView=push(i8(g["T"]), 34962, 4), componentType=5120, normalized=True, count=n, type="VEC4"))
        accs.append(dict(bufferView=push(g["U"].astype("<f4"), 34962), componentType=5126, count=n, type="VEC2")); accs.append(dict(bufferView=push(np.round(np.clip(g["Q"], 0, 1) * 65535).astype("<u2"), 34962, 4), componentType=5123, normalized=True, count=n, type="VEC2")); accs.append(dict(bufferView=push(np.round(np.clip(g["C"], 0, 1) * 255).astype(np.uint8), 34962, 4), componentType=5121, normalized=True, count=n, type="VEC4"))
        I = np.asarray(g["I"]).astype("<u4" if n > 65534 else "<u2"); accs.append(dict(bufferView=push(I, 34963), componentType=5125 if n > 65534 else 5123, count=len(I), type="SCALAR")); mats.append(dict(name=k, pbrMetallicRoughness=dict(baseColorFactor=[.5, .5, .5, 1], metallicFactor=0, roughnessFactor=.8, baseColorTexture=dict(index=0, texCoord=0)), occlusionTexture=dict(index=0, texCoord=1))); pr.append(dict(attributes=dict(POSITION=a, NORMAL=a + 1, TANGENT=a + 2, TEXCOORD_0=a + 3, TEXCOORD_1=a + 4, COLOR_0=a + 5), indices=a + 6, material=len(mats) - 1))
    import base64; img = base64.b64decode(DOT); views.append(dict(buffer=0, byteOffset=len(buf), byteLength=len(img))); buf.extend(img)
    while len(buf) % 4: buf.append(0)
    g = dict(asset=dict(version="2.0"), images=[dict(bufferView=len(views) - 1, mimeType="image/png")], textures=[dict(source=0)], extensionsUsed=["KHR_mesh_quantization"], extensionsRequired=["KHR_mesh_quantization"], scene=0, scenes=[dict(nodes=list(range(len(pr))))], nodes=[dict(name="r_" + m["name"], mesh=i) for i, m in enumerate(mats)], meshes=[dict(primitives=[p]) for p in pr], materials=mats, accessors=accs, bufferViews=views, buffers=[dict(byteLength=len(buf))]); j = json.dumps(g, separators=(",", ":"), default=float).encode(); j += b" " * (-len(j) % 4)
    open(path, "wb").write(struct.pack("<III", 0x46546C67, 2, 28 + len(j) + len(buf)) + struct.pack("<II", len(j), 0x4E4F534A) + j + struct.pack("<II", len(buf), 0x004E4942) + bytes(buf)); return sum(len(g["I"]) // 3 for g in prims.values()), len(j) + len(buf)
if MODE == "export":
    import textures as TX
    from scipy.ndimage import gaussian_filter, median_filter
    enc = lambda L: np.sqrt(np.clip(L, 0, 4) / 4)
    for name in ("night", "day"):          # smooth the light map inside every surface
        a_ = np.load(f"{WORK}/stage/lm_{name}.npy"); o_ = a_.copy()
        for x, y, w, h, r in SPOTS.values():
            p = a_[y:y + h, x:x + w]; p = np.stack([median_filter(p[..., k], 3) for k in range(3)], -1); p = np.stack([gaussian_filter(p[..., k], 1.1, mode="nearest") for k in range(3)], -1); q = np.pad(p, ((4, 4), (4, 4), (0, 0)), "edge"); Y0, X0_ = max(0, y - 4), max(0, x - 4); q = q[Y0 - (y - 4):, X0_ - (x - 4):]; q = q[:LMS - Y0, :LMS - X0_]; o_[Y0:Y0 + q.shape[0], X0_:X0_ + q.shape[1]] = q
        for x, y, w, h, r in SPOTS.values(): pass
        L = [enc(o_).astype(np.float32)]
        while L[-1].shape[0] > 256: L.append(TX.half(L[-1]))
        print("light map", name, TX.write(f"{WORK}/stage/tex/light_{name}.ktx", L, "5x5", False, "-thorough") // 1024, "KB")
        im = TX.read(f"{WORK}/stage/street_{name}.png"); im = np.asarray(__import__("PIL.Image", fromlist=["x"]).fromarray((im * 255).astype(np.uint8)).resize((2048, 1024))).astype(np.float32) / 255; TX.colour(f"{WORK}/stage/tex/street_{name}_c.ktx", TX.srgb(im) * .5, "8x8")
    prims = {}
    for i, p in enumerate(PATCH):
        V, N, T, U, Q, I = patch_mesh(i); g = prims.setdefault(p["mat"], dict(V=[], N=[], T=[], U=[], Q=[], C=[], I=[], o=0)); [g[k].append(x) for k, x in zip("VNTUQ", (V, N, T, U, Q))]; g["C"].append(np.tile([0, 0, 0, 1.], (len(V), 1))); g["I"].append(I + g["o"]); g["o"] += len(V)
    prims = {k: {a: (np.concatenate(b_) if a == "I" else np.vstack(b_)) for a, b_ in g.items() if a != "o"} for k, g in prims.items()}
    ln, ld = np.load(WORK + "/stage/vlight_night.npz"), np.load(WORK + "/stage/vlight_day.npz"); lum = lambda a: a @ np.array([.2126, .7152, .0722])
    for k, (V, N, U, T, c, I) in vertex_parts().items():
        nm = k if k in PAINT else "s_" + k; prims[nm] = dict(V=V, N=N, T=T, U=U / UVS, Q=np.zeros((len(V), 2)), C=np.c_[enc(lum(ln[k])), enc(lum(ld[k])), np.zeros(len(V)), np.ones(len(V))], I=I)
    if os.path.exists(WORK + "/stage/phlight_day.npz"):
        pn, pd_ = np.load(WORK + "/stage/phlight_night.npz"), np.load(WORK + "/stage/phlight_day.npz")
        for k, g in ph_parts().items():
            V, N, U, I = g["V"], g["N"], g["U"], g["I"].astype(int); F = I.reshape(-1, 3); e1, e2 = V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]]; d1, d2 = U[F[:, 1]] - U[F[:, 0]], U[F[:, 2]] - U[F[:, 0]]; r = d1[:, 0] * d2[:, 1] - d1[:, 1] * d2[:, 0]; r = np.where(np.abs(r) < 1e-12, 1e-12, r); t_ = (e1 * d2[:, 1:] - e2 * d1[:, 1:]) / r[:, None]; b_ = (e2 * d1[:, :1] - e1 * d2[:, :1]) / r[:, None]; Tu, Tv = np.zeros_like(V), np.zeros_like(V); [(np.add.at(Tu, F[:, i], t_), np.add.at(Tv, F[:, i], b_)) for i in range(3)]; Tv /= np.linalg.norm(Tv, axis=1)[:, None] + 1e-12; prims["o_" + k] = dict(V=V, N=N, T=_tan(N, Tu, Tv), U=U, Q=np.zeros((len(V), 2)), C=np.c_[enc(lum(pn[k])), enc(lum(pd_[k])), np.zeros(len(V)), np.ones(len(V))], I=I)
            import glob; b0 = glob.glob(f"{WORK}/tex/models/*/textures/{k}_diff_1k.jpg")[0]; c = TX.srgb(TX.read(b0, 512)); TX.colour(f"{WORK}/stage/tex/o_{k}_c.ktx", c, "6x6"); arm = TX.read(b0.replace("_diff_", "_arm_"), 512); TX.surface(f"{WORK}/stage/tex/o_{k}_n.ktx", TX.nor(b0.replace("_diff_", "_nor_gl_"), 512), arm[..., 1:2], arm[..., :1], "6x6")
    g = LED.nodes["base"].geo["led"]; V, N, U, T, c, I = weld(np.vstack(g[0]), np.vstack(g[1]), np.vstack(g[4]), np.vstack(g[5]), np.ones((sum(map(len, g[0])), 4)), np.concatenate(g[2])); prims["led"] = dict(V=V, N=N, T=T, U=U, Q=np.zeros((len(V), 2)), C=np.ones((len(V), 4)), I=I)
    V = A((-MX, MY0, Z0 + .004), (MX, MY0, Z0 + .004), (MX, MY1, Z0 + .004), (-MX, MY1, Z0 + .004)); prims["mirror"] = dict(V=V, N=np.tile(A(0, 0, 1), (4, 1)), T=np.tile([1., 0, 0, 1], (4, 1)), U=V[:, :2], Q=np.zeros((4, 2)), C=np.ones((4, 4)), I=np.array([0, 1, 2, 0, 2, 3]))
    V, U, I = [], [], []; n = 40; r = 17.
    for i in range(n + 1):
        an = math.radians(-62 + 124 * i / n)
        for y in (-3., 11.): V.append((r * math.sin(an), y, r * math.cos(an))); U.append((1 - i / n, 1 - (y + 3) / 14))
    for i in range(n): I += [2 * i, 2 * i + 1, 2 * i + 3, 2 * i, 2 * i + 3, 2 * i + 2]
    V = np.array(V, float); N = -V * [1, 0, 1] / r; f = np.cross(V[I[1]] - V[I[0]], V[I[2]] - V[I[0]]); I = np.array(I); I = I if f @ N[I[0]] > 0 else I.reshape(-1, 3)[:, ::-1].ravel(); prims["street"] = dict(V=V, N=N, T=np.tile([1., 0, 0, 1], (len(V), 1)), U=np.array(U), Q=np.zeros((len(V), 2)), C=np.ones((len(V), 4)), I=I)
    print("room", write_glb(WORK + "/stage/room.glb", prims), sorted(prims))
