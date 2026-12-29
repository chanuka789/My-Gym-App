"""Step 4: how the clothes fold in every body position.
drape.py run <part> <parts>   simulates the clothes in many exercise poses (several processes in parallel)
drape.py learn                finds the main fold shapes and a rule: body position -> folds. The app uses that rule for every movement."""
import os, sys, pickle, math, time
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path[:0] = [HERE + "/../animation", HERE]
S = os.environ["SPOTTER_WORK"]; os.environ["NO_MESH"] = "1"; OUT = S + "/drape"; os.makedirs(OUT, exist_ok=True)
import make
from kit import build
from kit.rig import *
from kit.mesh import *
from kit import mesh as _m
_m.LOD[0] = 1
for _q in build.EQ.values(): _q["build"](Machine(_q["id"]))
RIG = build.RIG; NAMES = RIG.names; PAR = RIG.parent; ORDER = RIG.order; P0 = np.array([RIG.p0[n] for n in NAMES]); IP = NAMES.index("pelvis"); toY = lambda P: np.stack([P[:, 0], P[:, 2], -P[:, 1]], 1); toB = lambda P: np.stack([P[:, 0], -P[:, 2], P[:, 1]], 1)
def rotvec(R): a = np.arccos(np.clip((np.trace(R) - 1) / 2, -1, 1)); v = np.array([R[2, 1] - R[1, 2], R[0, 2] - R[2, 0], R[1, 0] - R[0, 1]]); return v / (2 * np.sin(a) + 1e-9) * a if a < 3.05 else unit(v + 1e-6) * a
def rodr(v): a = np.linalg.norm(v); return np.eye(3) if a < 1e-8 else axis_angle(v / a, np.degrees(a))
KEYS = ["spine_01", "spine_02", "spine_03", "neck_01", "clavicle_l", "upperarm_l", "clavicle_r", "upperarm_r", "lowerarm_l", "lowerarm_r", "thigh_l", "thigh_r", "calf_l", "calf_r"]
def locals_(R): return {n: (R[NAMES[PAR[i]]].T @ R[n] if PAR[i] >= 0 and n not in ("Root", "pelvis") else np.eye(3)) for i, n in enumerate(NAMES)}
def feature(R):
    """Numbers that describe the position: joint turns + which way gravity pulls (in hip space)."""
    L = locals_(R); v = np.concatenate([rotvec(L[k]) for k in KEYS] + [R["pelvis"].T @ A(0, -1, 0), R["spine_03"].T @ A(0, -1, 0)]); return v
def fk(L, s=1.):
    """Joint turns (share s of the way from the resting position) -> rotation and position of every joint, hips fixed."""
    R = np.zeros((len(NAMES), 3, 3)); T = np.zeros((len(NAMES), 3))
    for i in ORDER:
        n = NAMES[i]; p = PAR[i]
        if p < 0 or n == "pelvis": R[i] = np.eye(3); T[i] = P0[i]
        else: R[i] = R[p] @ rodr(rotvec(L[n]) * s); T[i] = T[p] + R[p] @ (P0[i] - P0[p])
    return R, T
def skin(V, W, R, T): out = np.zeros_like(V); [out.__iadd__(W[:, j:j + 1] * ((V - P0[j]) @ R[j].T + T[j])) for j in np.nonzero(W.max(0) > 1e-4)[0]]; return out
def poses():
    """All positions: three to five moments of each exercise, plus the common mistakes and small random changes."""
    out = []; rng = np.random.default_rng(1)
    for e in build.EX.values():
        ps = [0, .5, 1.] if e["kind"] != "cycle" else [0, .2, .4, .6, .8]
        for p in ps: out.append((f"{e['id']}@{p}", e["fn"](p)[0]))
        out.append((f"{e['id']}@x", build.spoil(e["fn"], e["bad"])(.6 if e["kind"] != "cycle" else .3)[0]))
    return out
def weights_for(BN, W): X = np.zeros((len(W), len(NAMES))); [X.__setitem__((slice(None), NAMES.index(n)), W[:, k]) for k, n in enumerate(BN) if n in NAMES]; return X / (X.sum(1, keepdims=True) + 1e-9)

