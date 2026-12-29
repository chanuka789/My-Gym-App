"""Step 2: clothes (cloth simulation), hair, eyes, glasses, watch, shoes. Writes avatar.glb and its textures."""
import os, sys, math, pickle, json, struct
import numpy as np, bpy, bmesh
from mathutils import Vector as V3, Matrix
from mathutils.bvhtree import BVHTree
from PIL import Image, ImageDraw, ImageFilter
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path[:0] = [HERE, HERE + "/../animation", HERE + "/../look"]
from skin import *
from strands import *
S = os.environ["SPOTTER_WORK"]; rng = np.random.default_rng(11); B = pickle.load(open(S + "/stage/body.pkl", "rb")); V, N, T, UT, HF, W, BN, M, ze, s_, ue, ve, HS, piv, J = (B[k] for k in "V N T UT HF W BN M ze s_ ue ve HS piv J".split()); bi = {k: i for i, k in enumerate(BN)}; nb = len(BN)
bpy.ops.wm.open_mainfile(filepath=S + "/human0.blend"); b = bpy.data.objects["Human"]; rig = [o for o in bpy.data.objects if o.type == "ARMATURE"][0]; C = bpy.context; D = bpy.data; bones = {x.name: x for x in rig.data.bones}
hs = lambda P, w=1.: piv + (np.asarray(P, float) - piv) * (1 + (HS - 1) * (np.asarray(w)[..., None] if np.ndim(w) else w))
OUT = []   # name, material, P, N, T(4), UV0, UV1, colour, triangles, weights, morphs
def tang(P, N_, U, F):
    """Tangents from picture coordinates (glTF rule: v grows downwards)."""
    a, b_, c = (P[F[:, i]] for i in range(3)); ua, ub, uc = (U[F[:, i]] for i in range(3)); e1, e2 = b_ - a, c - a; d1, d2 = ub - ua, uc - ua; r = d1[:, 0] * d2[:, 1] - d1[:, 1] * d2[:, 0]; r = np.where(np.abs(r) < 1e-14, 1e-14, r); t = (e1 * d2[:, 1:] - e2 * d1[:, 1:]) / r[:, None]; q = (e2 * d1[:, :1] - e1 * d2[:, :1]) / r[:, None]; ar = np.linalg.norm(np.cross(e1, e2), axis=1)[:, None]; t = unit(t) * ar; q = unit(q) * ar; Ts, Bs = np.zeros_like(P), np.zeros_like(P)
    for i in range(3): np.add.at(Ts, F[:, i], t); np.add.at(Bs, F[:, i], q)
    t = unit(Ts - (Ts * N_).sum(1)[:, None] * N_); w = np.sign((np.cross(N_, t) * -Bs).sum(1)); return np.c_[t, np.where(w == 0, 1, w)]
def put(name, mat, P, Nn, U, F, Wt, U1=None, Tn=None, col=None, morph=None):
    F = np.asarray(F, int).reshape(-1, 3); OUT.append(dict(name=name, mat=mat, P=np.asarray(P, float), N=unit(Nn), U=U, U1=U if U1 is None else U1, F=np.asarray(F, int), W=Wt, T=tang(np.asarray(P, float), unit(Nn), U, np.asarray(F, int)) if Tn is None else Tn, C=col, M=morph))
def one(bone, n): w = np.zeros((n, nb)); w[:, bi[bone]] = 1; return w
def split(tri, uv):
    """Mesh with one vertex per (vertex, picture point)."""
    k = np.concatenate([tri.reshape(-1, 1), np.round(uv.reshape(-1, 2) * 2e5).astype(np.int64)], 1); _, f, inv = np.unique(k, axis=0, return_index=True, return_inverse=True); return tri.ravel()[f], uv.reshape(-1, 2)[f] * [1, -1] + [0, 1], inv.ravel().reshape(-1, 3)
def grab(o):
    """Blender object -> arrays (welded, smooth normals)."""
    dg = C.evaluated_depsgraph_get(); m = D.meshes.new_from_object(o.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg); m.calc_loop_triangles(); P = np.array([v.co[:] for v in m.vertices]); F = np.array([t.vertices[:] for t in m.loop_triangles]); return P, F, m
def nrm(P, F): f = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]]); X = np.zeros_like(P); [np.add.at(X, F[:, i], f) for i in range(3)]; return unit(X)

