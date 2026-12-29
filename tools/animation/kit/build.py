"""Turns exercise definitions into GLB machines, binary clips and catalog.json, and checks every movement."""
import json, os, struct, sys
from dataclasses import replace
import numpy as np
from .mesh import *
from .rig import *

EQ, EX = {}, {}
RIG = Rig(os.environ["SPOTTER_WORK"] + "/avatar_base.glb")
smooth = lambda t: t * t * (3 - 2 * t)

def equip(id, name, group, about, setup, tags=""):
    def deco(fn): EQ[id] = dict(id=id, name=name, group=group, about=about, setup=setup, tags=tags, build=fn); return fn
    return deco

def ex(id, eq, name, muscles, move, wrong, kind="rep", second=(), tempo=(1.3, .5, 2.0, .3), cycle=1.1, sets=3, reps="10-12", rest=75, level=1, setup=(), bad="half", view=-35, warm=False, unit_="kg", met=None, keys=None, zoom=1.0):
    """The decorated function gets phase p (0 = start, 1 = end of the effort) and returns (Pose, parts)."""
    def deco(fn): EX[id] = dict(id=id, eq=eq, name=name, muscles=list(muscles), second=list(second), move=list(move), wrong=list(wrong), kind=kind, tempo=tempo, cycle=cycle, sets=sets, reps=reps, rest=rest, level=level, setup=list(setup), bad=bad, view=view, unit=unit_, met=met, fn=fn, keys=keys, zoom=zoom); return fn
    return deco

# ---------- common mistakes, applied to any movement
def spoil(fn, b):
    def g(p):
        q = p
        if b == "half": q = .42 * p
        if b == "over": q = -.22 + 1.22 * p
        P, parts = fn(q)
        if b == "swing": P.pitch += -16 * smooth(p) + 7; P.flex += 6 - 6 * p
        if b == "round": P.flex += 34; P.neck += 8
        if b == "arch": P.flex -= 24
        if b == "shrug": P.shrug += 1.25; P.neck += 10
        if b == "neck": P.neck += 26
        if b == "lean": P.pitch += 16
        if b == "hips": P.hip = (P.hip[0], P.hip[1] + .085 * (0.35 + .65 * p), P.hip[2])
        if b == "sag": P.hip = (P.hip[0], P.hip[1] - .09, P.hip[2]); P.flex -= 14
        if b == "pike": P.hip = (P.hip[0], P.hip[1] + .17, P.hip[2])
        if b == "twist": P.twist += 20 * np.sin(p * np.pi); P.side += 8 * p
        if b in ("flare", "tuck"):
            for a, sg in (("L", 1), ("R", -1)):
                arm = getattr(P, a)
                if arm: setattr(P, a, replace(arm, pole=(sg * 1.0, .55, -.15) if b == "flare" else (sg * .1, -1, .5)))
        if b == "knees":
            for a, sg in (("FL", 1), ("FR", -1)):
                l = getattr(P, a)
                if l: setattr(P, a, replace(l, pole=(-sg * .75, 0, 1)))
        if b == "heels":
            for a in ("FL", "FR"):
                l = getattr(P, a)
                if l and l.at is not None: setattr(P, a, replace(l, heel=l.heel + 26 * smooth(max(0, 1 - p))))
        return P, parts
    return g

# ---------- sampling
def schedule(e, bad):
    k = e["kind"]
    if k == "rep":
        a, h, c, r = e["tempo"]
        if bad == "drop" or bad == "swing": a, h, c, r = .6, .1, .5, .15
        T = a + h + c + r; n = e["keys"] or max(16, int(round(T / .15)))
        def P(t): return smooth(t / a) if t < a else 1. if t < a + h else 1 - smooth((t - a - h) / c) if t < a + h + c else 0.
        ts = np.arange(n) / n * T; return T, [P(t) for t in ts], [0 if t < a + h * .5 else 1 for t in ts]
    if k == "hold": T = 4.; n = 16; ts = np.arange(n) / n; return T, [.5 - .5 * np.cos(2 * np.pi * t) for t in ts], [0 if t >= .5 else 1 for t in ts]
    T = e["cycle"] * (.72 if bad == "drop" else 1); n = e["keys"] or 24; ts = np.arange(n) / n; return T, list(ts), [2] * n

