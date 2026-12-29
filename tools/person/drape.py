"""Step 4: how the clothes fold in every body position.
drape.py run <part> <parts>   simulates the clothes in many exercise poses (several processes in parallel)
drape.py learn                finds the main fold shapes and a rule: body position -> folds. The app uses that rule for every movement."""
import os, sys, pickle, math, time, struct
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path[:0] = [HERE + "/../animation", HERE]
S = os.environ["SPOTTER_WORK"]; os.environ["NO_MESH"] = "1"; OUT = S + "/drape"; NEW = S + "/drape2"; os.makedirs(OUT, exist_ok=True); os.makedirs(NEW, exist_ok=True)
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
        for p in ps: out.append(({0: 0, 1.: 0, .4: 0, .5: 1, .2: 1, .6: 1, .8: 1}[p], f"{e['id']}@{p}", e["fn"](p)[0]))
        out.append((2, f"{e['id']}@x", build.spoil(e["fn"], e["bad"])(.6 if e["kind"] != "cycle" else .3)[0]))
    return [(n, P) for _, n, P in sorted(out, key=lambda q: q[0])]   # the most important positions first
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
        fn = f"{NEW}/{name.replace('@', '__')}.npz"
        if os.path.exists(fn): continue
        t0 = time.time(); R, pos, _ = RIG.solve(P); L = locals_(R); g = R["pelvis"].T @ A(0, -1, 0); seq = [fk(L, sm) for sm in (1 - np.cos(np.linspace(0, np.pi, F1))) / 2]; seq += [seq[-1]] * F2
        for o in list(D.objects): D.objects.remove(o)
        for me in list(D.meshes): D.meshes.remove(me)
        bo = keyed("body", BF, [skin(BV, BW, *q) for q in seq]); bo.modifiers.new("c", "COLLISION"); bo.collision.thickness_outer = .0035; bo.collision.cloth_friction = 14; gb = toB(g[None])[0] * grav; sc.gravity = tuple(gb); sc.use_gravity = True; sc.frame_start, sc.frame_end = 1, FR; res = {}
        gc = R["spine_03"].T @ A(0, -1, 0)
        if gc[2] < -.5:   # lying on the back: a bench or the floor holds the shirt
            far = (skin(BV, BW, *seq[-1])[:, :] @ g).max() + .004; me = D.meshes.new("pad"); q3 = np.linalg.svd(g[None])[2][1:]; me.from_pydata(toB(np.array([a * q3[0] + b * q3[1] for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))]) * 1.6).tolist(), [], [(0, 1, 2, 3)]); pad = D.objects.new("pad", me); sc.collection.objects.link(pad); pad.modifiers.new("c", "COLLISION"); pad.collision.thickness_outer = .003; pad.collision.cloth_friction = 20
            for fr, d in ((1, far + .5), (F1, far), (FR, far)): pad.location = tuple(toB((g * d)[None])[0]); pad.keyframe_insert("location", frame=fr)
        objs = []
        for nm, V, F, W, bend, pin in (("tee", K["PT"], K["FT"], K["WT"], .30, None),) + ((("shorts", K["PS"], K["FS"], K["WS"], .5, None),) if "all" in sys.argv else ()):
            V = toY(V); W = weights_for(BN, W); pin = np.clip((V[:, 1] - V[:, 1].max() + .050) / .030, 0, 1) * (np.abs(V[:, 0]) < .13) if nm == "tee" else np.clip((V[:, 1] - V[:, 1].max() + .035) / .02, 0, 1); o = keyed(nm, [tuple(int(i) for i in f) for f in F], [skin(V, W, *q) for q in seq]); gr = o.vertex_groups.new(name="pin"); [gr.add([int(i)], float(pin[i]), "REPLACE") for i in np.nonzero(pin > .001)[0]]
            q = o.modifiers.new("cloth", "CLOTH"); s = q.settings; s.quality = 5; s.mass = .16; s.air_damping = 4.; s.tension_stiffness = s.compression_stiffness = 14; s.shear_stiffness = 6; s.bending_stiffness = bend; s.tension_damping = s.compression_damping = s.shear_damping = 10; s.bending_damping = .8; s.vertex_group_mass = "pin"; s.pin_stiffness = 1.; q.collision_settings.distance_min = .0035; q.collision_settings.collision_quality = 3; q.point_cache.frame_start, q.point_cache.frame_end = 1, FR; objs.append((nm, o, V, W))
        for f in range(1, FR + 1): sc.frame_set(f)
        dg = C.evaluated_depsgraph_get(); Rm, Tm = seq[-1]
        for nm, o, V, W in objs:
            ev = o.evaluated_get(dg).data; X = np.empty(len(V) * 3); ev.vertices.foreach_get("co", X); X = toY(X.reshape(-1, 3)); M = np.einsum("vj,jab->vab", W, Rm); t = np.einsum("vj,jb->vb", W, Tm - np.einsum("jab,jb->ja", Rm, P0)); d = np.linalg.solve(M, (X - t)[..., None])[..., 0] - V; res[nm] = d.astype(np.float32)
        np.savez(fn, f=feature(R), **res); print(name, round(time.time() - t0, 1), "s max", *(round(float(np.linalg.norm(res[n], axis=1).max()) * 100, 1) for n in res), "cm", flush=True)