# ------------------------------------------------------------------ skin
for name, mat, sel in (("head", "face", HF), ("limbs", "limbs", ~HF)): i, u, F = split(T[sel], UT[sel]); put(name, mat, V[i], N[i], u, F, W[i], morph={k: d[i] for k, d in M.items()} if name == "head" else None)

# ------------------------------------------------------------------ clothes
full = None
def base_mesh():
    """Whole body under the clothes (also the collision body)."""
    for m in b.modifiers:
        if m.name in ("Hide helpers", "Armature"): m.show_viewport = False
    dg = C.evaluated_depsgraph_get(); me = D.meshes.new_from_object(b.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg); nm = {g.index: g.name for g in b.vertex_groups}; n = len(me.vertices); G = np.zeros((n, nb)); body = np.zeros(n, bool); head = np.zeros(n)
    for v in me.vertices:
        for g in v.groups:
            k = nm[g.group]
            if k in bi: G[v.index, bi[k]] = g.weight
            elif k == "body": body[v.index] = g.weight > .5
    P = np.array([v.co[:] for v in me.vertices]); F = [p.vertices[:] for p in me.polygons if all(body[i] for i in p.vertices)]; u = np.unique(np.concatenate(F)); r = -np.ones(n, int); r[u] = np.arange(len(u)); G = G[u]; G /= G.sum(1, keepdims=True) + 1e-9; return hs(P[u], G[:, bi["head"]]), [tuple(int(r[i]) for i in f) for f in F], G
BP, BF, BW = base_mesh(); arm = [bi[k] for k in BN if k.startswith(("upperarm", "lowerarm", "hand", "index", "middle", "ring", "pinky", "thumb"))]; aw = BW[:, arm].sum(1)
ua = {s: J["upperarm_" + s] for s in "lr"}
def armt(P): a, t = ua["l"]; d = t - a; Q = P * 1.; Q[:, 0] = np.abs(Q[:, 0]); return (Q - a) @ d / (d @ d)
def garment(name, keep, grow, cuts, sm_=6):
    """Starts from the body surface, moves it out, smooths it and cuts the openings."""
    bm = bmesh.new(); bm.verts.layers.int.new("i"); [bm.verts.layers.float.new("w%d" % k) for k in range(nb)]; lay = bm.verts.layers.int["i"]; lw = [bm.verts.layers.float["w%d" % k] for k in range(nb)]; vs = [bm.verts.new(p) for p in BP]
    for i, v in enumerate(vs): v[lay] = i
    for f in BF:
        if all(keep[i] for i in f): bm.faces.new([vs[i] for i in f])
    bmesh.ops.delete(bm, geom=[v for v in bm.verts if not v.link_faces], context="VERTS"); bm.normal_update()
    for v in bm.verts:
        for k in np.nonzero(BW[v[lay]])[0]: v[lw[k]] = BW[v[lay], k]
    for _ in range(sm_): bmesh.ops.smooth_vert(bm, verts=[v for v in bm.verts if not v.is_boundary], factor=.5, use_axis_x=True, use_axis_y=True, use_axis_z=True)
    bm.normal_update(); P = np.array([v.co[:] for v in bm.verts]); g = grow(P, aw[[v[lay] for v in bm.verts]], np.array([v.normal[:] for v in bm.verts]))
    for v, d in zip(bm.verts, g): v.co += V3(d)
    for co, no, side in cuts:
        ge = [*bm.verts, *bm.edges, *bm.faces] if side is None else [e for f in bm.faces if all(v.co.x * side > .16 and (v.co.z > 1.12 or v.co.x * side > .27) for v in f.verts) for e in (f, *f.edges, *f.verts)]
        bmesh.ops.bisect_plane(bm, geom=list(set(ge)), plane_co=V3(co), plane_no=V3(no), clear_outer=True, dist=1e-5)
    m = D.meshes.new(name); bm.to_mesh(m); bm.free(); o = D.objects.new(name, m); C.scene.collection.objects.link(o); return o