def held_trs(spec, pos, R):
    if spec in ("l", "r"):
        G = R["grip_" + spec]; k, t, n = G[:, 0], G[:, 1], G[:, 2]; x = t if spec == "l" else -t; return pos["grip_" + spec], np.stack([x, np.cross(k, x), k], 1), None
    a, b = pos["grip_l"], pos["grip_r"]; x = unit(a - b); k = R["grip_l"][:, 0] + R["grip_r"][:, 0]; k = unit(k - k @ x * x); return (a + b) / 2, np.stack([x, np.cross(k, x), k], 1), None

def sample(e, m, bad=None):
    fn = spoil(e["fn"], bad) if bad else e["fn"]; T, ps, br = schedule(e, bad); joints, trans, tracks, diags, world = [], [], {}, [], []
    for p in ps:
        P, parts = fn(p); R, pos, dg = RIG.solve(P); Q, tr = RIG.locals(R, pos); joints.append(Q); trans.append(tr); diags.append(dg); parts = dict(parts or {}); show = parts.pop("show", ())
        fr = {}
        for n, node in m.nodes.items():
            t0, R0, s0 = m.rest(n); v = parts.get(n)
            if isinstance(v, str): v = held_trs(v, pos, R)
            elif isinstance(v, tuple) and len(v) == 2 and hasattr(node, "cable"): v = cable_trs(np.array(v[0], float), np.array(v[1], float))
            elif v is not None and not isinstance(v, tuple): v = (t0 + np.array(v, float), None, None)
            if v is None: t, Rr, s = t0, R0, s0
            else: t = t0 if v[0] is None else np.array(v[0], float); Rr = R0 if v[1] is None else v[1]; s = s0 if len(v) < 3 or v[2] is None else np.array(v[2], float)
            if node.optional and n not in show and n not in parts: s = A(1e-4, 1e-4, 1e-4)
            fr[n] = (t, quat(Rr), s, Rr)
        world.append((R, pos, fr))
        for n, x in fr.items(): tracks.setdefault(n, []).append(x)
    J = np.array(joints)
    for k in range(1, len(J)): J[k] *= np.where((J[k] * J[k - 1]).sum(1) < 0, -1, 1)[:, None]
    return dict(T=T, p=ps, br=br, J=J, tr=np.array(trans), tracks=tracks, diag=diags, world=world, n=len(ps))

def pack(s, m):
    q16 = lambda a: np.round(np.clip(a, -1, 1) * 32767).astype("<i2").tobytes(); o = bytearray(struct.pack("<Hf", s["n"], s["T"])); o += bytes(int(round(np.clip(p, 0, 1) * 255)) for p in s["p"]); o += bytes(s["br"]); J = s["J"]; o += struct.pack("<B", J.shape[1])
    for i in range(J.shape[1]):
        an = np.abs(J[:, i] - J[0, i]).max() > 4e-4; o += struct.pack("<B", int(an)); o += q16(J[:, i] if an else J[0, i])
    o += s["tr"].astype("<f4").tobytes(); tr = []
    for ni, (n, node) in enumerate(m.nodes.items()):
        F = s["tracks"][n]; t0, R0, s0 = m.rest(n); t = np.array([f[0] for f in F]); q = np.array([f[1] for f in F]); sc = np.array([f[2] for f in F])
        for k in range(1, len(q)):
            if q[k] @ q[k - 1] < 0: q[k] *= -1
        if not node.optional and np.abs(t - t0).max() < 1e-5 and np.abs(np.abs(q @ quat(R0)) - 1).max() < 1e-6 and np.abs(sc - s0).max() < 1e-5: continue
        fl = (np.abs(t - t[0]).max() > 1e-5) | (np.abs(q - q[0]).max() > 1e-5) << 1 | (np.abs(sc - sc[0]).max() > 1e-5) << 2; b = struct.pack("<BB", ni, int(fl)); b += (t if fl & 1 else t[:1]).astype("<f4").tobytes(); b += q16(q if fl & 2 else q[0]); b += (sc if fl & 4 else sc[:1]).astype("<f4").tobytes(); tr.append(b)
    o += struct.pack("<B", len(tr)); return bytes(o + b"".join(tr))

