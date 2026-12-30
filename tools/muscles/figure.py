"""Makes the muscle figure of the app from BodyParts3D (real muscles, measured on a body).
BodyParts3D, (c) The Database Center for Life Science, licensed under CC Attribution 4.0 International.
figure.py <work folder> [preview]   needs: isa.zip and elements.txt in <work>/anat, see docs/BUILD.md"""
import bpy, sys, os, re, json, zipfile, collections, math
import numpy as np
W = sys.argv[1] + "/anat"; PRE = "preview" in sys.argv; Z = zipfile.ZipFile(W + "/isa.zip"); ZN = {os.path.basename(n)[:-4]: n for n in Z.namelist() if n.endswith(".obj")}
C = collections.defaultdict(set)
for l in open(W + "/elements.txt", encoding="utf-8").read().split("\n")[1:]:
    p = l.split("\t")
    if len(p) >= 3: C[p[1]].add(p[2].strip())
def files(*names): return sorted({f for n in names for side in ("", "left ", "right ") for f in C.get(side + n, C.get(n if not side else "", ()))} & set(ZN))
def both(n):
    """'clavicular part of # pectoralis major' stands for both sides."""
    r = set(); [r.update(C.get(n.replace("#", s).replace("  ", " ").strip(), ())) for s in ("left", "right")]; r.update(C.get(n.replace("# ", ""), ())); return r & set(ZN)
G = dict(chest=["clavicular part of # pectoralis major", "sternocostal part of # pectoralis major", "abdominal part of # pectoralis major"], front_delts=["clavicular part of # deltoid"], side_delts=["acromial part of # deltoid"], rear_delts=["spinal part of # deltoid"],
    biceps=["long head of # biceps brachii", "short head of # biceps brachii", "# brachialis"], triceps=["long head of # triceps brachii", "lateral head of # triceps brachii", "medial head of # triceps brachii"],
    forearms=["# brachioradialis", "# extensor carpi radialis longus", "# extensor carpi radialis brevis", "# extensor digitorum", "# extensor carpi ulnaris", "# extensor digiti minimi", "# flexor carpi radialis", "# palmaris longus", "# flexor carpi ulnaris", "humeral head of # flexor carpi ulnaris", "ulnar head of # flexor carpi ulnaris", "# flexor digitorum superficialis", "humeral head of # pronator teres", "ulnar head of # pronator teres", "# flexor digitorum profundus", "# flexor pollicis longus", "# abductor pollicis longus", "# extensor pollicis brevis", "# extensor pollicis longus", "# anconeus", "# supinator", "# pronator quadratus", "# extensor indicis"],
    obliques=["# external oblique", "# serratus anterior"], traps=["descending part of # trapezius"], mid_back=["transverse part of # trapezius", "ascending part of # trapezius", "# rhomboid major", "# rhomboid minor", "# infraspinatus muscle", "# teres minor", "# teres major"],
    lower_back=["# iliocostalis lumborum", "# iliocostalis thoracis", "# longissimus thoracis", "# spinalis thoracis", "# multifidus"], glutes=["# gluteus maximus"], hip_abductors=["# gluteus medius", "# tensor fasciae latae", "# gluteus minimus"], hip_flexors=["# psoas major", "# iliacus"],
    quads=["# rectus femoris", "# vastus lateralis", "# vastus medialis", "# vastus intermedius"], adductors=["# adductor longus", "# adductor magnus", "# adductor brevis", "# gracilis", "# pectineus", "# adductor minimus"], hamstrings=["long head of # biceps femoris", "short head of # biceps femoris", "# semitendinosus", "# semimembranosus"],
    calves=["medial head of # gastrocnemius", "lateral head of # gastrocnemius", "# soleus", "# plantaris", "# popliteus"], shins=["# tibialis anterior", "# extensor digitorum longus", "# extensor hallucis longus", "# fibularis longus", "# fibularis brevis", "# fibularis tertius"])