def sub(o, k): q = o.modifiers.new("s", "SUBSURF"); q.levels = k; q.subdivision_type = "CATMULL_CLARK"; C.view_layer.objects.active = o; bpy.ops.object.select_all(action="DESELECT"); o.select_set(True); bpy.ops.object.modifier_apply(modifier="s")
def weights(o): m = o.data; n = len(m.vertices); w = np.zeros((n, nb)); a = np.empty(n); [(m.attributes["w%d" % k].data.foreach_get("value", a), w.__setitem__((slice(None), k), a)) for k in range(nb)]; w = np.clip(w, 0, None); return w / (w.sum(1, keepdims=True) + 1e-9)
def simulate(o, pin, frames=34, grow=.03, bend=.35, dist=.0035, selfc=False, body=None):
    import time; t0 = time.time()
    """Lets the cloth fall on the body, so real folds appear."""
    sc = C.scene; m = D.meshes.new("bodyc"); m.from_pydata((BP if body is None else body).tolist(), [], BF); bo = D.objects.new("bodyc", m); sc.collection.objects.link(bo); c = bo.modifiers.new("c", "COLLISION"); bo.collision.thickness_outer = dist; bo.collision.cloth_friction = 12; g = o.vertex_groups.new(name="pin"); [g.add([int(i)], float(pin[i]), "REPLACE") for i in np.nonzero(pin > .001)[0]]
    q = o.modifiers.new("cloth", "CLOTH"); s = q.settings; s.quality = 4; s.mass = .18; s.air_damping = 2.; s.tension_stiffness = s.compression_stiffness = 14; s.shear_stiffness = 6; s.bending_stiffness = bend; s.tension_damping = s.compression_damping = s.shear_damping = 8; s.bending_damping = .6; s.vertex_group_mass = "pin"; s.pin_stiffness = 1.; s.shrink_min = -grow; q.collision_settings.distance_min = dist; q.collision_settings.collision_quality = 2; q.collision_settings.use_self_collision = selfc; q.collision_settings.self_distance_min = .003; q.point_cache.frame_start, q.point_cache.frame_end = 1, frames; sc.frame_start, sc.frame_end = 1, frames
    for f in range(1, frames + 1):
        sc.frame_set(f)
        if f in (2, 10, 20): print(o.name, "frame", f, round(time.time() - t0, 1), "s", flush=True)
    P, F, me = grab(o); o.modifiers.remove(q); D.objects.remove(bo); return P
def over_shorts(P, F, arm):
    """Body with the thickness of the shorts: the shirt lies on top of them."""
    T_ = np.array([t for f in F for t in [(f[0], f[i], f[i + 1]) for i in range(1, len(f) - 1)]]); return P + nrm(P, T_) * (.0135 * np.clip((.990 - P[:, 2]) / .025, 0, 1) * np.clip((P[:, 2] - .55) / .1, 0, 1) * (arm < .3))[:, None]
def pinmask(P, rules): return np.clip(sum(rules), 0, 1)
NB = J["neck_01"][0][2] + .004
if not os.path.exists(S + "/stage/cloth.pkl") or "cloth" in sys.argv:
    tee = garment("tee", ((BP[:, 2] > .78) & (BP[:, 2] < 1.60) & (BW[:, bi["head"]] < .45)) & ((aw < .35) | (armt(BP) < 1.02)) & ~((aw < .35) & (np.abs(BP[:, 0]) > .32)),
        lambda P, a, n: n * (.014 + .012 * np.clip((1.36 - P[:, 2]) / .4, 0, 1) * (1 - np.clip(a, 0, 1)) + .013 * np.clip(a, 0, 1) * np.clip(armt(P), 0, 1))[:, None],
        [((np.array(ua[s][0]) + (np.array(ua[s][1]) - np.array(ua[s][0])) * .80), unit(np.array(ua[s][1]) - np.array(ua[s][0])), sg) for s, sg in (("l", 1), ("r", -1))] + [((0, 0, .845), (0, 0, -1), None), ((0, 0, NB), unit(np.array([0, -.42, 1.])), None)])
    sub(tee, 1); P0 = np.array([v.co[:] for v in tee.data.vertices]); d_ = (P0 - [0, 0, NB]) @ unit(np.array([0, -.42, 1.])); pin = np.clip((d_ + .030) / .022, 0, 1) * (np.abs(P0[:, 0]) < .15); print("shirt points", len(P0)); PT = simulate(tee, pin, body=over_shorts(BP, BF, aw)); WT = weights(tee); FT = np.array([t.vertices[:] for t in (tee.data.calc_loop_triangles() or tee.data.loop_triangles)])
    sho = garment("shorts", (BP[:, 2] > .40) & (BP[:, 2] < 1.06) & (aw < .3), lambda P, a, n: (n * np.where(np.abs(P[:, 0]) < .05, [[.4], [1.], [1.]], 1.).T if False else n * np.c_[np.where(np.abs(P[:, 0]) < .05, .4, 1.), np.ones(len(P)), np.ones(len(P))]) * (.013 + .024 * np.clip((.94 - P[:, 2]) / .36, 0, 1))[:, None], [((0, 0, .985), (0, 0, 1), None), ((0, 0, .510), (0, 0, -1), None)], 8)
    sub(sho, 1); P0 = np.array([v.co[:] for v in sho.data.vertices]); pin = np.clip((P0[:, 2] - .945) / .025, 0, 1); print("shorts points", len(P0)); PS = simulate(sho, pin, grow=.025, bend=.6); WS = weights(sho); FS = np.array([t.vertices[:] for t in (sho.data.calc_loop_triangles() or sho.data.loop_triangles)])

    pickle.dump(dict(PT=PT, FT=FT, WT=WT, PS=PS, FS=FS, WS=WS), open(S + "/stage/cloth.pkl", "wb")); print("moved", np.linalg.norm(PT - np.array([v.co[:] for v in tee.data.vertices]), axis=1).mean().round(4))