def setup_clip(m, adj=None):
    """Machine only: every adjustable part moves in turn, so the user sees where to adjust."""
    ad = [a for a in m.adjusts if a["kind"] != "note"]; seg = 3.2; T = max(1, len(ad)) * seg; n = max(16, int(T / .16)); tr = {k: [] for k in m.nodes}
    for i in range(n):
        t = i / n * T
        for k, node in m.nodes.items():
            t0, R0, s0 = m.rest(k); q = t0.copy()
            for j, a in enumerate(ad):
                if a["node"] != k: continue
                u = np.clip((t - j * seg) / (seg * .86), 0, 1)
                if a["kind"] == "pin":
                    out = np.clip(min(u, 1 - u) / .2, 0, 1); dn = smooth(np.clip((u - .22) / .22, 0, 1)) - smooth(np.clip((u - .56) / .22, 0, 1)); q = q + a["R"] @ A(0, 0, .07 * smooth(out)) + A(0, -.034 * 4 * dn, 0)
                else: q = q + a["axis"] * a["dist"] * np.sin(u * 2 * np.pi)
            for f in getattr(node, "follow", ()):  # parts that ride on an adjustable part
                pass
            tr[k].append((q, quat(R0), A(1e-4, 1e-4, 1e-4) if node.optional else s0, R0))
    J = np.tile(IDLE[0], (n, 1, 1)); return dict(T=T, p=[0] * n, br=[2] * n, J=J, tr=np.tile(IDLE[1], (n, 1)), tracks=tr, n=n)
_R, _p, _ = RIG.solve(Pose()); IDLE = RIG.locals(_R, _p)

# ---------- checks
class Skin:
    def __init__(s, glb, step=9):
        b = open(glb, "rb").read(); n = struct.unpack("<I", b[12:16])[0]; g = json.loads(b[20:20 + n]); B = b[28 + n:]; P, Jn, Wt = [], [], []
        def acc(i):
            a = g["accessors"][i]; v = g["bufferViews"][a["bufferView"]]; dt = {5126: "<f4", 5121: "u1", 5123: "<u2"}[a["componentType"]]; c = {"VEC3": 3, "VEC4": 4}[a["type"]]; return np.frombuffer(B, dt, a["count"] * c, v.get("byteOffset", 0) + a.get("byteOffset", 0)).reshape(-1, c)
        for m in g["meshes"]:
            for p in m["primitives"]: a = p["attributes"]; P.append(acc(a["POSITION"])[::step]); Jn.append(acc(a["JOINTS_0"])[::step]); w = acc(a["WEIGHTS_0"])[::step].astype(float); Wt.append(w / w.sum(1)[:, None])
        s.P, s.J, s.W = np.vstack(P), np.vstack(Jn).astype(int), np.vstack(Wt)
    def verts(s, R, pos):
        out = np.zeros_like(s.P, float); Rj = np.array([R[n] for n in RIG.names]); pj = np.array([pos[n] for n in RIG.names]); p0 = np.array([RIG.p0[n] for n in RIG.names])
        for k in range(4): j = s.J[:, k]; out += s.W[:, k:k + 1] * (np.einsum("nij,nj->ni", Rj[j], s.P - p0[j]) + pj[j])
        return out
SKIN = Skin(os.environ["SPOTTER_WORK"] + "/avatar_base.glb")