REST = ["# sartorius", "# iliotibial tract", "# calcaneal tendon", "# sternocleidomastoid", "# scalenus anterior", "# scalenus medius", "# scalenus posterior", "# splenius capitis", "# splenius cervicis", "# levator scapulae", "# omohyoid", "# sternohyoid", "# sternothyroid", "# semispinalis capitis", "# supraspinatus", "# subscapularis", "# coracobrachialis", "linea alba", "# tibialis posterior", "# flexor digitorum longus", "# flexor hallucis longus", "# obturator internus", "# pectoralis minor", "# platysma", "# quadratus femoris"]
def load(f):
    V, F = [], []
    for l in Z.read(ZN[f]).decode("utf-8", "ignore").split("\n"):
        if l.startswith("v "): V.append([float(x) for x in l.split()[1:4]])
        elif l.startswith("f "): q = [int(x.split("/")[0]) - 1 for x in l.split()[1:]]; F += [(q[0], q[i], q[i + 1]) for i in range(1, len(q) - 1)]
    return np.array(V) / 1000, np.array(F, int)
if __name__ == "__main__" and "list" in sys.argv:
    for g, l in {**G, "rest": REST}.items():
        fs = {n: both(n) for n in l}; print(g, sum(map(len, fs.values())), "files; missing:", [n for n, v in fs.items() if not v])
    v, f = load("FJ2810"); print("skin", v.min(0), v.max(0), len(f)); b = [n for n in C if "bone" in n and len(C[n]) == 1]; print(len(b), b[:12]); v, f = load(sorted(both("# rectus femoris"))[0]); print("rectus femoris", v.min(0), v.max(0), len(f))

# ------------------------------------------------------------------ the figure
def smooth(t): t = np.clip(t, 0, 1); return t * t * (3 - 2 * t)
def normals(V, F): f = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]]); N = np.zeros_like(V); [np.add.at(N, F[:, i], f) for i in range(3)]; return N / (np.linalg.norm(N, axis=1, keepdims=True) + 1e-12)
def join(l):
    V, F, U, n = [], [], [], 0
    for v, f, u in l: V.append(v); F.append(f + n); U.append(u); n += len(v)
    return np.concatenate(V), np.concatenate(F), np.concatenate(U)