K = pickle.load(open(S + "/stage/cloth.pkl", "rb")); pickle.dump(dict(BP=over_shorts(BP, BF, aw), BF=BF, BW=BW), open(S + "/stage/under.pkl", "wb"))

def flat_uv(P, Nn, x0, x1, z0, z1):
    """Garment laid out flat: front on the left half, back on the right half."""
    return P, Nn, x0, x1, z0, z1
def cloth_put(name, mat, P, F, Wt, box):
    """One vertex per side, picture = front + back laid flat, second picture = metres for the weave."""
    x0, x1, z0, z1 = box; Nn = nrm(P, F); fc = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]]); fr = fc[:, 1] < 0; k = F * 2 + (~fr)[:, None]; u_, inv = np.unique(k, return_inverse=True); vi, bk = u_ // 2, u_ % 2; Q = P[vi]; U = np.stack([((Q[:, 0] - x0) / (x1 - x0) * np.where(bk, -1, 1) + bk) * .5 + bk * .5, 1 - (Q[:, 2] - z0) / (z1 - z0)], 1); G = inv.reshape(-1, 3)
    m = np.stack([Q[:, 0], -Q[:, 2]], 1); put(name, mat, Q, Nn[vi], U, G, Wt[vi], U1=m); return vi
TB, SB_ = (-.62, .62, .78, 1.56), (-.36, .36, .46, 1.02)
def thick_edge(P, F, Wt, r=.0022, keep=None):
    """Rolled hem along open edges: gives the fabric a visible thickness."""
    E = np.sort(np.concatenate([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]]), 1); e, c = np.unique(E, axis=0, return_counts=True); e = e[c == 1]; nb_ = {}; [(nb_.setdefault(a, []).append(b_), nb_.setdefault(b_, []).append(a)) for a, b_ in e.tolist()]; loops = []; seen = set()
    for st in nb_:
        if st in seen: continue
        L = [st]; seen.add(st)
        while True:
            n_ = [x for x in nb_[L[-1]] if x not in seen]
            if not n_: break
            L.append(n_[0]); seen.add(n_[0])
        if len(L) > 12: loops.append(L)
    return loops
def ring_tube(pts, r, seg=8, closed=True, flat=1.):
    n = len(pts); T_ = unit(np.roll(pts, -1, 0) - np.roll(pts, 1, 0)) if closed else unit(np.gradient(pts, axis=0)); u = unit(np.cross(T_[0], [.3, .2, .9])); X, Nn, U = [], [], []; an = np.linspace(0, 2 * np.pi, seg + 1); L = 0; m = n + 1 if closed else n
    for i in range(m):
        t = T_[i % n]; u = unit(u - (u @ t) * t); w = np.cross(t, u); d = np.cos(an)[:, None] * u + np.sin(an)[:, None] * w * flat; L += np.linalg.norm(pts[i % n] - pts[i - 1]) if i else 0; X.append(pts[i % n] + d * r); Nn.append(unit(d)); U.append(np.c_[an * r, np.full(seg + 1, L)])
    F = [];  [F.extend([(a, a + 1, a + seg + 2), (a, a + seg + 2, a + seg + 1)]) for i in range(m - 1) for a in range(i * (seg + 1), i * (seg + 1) + seg)]; return np.concatenate(X), np.concatenate(Nn), np.concatenate(U), np.array(F)