def check(e, m, s, ground=True):
    """Automatic quality gate: reach, joint range, floor and body-through-machine."""
    w = []; mx = lambda k, f=max: f(d[k] for d in s["diag"] if k in d) if any(k in d for d in s["diag"]) else None
    for k, name, lim in (("reach_l", "left hand misses handle", .012), ("reach_r", "right hand misses handle", .012), ("reach_fl", "left foot misses", .015), ("reach_fr", "right foot misses", .015)):
        v = mx(k)
        if v and v > lim: w.append(f"{name} by {v * 100:.1f} cm")
    for k in ("elbow_l", "elbow_r"):
        if mx(k, min) < 23: w.append(f"{k} folds to {mx(k, min):.0f}")
    for k in ("knee_l", "knee_r"):
        if mx(k, min) < 24: w.append(f"{k} folds to {mx(k, min):.0f}")
    P0 = e["fn"](.5)[0]; flat = any(a and a.grip == "flat" for a in (P0.L, P0.R))
    for k in ("wrist_l", "wrist_r"):
        if mx(k) > (96 if flat else 78): w.append(f"{k} bends {mx(k):.0f}")
    for k in ("twist_l", "twist_r"):
        v = max(abs(d[k]) for d in s["diag"])
        if v > 138: w.append(f"{k} {v:.0f}")
    worst = {}
    for i in sorted({0, s["n"] // 4, int(np.argmax(s["p"])), 3 * s["n"] // 4}):
        R, pos, fr = s["world"][i]; V = SKIN.verts(R, pos); lo = V[:, 1].min()
        if ground and lo < -.032: j0 = int(np.argmin(V[:, 1])); worst["floor"] = max(worst.get("floor", (0, ""))[0], -lo), RIG.names[SKIN.J[j0][int(np.argmax(SKIN.W[j0]))]]
        for bi, (to, c, Rb, h, soft) in enumerate(m.boxes):
            t, _, sc, Rn = fr[to]
            if sc[0] < .01: continue
            q = ((V - t) @ Rn - c) @ Rb; d = (h - np.abs(q)).min(1); j = int(np.argmax(d)); lim = .065 if soft else .022
            if d[j] > lim: 
                b = RIG.names[SKIN.J[j][int(np.argmax(SKIN.W[j]))]]; key = f"{to}#{bi}"
                if d[j] > worst.get(key, (0,))[0]: worst[key] = (d[j], f"{b} at {np.round(t + Rn @ c, 2).tolist()}{' pad' if soft else ''}")
    for k, v in sorted(worst.items(), key=lambda x: -x[1][0])[:3]: w.append(f"{v[1]} in {k} {v[0] * 100:.1f} cm")
    return w

def bounds(s, m):
    lo, hi = np.full(3, 9.), np.full(3, -9.)
    for i in (0, s["n"] // 4, int(np.argmax(s["p"]))):
        R, pos, fr = s["world"][i]; P = np.array([pos[n] for n in RIG.names] + [pos["head"] + R["head"] @ A(0, .23, 0)]); lo = np.minimum(lo, P.min(0) - .06); hi = np.maximum(hi, P.max(0) + .06)
    return lo, hi

def floor(path, half=7., n=29):
    m = Machine("floor"); g = np.linspace(-half, half, n); X, Z = np.meshgrid(g, g, indexing="ij"); V = np.stack([X, 0 * X, Z], -1).reshape(-1, 3); I = []
    for i in range(n - 1):
        for j in range(n - 1): a, b, c, d = i * n + j, i * n + j + 1, (i + 1) * n + j + 1, (i + 1) * n + j; I += [a, b, c, a, c, d]
    m.nodes["base"].add("floor", V, np.tile(A(0, 1, 0), (len(V), 1)), I); m.save(path)

def main(only=None, out=None):
    out = out or os.environ["SPOTTER_WORK"] + "/kitout"; os.makedirs(out + "/machines", exist_ok=True); os.makedirs(out + "/clips", exist_ok=True); cat = dict(joints=RIG.names, equipment=[], exercises=[]); floor(out + "/floor.glb"); bad_n = 0; done = {}
    for e in EX.values():
        if only and not any(o in (e["id"], e["eq"]) for o in only): continue
        q = EQ[e["eq"]]
        if e["eq"] not in done:
            m = Machine(e["eq"]); q["build"](m); m.save(f"{out}/machines/{e['eq']}.glb"); done[e["eq"]] = m
            sc = setup_clip(m); open(f"{out}/clips/setup_{e['eq']}.bin", "wb").write(pack(sc, m)); P = np.vstack([np.vstack([v for g in n.geo.values() for v in g[0]]) @ np.diag(m.rest(k)[2]) @ m.rest(k)[1].T + m.rest(k)[0] for k, n in m.nodes.items() if n.geo and not n.optional] or [np.zeros((2, 3))])
            cat["equipment"].append(dict(id=q["id"], name=q["name"], group=q["group"], about=q["about"], setup=q["setup"], tags=q["tags"], solo=q["group"] not in ("Free weights", "Floor and warm-up"), nodes=list(m.nodes), adjusts=[dict(label=a["label"], pos=[round(float(x), 3) for x in a["pos"]]) for a in m.adjusts], lo=P.min(0).round(2).tolist(), hi=P.max(0).round(2).tolist()))
        m = done[e["eq"]]; s = sample(e, m); w = check(e, m, s); open(f"{out}/clips/{e['id']}.bin", "wb").write(pack(s, m)); sb = sample(e, m, e["bad"]); open(f"{out}/clips/{e['id']}_x.bin", "wb").write(pack(sb, m)); lo, hi = bounds(s, m)
        cat["exercises"].append({k: v for k, v in e.items() if k not in ("fn", "keys")} | dict(lo=lo.round(2).tolist(), hi=hi.round(2).tolist()))
        if w: bad_n += 1; print("!", e["id"], "|", "; ".join(w))
    json.dump(cat, open(out + "/catalog.json", "w"), separators=(",", ":")); print(len(cat["equipment"]), "equipment", len(cat["exercises"]), "exercises", bad_n, "with warnings"); return cat