def fibre(v):
    """Own coordinates of one muscle: first along its length, then across. The fine lines of the fibres follow them."""
    c = v.mean(0); u, s, vt = np.linalg.svd(v[:: max(1, len(v) // 3000)] - c, full_matrices=False); return (v - c) @ vt.T + np.random.default_rng(len(v)).uniform(0, 9, 3)
def weld(v, f): u, i = np.unique(np.round(v, 5), axis=0, return_inverse=True); f = i.reshape(-1)[f]; return u, f[(f[:, 0] != f[:, 1]) & (f[:, 1] != f[:, 2]) & (f[:, 0] != f[:, 2])]
def relax(V, F, n, keep=None):
    E = np.concatenate([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]]); E = np.concatenate([E, E[:, ::-1]]); d = np.bincount(E[:, 0], minlength=len(V))[:, None] + 1e-9
    for _ in range(n): S_ = np.zeros_like(V); np.add.at(S_, E[:, 0], V[E[:, 1]]); W_ = S_ / d; V = V * .5 + W_ * .5 if keep is None else V * keep[:, None] + (V * .5 + W_ * .5) * (1 - keep[:, None])
    return V
def grid(at, nu, nv): u, v = np.meshgrid(np.linspace(0, 1, nu), np.linspace(0, 1, nv), indexing="ij"); P = at(u.ravel(), v.ravel()); i = (np.arange(nu - 1)[:, None] * nv + np.arange(nv - 1)).ravel(); return P, np.concatenate([np.stack([i, i + nv, i + nv + 1], 1), np.stack([i, i + nv + 1, i + 1], 1)]), u.ravel(), v.ravel()
def build():
    from mathutils.bvhtree import BVHTree
    from mathutils import Vector as V3
    out = {}; sk, sf = weld(*load("FJ2810")); sn = normals(sk, sf); out_ = (sn * (sk - sk.mean(0))).sum(1).mean(); sn = sn if out_ > 0 else -sn; torso = np.abs(sk[:, 0]) < .19; ft = [tuple(t) for t in sf if torso[t].all() and .60 < sk[t, 2].mean() < 1.40]; tree = BVHTree.FromPolygons(sk.tolist(), ft)
    axis = lambda z: -.095 + 0 * z
    def onskin(phi, z, deep):   # point on the body at an angle around the spine (0 = back, 180 = front), a little under the skin
        P = np.empty((len(phi), 3))
        for i, (a, h) in enumerate(zip(phi, z)):
            d = V3((math.sin(a), math.cos(a), 0)); far = lambda h: (lambda t: t[3] if t[0] is not None else .15)(tree.ray_cast(V3((0, axis(h), h)), d)); r = min(far(h), far(min(h, 1.09)) * 1.03, .152 / max(abs(d.x), .2)); P[i] = np.array(V3((0, axis(h), h)) + d * (r - deep[i]))
        return P
    for g, names in G.items(): out[g] = join([(v, f, fibre(v)) for n in names for x in sorted(both(n)) for v, f in [weld(*load(x))]])
    # the thin front sheet of the outer muscle would hide the stomach muscle
    v, f, u = out["obliques"]; c = v[f].mean(1); w = np.interp(c[:, 2], [.78, .88, 1.01, 1.10, 1.16], [.032, .056, .070, .076, .066]); out["obliques"] = (v, f[~((np.abs(c[:, 0]) < w) & (c[:, 1] < -.10) & (c[:, 2] < 1.17))], u)
    # wide back muscle: from the spine and the hip bone up to the armpit
    lat = []
    for s in (1, -1):
        def at(u, v):   # u: from the inner to the outer edge, v: from the hip up
            z = .905 + v * .275; inner = np.radians(np.interp(v, [0, .25, .55, .80, 1], [62, 44, 20, 7, 24])); outer = np.radians(np.interp(v, [0, .3, .7, 1], [92, 97, 104, 100])); a = inner + (outer - inner) * u; e = np.minimum(np.minimum(u, 1 - u) / .10, np.minimum(v, 1 - v) / .06); return onskin(s * a, z + .030 * u * v, .0035 + .014 * (1 - smooth(e)))
        P, F, u, v = grid(at, 46, 70); F = F if s < 0 else F[:, ::-1]; P = relax(P, F, 4); lat.append((P, F, np.stack([(u - 1) * .16 + v * .30, (u * .16 + (1 - v) * .30), 0 * u], 1) + s * 3))
    out["lats"] = join(lat)
    # stomach muscle: two bands with three cross lines
    ab = []; cuts = np.array([.0, .30, .53, .74, 1.0])
    for s in (1, -1):
        def at(u, v):
            z = .790 + v * .365; w = np.interp(v, [0, .25, .6, .85, 1], [.024, .050, .064, .070, .060]); x = .0045 + u * w; k = np.clip(np.searchsorted(cuts, v, side="right") - 1, 0, 3); t = (v - cuts[k]) / (cuts[k + 1] - cuts[k]); soft = np.where(k == 0, .5, 1.); e = np.minimum(np.minimum(u, 1 - u) / .20, np.minimum(np.where(k == 0, 1., t), np.where(k == 3, 1. - t * 0 if False else 1 - t + (k == 3) * .3, 1 - t)) / .16 / soft); r = .13; a = np.pi - np.arcsin(np.clip(x / np.maximum(r, x + 1e-6), 0, .95)); P = np.empty((len(u), 3)); d = V3((0, 1, 0))
            for i in range(len(u)): h = tree.ray_cast(V3((s * x[i], -.095, z[i])), -d); y = h[0].y if h[0] is not None else -.2; P[i] = (s * x[i], y + .0012 + .0125 * (1 - smooth(e[i])), z[i])
            return P
        P, F, u, v = grid(at, 40, 150); F = F if s > 0 else F[:, ::-1]; P = relax(P, F, 2); ab.append((P, F, np.stack([v * .365, u * .07, 0 * u], 1) + s * 2))
    out["abs"] = join(ab)
    P, F, u, v = grid(lambda u, v: np.stack([.050 * np.cos(2 * np.pi * u), -.066 + .034 * np.sin(2 * np.pi * u), 1.30 + .19 * v], 1), 40, 12)   # closes the neck between the muscles
    out["rest"] = join([(v_, f, fibre(v_)) for n in REST for x in sorted(both(n)) for v_, f in [weld(*load(x))]] + [(P, F[:, ::-1], np.stack([P[:, 2], P[:, 0], P[:, 1]], 1))])
    bones = {f for k in C for f in C[k] if len(C[k]) <= 2 and re.search(r"\b(rib|vertebra|sternum|manubrium|clavicle|scapula|humerus|radius|ulna|hip bone|sacrum|coccyx|femur|patella|tibia|fibula|costal cartilage|xiphoid process|intervertebral disk)\b", k) and not re.search("artery|vein|nerve|ligament|branch|muscle|part of .*(vein|artery)", k)} & set(ZN); out["bone"] = join([(v, f, v * 1.) for x in sorted(bones) for v, f in [weld(*load(x))]]); print(len(bones), "bones")
    head = (sk[:, 2] > 1.396 + .082 * smooth((sk[:, 1] + .125) / .11) * smooth((.066 - np.abs(sk[:, 0])) / .022)) & (np.abs(sk[:, 0]) < .12); hand = (np.abs(sk[:, 0]) > .20) & (sk[:, 2] < .775 - .10 * (np.abs(sk[:, 0]) - .27)); foot = sk[:, 2] < .030; k = head | hand | foot; kf = k[sf].all(1); eyes = []
    for sx in (1, -1): P, F, u, v = grid(lambda u, v: np.stack([sx * .0322 + .0142 * np.sin(np.pi * v) * np.cos(2 * np.pi * u), -.1682 + .0142 * np.sin(np.pi * v) * np.sin(2 * np.pi * u), 1.5165 + .0142 * np.cos(np.pi * v)], 1), 24, 16); eyes.append((P, F, P * 1.))
    out["skin"] = join([(relax(sk, sf, 2), sf[kf], sk * 1.)] + eyes)
    return out
def mat(name, col, rough, bump, fine):
    m = bpy.data.materials.new(name); m.use_nodes = True; T = m.node_tree; N, L = T.nodes, T.links; b = N["Principled BSDF"]; b.inputs["Roughness"].default_value = rough; b.inputs["Specular IOR Level"].default_value = .45
    ao = N.new("ShaderNodeAmbientOcclusion"); ao.inputs["Distance"].default_value = .035; ao.samples = 8; r = N.new("ShaderNodeValToRGB"); r.color_ramp.elements[0].position = .25; r.color_ramp.elements[0].color = (col * .22, col * .22, col * .23, 1); r.color_ramp.elements[1].position = .95; r.color_ramp.elements[1].color = (col, col, col * 1.01, 1); L.new(ao.outputs["AO"], r.inputs[0])
    a = N.new("ShaderNodeAttribute"); a.attribute_name = "fib"; mp = N.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (14, 330 * fine, 330 * fine); L.new(a.outputs["Vector"], mp.inputs[0]); n = N.new("ShaderNodeTexNoise"); n.inputs["Detail"].default_value = 3; n.inputs["Scale"].default_value = 1.; L.new(mp.outputs[0], n.inputs["Vector"])
    mx = N.new("ShaderNodeMix"); mx.data_type = "RGBA"; mx.blend_type = "MULTIPLY"; mx.inputs[0].default_value = .55 if bump else 0; rr = N.new("ShaderNodeValToRGB"); rr.color_ramp.elements[0].position = .30; rr.color_ramp.elements[0].color = (.45, .45, .46, 1); rr.color_ramp.elements[1].position = .62; L.new(n.outputs[0], rr.inputs[0]); L.new(r.outputs[0], mx.inputs[6]); L.new(rr.outputs[0], mx.inputs[7]); L.new(mx.outputs[2], b.inputs["Base Color"])
    if bump: bp = N.new("ShaderNodeBump"); bp.inputs["Strength"].default_value = bump; bp.inputs["Distance"].default_value = .0022; L.new(n.outputs[0], bp.inputs["Height"]); L.new(bp.outputs[0], b.inputs["Normal"])
    return m
if __name__ == "__main__" and "list" not in sys.argv:
    bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene; O = build(); M = dict(muscle=mat("muscle", .50, .44, .6, 1.), rest=mat("rest", .42, .48, .5, 1.), bone=mat("bone", .55, .5, 0, 1.), skin=mat("skin", .46, .40, 0, 1.)); obs = {}
    for k, (v, f, u) in O.items():
        me = bpy.data.meshes.new(k); me.from_pydata(v.tolist(), [], f.tolist()); me.update(); a = me.attributes.new("fib", "FLOAT_VECTOR", "POINT"); a.data.foreach_set("vector", u.astype(np.float32).ravel()); me.polygons.foreach_set("use_smooth", np.ones(len(me.polygons), bool)); ob = bpy.data.objects.new(k, me); sc.collection.objects.link(ob); me.materials.append(M.get(k, M["muscle"])); obs[k] = ob
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); sc.collection.objects.link(cam); sc.camera = cam; cam.data.type = "ORTHO"; cam.data.ortho_scale = 1.80; w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True; w.node_tree.nodes["Background"].inputs[0].default_value = (.9, .93, 1, 1); w.node_tree.nodes["Background"].inputs[1].default_value = .32; lights = []
    for p, e, s in (((-1.5, -1.9, 2.4), 56, .9), ((1.7, -1.7, 1.1), 11, 1.4), ((1.5, 1.2, 1.9), 40, .7), ((-1.5, 1.2, 1.5), 28, .7)):
        l = bpy.data.lights.new("l", "AREA"); l.energy = e; l.size = s; o = bpy.data.objects.new("l", l); sc.collection.objects.link(o); lights.append((o, p))
    r = sc.render; r.engine = "CYCLES"; sc.cycles.device = "CPU"; r.film_transparent = True; r.resolution_x, r.resolution_y = (640, 980); r.image_settings.file_format = "PNG"; r.image_settings.color_mode = "RGBA"; sc.view_settings.view_transform = "Standard"; sc.cycles.use_denoising = True; from mathutils import Vector as V3
    out = W + "/out"; os.makedirs(out, exist_ok=True); em = bpy.data.materials.new("on"); em.use_nodes = True; T = em.node_tree; T.nodes.clear(); e = T.nodes.new("ShaderNodeEmission"); T.links.new(e.outputs[0], T.nodes.new("ShaderNodeOutputMaterial").inputs[0]); hold = bpy.data.materials.new("off"); hold.use_nodes = True; T = hold.node_tree; T.nodes.clear(); h = T.nodes.new("ShaderNodeHoldout"); T.links.new(h.outputs[0], T.nodes.new("ShaderNodeOutputMaterial").inputs[0])
    for view, sg in (("front", -1), ("back", 1)):
        cam.location = (0, sg * 4, .782); cam.rotation_euler = (math.pi / 2, 0, 0 if sg < 0 else math.pi)
        for o, p in lights: q = V3((p[0] * -sg, p[1] * -sg, p[2])); o.location = q; o.rotation_euler = (V3((0, -.1, .85)) - q).to_track_quat("-Z", "Y").to_euler()
        sc.cycles.samples = 24 if PRE else 160; r.filepath = f"{out}/{view}_base.png"; bpy.ops.render.render(write_still=True)
        if PRE: continue
        keep = {k: o.data.materials[0] for k, o in obs.items()}; sc.cycles.samples = 12; sc.cycles.use_denoising = False; w.node_tree.nodes["Background"].inputs[1].default_value = 0
        for k in obs:
            if k in ("rest", "bone", "skin"): continue
            for j, o in obs.items(): o.data.materials[0] = em if j == k else hold
            r.filepath = f"{out}/{view}_{k}.png"; bpy.ops.render.render(write_still=True)
        for k, m in keep.items(): obs[k].data.materials[0] = m
        sc.cycles.use_denoising = True; w.node_tree.nodes["Background"].inputs[1].default_value = .32
    print("done")