def near_w(P, Q, Wq): from scipy.spatial import cKDTree; return Wq[cKDTree(Q).query(P)[1]]
def smooth_loop(P, n=3):
    for _ in range(n): P = (np.roll(P, 1, 0) + P * 2 + np.roll(P, -1, 0)) / 4
    return P
K["FS_"] = np.array(K["FS"])[(np.array(K["PS"])[np.array(K["FS"])][:, :, 2].max(1) < .925)]
for nm, mt, P, F, Wt, bx in (("tee", "tee", K["PT"], K["FT"], K["WT"], TB), ("shorts", "shorts", K["PS"], K["FS_"], K["WS"], SB_)):
    cloth_put(nm, mt, P, F, Wt, bx)
    for L in thick_edge(P, F, Wt):
        q = P[L]; col = nm == "tee" and q[:, 2].mean() > 1.40; q = smooth_loop(q, 2); X, n_, u_, f_ = ring_tube(q, .0062 if col else .0026, 10 if col else 6, True, 1.)
        if col: X = X + 0; COLLAR = q
        put(nm + "_hem", mt, X, n_, np.tile([.5, .02], (len(X), 1)) + u_ * .001, f_, near_w(X, P, Wt), U1=u_)
# a thin dark layer under the clothes closes every gap between shirt and shorts
keep_ = (BP[:, 2] > .50) & (BP[:, 2] < 1.40) & (aw < .6); Q_ = np.concatenate([[(f[0], f[i], f[i + 1]) for i in range(1, len(f) - 1)] for f in BF if all(keep_[i] for i in f)]); bn_ = nrm(BP, np.array([t for f in BF for t in [(f[0], f[i], f[i + 1]) for i in range(1, len(f) - 1)]])); used_ = np.unique(Q_); rm_ = -np.ones(len(BP), int); rm_[used_] = np.arange(len(used_)); PU = (BP - bn_ * .006)[used_]; put("under", "under", PU, bn_[used_], PU[:, [0, 2]] * [1, -1], rm_[Q_], BW[used_], U1=PU[:, [0, 2]] * [1, -1])
# socks
k = (BP[:, 2] > .07) & (BP[:, 2] < .27) & (aw < .3); so = garment("socks", k, lambda P, a, n: n * .0045, [((0, 0, .185), (0, 0, 1), None), ((0, 0, .085), (0, 0, -1), None)], 3); sub(so, 1); P, F, m_ = grab(so); Ws = weights(so); n_ = nrm(P, F); an = np.arctan2(P[:, 1] + .02, P[:, 0] - np.sign(P[:, 0]) * .13); u1 = np.stack([an * .042, -P[:, 2]], 1); put("socks", "socks", P, n_, u1, F, Ws, U1=u1)
for L in thick_edge(P, F, Ws):
    if P[L][:, 2].mean() > .15: X, n2, u2, f2 = ring_tube(smooth_loop(P[L], 2), .0032, 8); put("socks_hem", "socks", X, n2, u2, f2, near_w(X, P, Ws), U1=u2)

# ------------------------------------------------------------------ hair
vis = HF & (B["inner"] == 0); TH = T[vis]; HAIR = Hair(); BEARD = Hair(); LASH = Hair(); BODYH = Hair(); d_down = np.array([0, 0, -1.])
f, b3 = scatter(V, TH, B["scalp"] ** 1.5, rng, 6200); r0, n0 = at(V, TH, f, b3), unit(at(N, TH, f, b3)); up = np.clip((r0[:, 2] - (piv[2] + (ze + .058 - piv[2]) * HS)) / .05, 0, 1) * np.clip((n0[:, 2] + .25) / .6, 0, 1); front = np.clip((-r0[:, 1] - .06) / .05, 0, 1)
top = up > .12; ln = .011 + .034 * up ** .8 + .004 * front * up; 
for sel, kk, rad, trn, ribs in ((top, 9, (.0024, .0050), (1.1, 2.1), 3), (~top, 5, (.0008, .0020), (.5, 1.1), 1)):
    i = np.nonzero(sel)[0][:1750 if ribs == 3 else 3400]; m = len(i); L_ = ln[i] * rng.uniform(.72, 1.18, m); R_ = rng.uniform(*rad, m) * np.clip(L_ / .03, .35, 1); lean = np.array([0, -.18, .25]) * up[i][:, None] + d_down * (.55 * (1 - up[i]))[:, None]; base = curl(r0[i], n0[i], L_, R_, rng.uniform(*trn, m) * np.clip(L_ / .035, .5, 1.2), rng, kk, .35, lean, .28)
    for q in range(ribs):
        off = rng.normal(0, .0011, (m, 1, 3)) * np.linspace(.3, 1.6, kk)[None, :, None]; var = rng.uniform(0, 1, m); HAIR.add(base + (off if ribs > 1 else 0), n0[i], .00120 if ribs > 1 else .00095, f[i], b3[i], var, lambda t: .30 + .70 * np.clip(t * 1.25, 0, 1), .6, rng, 1.2)