if sys.argv[1] == "learn":
    from scipy.spatial import cKDTree
    K = pickle.load(open(S + "/stage/cloth.pkl", "rb")); B = pickle.load(open(S + "/stage/body.pkl", "rb")); BN = B["BN"]; GAR = {"tee": (toY(K["PT"]), np.array(K["FT"]), weights_for(BN, K["WT"]), 12), "shorts": (toY(K["PS"]), np.array(K["FS"]), weights_for(BN, K["WS"]), 9)}
    KO = pickle.load(open(S + "/stage/cloth_old.pkl", "rb")); od, oldix = cKDTree(toY(KO["PT"])).query(GAR["tee"][0], 4); oldw = 1 / (od + 2e-4) ** 2; oldw /= oldw.sum(1, keepdims=True)
    todo = [(n, P) for n, P in poses() if os.path.exists(f"{OUT}/{n.replace('@', '__')}.npz")]; Rs, Fs = [], []; ST = {n: [] for n in GAR}
    for name, P in todo:
        R, pos, _ = RIG.solve(P); Rm, Tm = fk(locals_(R), 1.); z = dict(np.load(f"{OUT}/{name.replace('@', '__')}.npz")); f2 = f"{NEW}/{name.replace('@', '__')}.npz"
        if os.path.exists(f2): z["tee"] = np.load(f2)["tee"]
        else: z["tee"] = (z["tee"][oldix] * oldw[..., None]).sum(1)
        Fs.append(feature(R)); Rs.append((Rm, Tm))
        for nm, (V, F, W, _) in GAR.items():
            M = np.einsum("vj,jab->vab", W, Rm); d = z[nm].astype(float); x = np.einsum("vab,vb->va", M, d)   # where the simulated cloth is, compared with cloth that only follows the bones
            n_ = np.linalg.norm(x, axis=1); x *= np.minimum(1, .16 / (n_ + 1e-9))[:, None]; Mt = M.transpose(0, 2, 1); ST[nm].append((np.linalg.solve(Mt @ M + .06 * np.eye(3), (Mt @ x[..., None]))[..., 0], np.percentile(n_, 99)))
    Fs = np.array(Fs); names = [n for n, _ in todo]; print(len(names), "positions")
    # the left side can learn from the right side
    LR = {k: KEYS.index(k[:-2] + ("_r" if k.endswith("_l") else "_l")) if k[-2:] in ("_l", "_r") else i for i, k in enumerate(KEYS)}; Mf = np.zeros_like(Fs)
    for i, k in enumerate(KEYS): Mf[:, i * 3:i * 3 + 3] = Fs[:, LR[k] * 3:LR[k] * 3 + 3] * [1, -1, -1]
    Mf[:, 42:45], Mf[:, 45:48] = Fs[:, 42:45] * [-1, 1, 1], Fs[:, 45:48] * [-1, 1, 1]
    IMP = {"tee": dict(spine_01=1., spine_02=1.4, spine_03=1.2, neck_01=.1, clavicle=.7, upperarm=1.0, lowerarm=.12, thigh=.45, calf=.0, gh=.3, gc=.9), "shorts": dict(spine_01=.7, spine_02=.3, spine_03=.1, neck_01=0, clavicle=0, upperarm=0, lowerarm=0, thigh=1.2, calf=.45, gh=.8, gc=0.)}
    res = {}
    for nm, (V, F, W, k) in GAR.items():
        X = np.array([s[0] for s in ST[nm]]); q = np.array([s[1] for s in ST[nm]]); ok = q < .24; mi = cKDTree(V * [-1, 1, 1]).query(V)[1]; X2 = X[:, mi] * [-1, 1, 1]; sc = np.concatenate([np.full(3, IMP[nm][n if n in IMP[nm] else n[:-2]]) for n in KEYS] + [np.full(3, IMP[nm]["gh"]), np.full(3, IMP[nm]["gc"])]); A_ = np.concatenate([X[ok], X2[ok]]); C_ = np.concatenate([Fs[ok], Mf[ok]]) * sc; print(nm, "used", ok.sum(), "of", len(ok), "worst", [names[i] for i in np.argsort(-q)[:6]])
        # smooth over the neighbours a little: small errors of the simulation go away, folds stay
        nb = [[] for _ in V]; [(nb[f[i]].append(f[(i + 1) % len(f)]), nb[f[(i + 1) % len(f)]].append(f[i])) for f in F for i in range(len(f))]; mxn = 8; NB = np.array([(n + [i] * mxn)[:mxn] for i, n in enumerate(nb)]); A_ = A_ * .5 + A_[:, NB].mean(2) * .5
        mean = A_.mean(0); D = (A_ - mean).reshape(len(A_), -1); G = D @ D.T; w, U = np.linalg.eigh(G); w, U = w[::-1][:k], U[:, ::-1][:, :k]; S_ = np.sqrt(np.maximum(w, 1e-12)); Bk = (U.T @ D) / S_[:, None]; Y = U * S_; amp = Y.std(0); Bk = (Bk * amp[:, None]).reshape(k, -1, 3); Y = Y / amp; print("  shapes explain", round(100 * float(w.sum() / np.trace(G)), 1), "%")
        d2 = ((C_[:, None] - C_[None]) ** 2).sum(-1); best = None
        for wd in (.5, .8, 1.2, 1.8, 2.7, 4.):
            for lam in (.02, .08, .25, .6):
                Ph = np.exp(-d2 * wd); Ki = np.linalg.inv(Ph + lam * np.eye(len(Ph))); a = Ki @ Y; loo = a / np.diag(Ki)[:, None]; e = float(np.sqrt((loo ** 2 * amp ** 2).sum() / (Y ** 2 * amp ** 2).sum()))
                if best is None or e < best[0]: best = (e, wd, lam, a)
        e, wd, lam, a = best; print("  error for unseen positions", round(e, 2), "width", wd, "ridge", lam); res[nm] = dict(k=k, B=Bk, mean=mean, C=C_, a=a, wd=wd, sc=sc, V=V)
    pickle.dump({n: dict(V=r["V"], mean=r["mean"], B=r["B"]) for n, r in res.items()}, open(S + "/stage/folds.pkl", "wb"))
    # the rule for the app: rest turns of the joints first, then one block for each garment
    q4 = lambda R: np.array(quat(R)); rest = [np.array(m)[:3, :3] / np.linalg.norm(np.array(m)[:3, :3], axis=0) for m in RIG.rest]; par = lambda i: rest[PAR[i]] if PAR[i] >= 0 else np.eye(3); conj = lambda q: q * [-1, -1, -1, 1]; use = KEYS + ["pelvis", "spine_01", "spine_02", "spine_03"]; idx = [NAMES.index(n) for n in use]
    o = bytearray(struct.pack("<3i", len(KEYS), 4, 2)); o += np.array(idx, "<i4").tobytes(); o += np.array([np.r_[q4(par(i)), conj(q4(rest[i]))] for i in idx], "<f4").tobytes()
    for nm, r in res.items(): n, f = r["C"].shape; o += struct.pack("<3if", n, f, r["k"], r["wd"]); o += r["sc"].astype("<f4").tobytes() + r["C"].astype("<f4").tobytes() + r["a"].astype("<f4").tobytes()
    open(S + "/stage/cloth.bin", "wb").write(o); print("cloth.bin", len(o) // 1024, "KB")