if sys.argv[1] == "run":
    import bpy
    k, m = int(sys.argv[2]), int(sys.argv[3]); B = pickle.load(open(S + "/stage/body.pkl", "rb")); K = pickle.load(open(S + "/stage/cloth.pkl", "rb")); U = pickle.load(open(S + "/stage/under.pkl", "rb")); BN = B["BN"]; bpy.ops.wm.read_factory_settings(use_empty=True); C, D = bpy.context, bpy.data; sc = C.scene
    BV, BF, BW = toY(U["BP"]), U["BF"], weights_for(BN, U["BW"]); keep = (BV[:, 1] > .30); u = np.nonzero(keep)[0]; r = -np.ones(len(BV), int); r[u] = np.arange(len(u)); BF = [tuple(int(r[i]) for i in f) for f in BF if all(keep[i] for i in f)]; BV, BW = BV[u], BW[u]
    todo = poses()[k::m]; F1, F2 = 15, 13; FR = F1 + F2; grav = 9.81
    def keyed(name, F, frames):
        me = D.meshes.new(name); me.from_pydata(toB(frames[0]).tolist(), [], F); o = D.objects.new(name, me); sc.collection.objects.link(o)
        for q, X in enumerate(frames): sk = o.shape_key_add(name=str(q), from_mix=False); sk.data.foreach_set("co", toB(X).astype(np.float32).ravel())
        ks = me.shape_keys; ks.use_relative = False
        for q in range(len(frames)): ks.eval_time = ks.key_blocks[q].frame; ks.keyframe_insert("eval_time", frame=q + 1)
        [setattr(p, "interpolation", "LINEAR") for fc in _curves(ks) for p in fc.keyframe_points]; return o
    def _curves(ks):
        a = ks.animation_data.action
        try: return list(a.fcurves)
        except Exception: return [f for l in a.layers for s in l.strips for b in s.channelbags for f in b.fcurves]
    for name, P in todo:
        fn = f"{OUT}/{name.replace('@', '__')}.npz"
        if os.path.exists(fn): continue
        t0 = time.time(); R, pos, _ = RIG.solve(P); L = locals_(R); g = R["pelvis"].T @ A(0, -1, 0); seq = [fk(L, sm) for sm in (1 - np.cos(np.linspace(0, np.pi, F1))) / 2]; seq += [seq[-1]] * F2
        for o in list(D.objects): D.objects.remove(o)
        for me in list(D.meshes): D.meshes.remove(me)
        bo = keyed("body", BF, [skin(BV, BW, *q) for q in seq]); bo.modifiers.new("c", "COLLISION"); bo.collision.thickness_outer = .0035; bo.collision.cloth_friction = 14; gb = toB(g[None])[0] * grav; sc.gravity = tuple(gb); sc.use_gravity = True; sc.frame_start, sc.frame_end = 1, FR; res = {}
        objs = []
        for nm, V, F, W, bend, pin in (("tee", K["PT"], K["FT"], K["WT"], .30, None), ("shorts", K["PS"], K["FS"], K["WS"], .5, None)):
            V = toY(V); W = weights_for(BN, W); pin = np.clip((V[:, 1] - V[:, 1].max() + .050) / .030, 0, 1) * (np.abs(V[:, 0]) < .13) if nm == "tee" else np.clip((V[:, 1] - V[:, 1].max() + .035) / .02, 0, 1); o = keyed(nm, [tuple(int(i) for i in f) for f in F], [skin(V, W, *q) for q in seq]); gr = o.vertex_groups.new(name="pin"); [gr.add([int(i)], float(pin[i]), "REPLACE") for i in np.nonzero(pin > .001)[0]]
            q = o.modifiers.new("cloth", "CLOTH"); s = q.settings; s.quality = 5; s.mass = .16; s.air_damping = 4.; s.tension_stiffness = s.compression_stiffness = 14; s.shear_stiffness = 6; s.bending_stiffness = bend; s.tension_damping = s.compression_damping = s.shear_damping = 10; s.bending_damping = .8; s.vertex_group_mass = "pin"; s.pin_stiffness = 1.; q.collision_settings.distance_min = .0035; q.collision_settings.collision_quality = 3; q.point_cache.frame_start, q.point_cache.frame_end = 1, FR; objs.append((nm, o, V, W))
        for f in range(1, FR + 1): sc.frame_set(f)
        dg = C.evaluated_depsgraph_get(); Rm, Tm = seq[-1]
        for nm, o, V, W in objs:
            ev = o.evaluated_get(dg).data; X = np.empty(len(V) * 3); ev.vertices.foreach_get("co", X); X = toY(X.reshape(-1, 3)); M = np.einsum("vj,jab->vab", W, Rm); t = np.einsum("vj,jb->vb", W, Tm - np.einsum("jab,jb->ja", Rm, P0)); d = np.linalg.solve(M, (X - t)[..., None])[..., 0] - V; res[nm] = d.astype(np.float32)
        np.savez(fn, f=feature(R), **res); print(name, round(time.time() - t0, 1), "s max", *(round(float(np.linalg.norm(res[n], axis=1).max()) * 100, 1) for n in res), "cm", flush=True)