f, b3 = scatter(V, TH, B["beard"] ** 1.2, rng, 7600); r0, n0 = at(V, TH, f, b3), unit(at(N, TH, f, b3)); zl = (r0[:, 2] - piv[2]) / HS + piv[2]; mous = np.clip((zl - (ze - .072)) / .008, 0, 1) * (np.abs(r0[:, 0]) < .042); side_ = np.clip((np.abs(r0[:, 0]) - .045) / .03, 0, 1); d = unit(n0 * .75 + d_down * .75 + np.stack([np.sign(r0[:, 0]) * mous * .8, 0 * mous, 0 * mous], 1)); L_ = (.0105 - .0045 * side_ - .003 * mous) * rng.uniform(.55, 1.25, len(f)); m = len(f)
BEARD.add(straight(r0, d, L_, rng, 3, rng.normal(0, .55, (m, 3)) + d_down * .4, .22), n0, .00058, f, b3, rng.uniform(0, 1, m), lambda t: .45 + .55 * t, .7, rng, .8)
f, b3 = scatter(V, TH, B["brow"], rng, 760); r0, n0 = at(V, TH, f, b3), unit(at(N, TH, f, b3)); sx = np.sign(r0[:, 0]); inn = np.clip((.030 - np.abs(r0[:, 0])) / .015, 0, 1); d = unit(np.stack([sx * (1 - .55 * inn), -.10 + 0 * sx, .10 + .75 * inn - .30 * (1 - inn)], 1) + n0 * .22); BEARD.add(straight(r0 + n0 * .0003, d, rng.uniform(.0050, .0088, len(f)), rng, 4, d_down * .25 + rng.normal(0, .15, (len(f), 3)), .10), n0, .00042, f, b3, rng.uniform(0, 1, len(f)), .8, .8, rng, .5)
# eyes: ball, iris picture, lashes along the lids
bvh = BVHTree.FromPolygons(V.tolist(), T.tolist()); EYE = []; lid_tri = {}
def tri_near(p): h = bvh.find_nearest(V3(p)); i = h[2]; a, b_, c = V[T[i]]; M_ = np.stack([a, b_, c], 1); w = np.linalg.lstsq(np.vstack([M_, np.ones(3)]), np.concatenate([np.array(h[0]), [1.]]), rcond=None)[0]; return i, np.clip(w, 0, 1)
for sg, c0 in zip((-1, 1), B["eyeC"]):
    c = hs(np.array(c0)); near = (np.linalg.norm((V - [c[0], 0, c[2]]) * [1, 0, 1], axis=1) < .021) & (V[:, 1] < -.08) & HEAD_ if (HEAD_ := V[:, 2] > 1.5) is not None else None; lid = V[near & (np.abs(V[:, 2] - c[2]) < .02), 1].min(); R_ = .0150 * HS; cen = np.array([c[0], lid + R_ + .0030, c[2]]); EYE.append((cen, R_)); nu, nv_ = 28, 40; th, ph = np.meshgrid(np.linspace(0, np.pi * .62, nu), np.linspace(0, 2 * np.pi, nv_), indexing="ij"); dirs = np.stack([np.sin(th) * np.cos(ph), -np.cos(th), np.sin(th) * np.sin(ph)], -1); bulge = 1 + .035 * np.clip(1 - (th / .42) ** 2, 0, 1); X = (cen + dirs * (R_ * bulge)[..., None]).reshape(-1, 3); rr = th / (np.pi * .62) * .5; U = np.stack([.5 + rr * np.cos(ph), .5 - rr * np.sin(ph)], -1).reshape(-1, 2); F = []; [F.extend([(a, a + nv_ + 1, a + 1), (a, a + nv_, a + nv_ + 1)]) for i in range(nu - 1) for a in range(i * nv_, i * nv_ + nv_ - 1)]; F = np.array(F); f_ = np.cross(X[F[:, 1]] - X[F[:, 0]], X[F[:, 2]] - X[F[:, 0]]); flip = (f_ * (X[F].mean(1) - cen)).sum(1) < 0; F[flip] = F[flip][:, ::-1]; n_ = nrm(X, F); put("eye_l" if c[0] > 0 else "eye_r", "eye", X, n_, U, F, one("head", len(X)))
    for up_, cnt, l0, l1 in ((1, 92, .0070, .0100), (-1, 46, .0035, .0052)):
        pts, ds, fs, bs_ = [], [], [], []
        for q in np.linspace(-.92, .92, cnt):
            x = c[0] + q * .0148 * HS; z = None
            for k_ in np.linspace(0, .016, 60):
                h = bvh.ray_cast(V3((x, -.4, c[2] + up_ * k_)), V3((0, 1, 0)))[0]
                if h is not None and h.y < cen[1] - math.sqrt(max(0, R_ ** 2 - (x - cen[0]) ** 2 - (up_ * k_) ** 2)) + .0012: z = np.array(h); break
            if z is None: continue
            i, w = tri_near(z); out = 1 if x > 0 else -1; pts.append(z + [0, -.0002, 0]); ds.append(unit(np.array([(q * .55 + out * .12), -1.0, up_ * .35]))); fs.append(i); bs_.append(w)
        if len(pts) < 5: print("no lid", sg, up_); continue
        pts, ds = np.array(pts), np.array(ds); m = len(pts); LASH.add(straight(pts, ds, rng.uniform(l0, l1, m), rng, 5, np.tile([0, -.1, up_ * 1.1], (m, 1)), .07), ds, .00042, np.array(fs), np.array(bs_), rng.uniform(0, .4, m), .9, .9, rng, .1)
TA = T
def strands_put(name, mat, H_, tri, morph=True):
    P, Nn, Tn, U, C2, I, f, b3 = H_.done(); w = at(W, tri, f, b3); w /= w.sum(1, keepdims=True); s_ = np.cross(Nn, Tn); T4 = np.c_[unit(s_), np.ones(len(P))]; put(name, mat, P, Nn, U, I, w, Tn=T4, col=np.c_[C2[:, 0], C2[:, 1], np.zeros(len(P)), np.ones(len(P))], morph={k: at(d, tri, f, b3) for k, d in M.items()} if morph else None); print(name, len(I), "triangles")
strands_put("hair", "hair", HAIR, TH, False); strands_put("beard", "beard", BEARD, TH); strands_put("lash", "lash", LASH, TA)
# hair on arms and legs
TL_ = T[~HF]; ctr = V[TL_].mean(1); lw = np.zeros(len(V)); h_ = V[:, 2]; leg = (B["aw"] < .5) & (h_ < .56); lw[leg] = np.clip((h_[leg] - .17) / .03, 0, 1); ar_ = (B["aw"] >= .5) & (B["hw"] < .4); e_ = W[:, bi["lowerarm_l"]] + W[:, bi["lowerarm_r"]]; lw[ar_] = np.clip(e_[ar_] * 1.3 - .15, 0, 1) * np.clip(.55 + .6 * N[ar_, 2], .12, 1); f, b3 = scatter(V, TL_, lw, rng, 5200); r0, n0 = at(V, TL_, f, b3), unit(at(N, TL_, f, b3)); isl = r0[:, 2] < .6; ax = np.zeros_like(r0); ax[isl] = d_down
for s, sg in (("l", 1), ("r", -1)): q = ~isl & (r0[:, 0] * sg > 0); ax[q] = unit(J["hand_" + s][0] - J["lowerarm_" + s][0]) * .8 + np.cross(unit(J["hand_" + s][0] - J["lowerarm_" + s][0]), n0[q]) * .5 * sg
d = unit(ax + n0 * .42); m = len(f); BODYH.add(straight(r0, d, np.where(isl, .0125, .0100) * rng.uniform(.5, 1.25, m), rng, 3, -n0 * .35 + rng.normal(0, .35, (m, 3)), .25), n0, .00030, f, b3, rng.uniform(0, .6, m), .85, .85, rng, .2); strands_put("bodyhair", "bodyhair", BODYH, TL_, False)
exec(open(HERE + "/extras.py").read())
exec(open(HERE + "/export.py").read())
