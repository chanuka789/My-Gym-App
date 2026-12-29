"""Pose solver. A pose is described by hips, spine, hands and feet; limbs are solved so hands and feet meet their targets."""
import json, os, struct
from dataclasses import dataclass, field, replace
import numpy as np
from .mesh import A, unit, rx, ry, rz, axis_angle, frame, quat

M = lambda v: np.array([-v[0], v[1], v[2]], float)  # mirror left <-> right

@dataclass
class Arm:
    at: object = None          # centre of the gripped handle (or palm contact when flat)
    thumb: object = None       # direction from little finger to thumb
    pole: object = (0, -1, -.2)  # where the elbow points
    u: object = None           # or give upper arm and forearm directions
    f: object = None
    k: object = None           # finger direction; default follows the forearm
    grip: str = "fist"         # fist, thick, flat, hook, relax
    wrist: object = None       # wrist position instead of handle centre
    def mirror(s): m = lambda v: None if v is None else M(v); return Arm(m(s.at), m(s.thumb), m(s.pole), m(s.u), m(s.f), m(s.k), s.grip, m(s.wrist))

@dataclass
class Leg:
    at: object = None          # point on the ground (or plate) under the ankle
    toe: object = (0.12, 0, 1)
    up: object = (0, 1, 0)
    pole: object = (0.12, 0, 1)
    heel: float = 0.           # degrees the heel is lifted, turning about the ball of the foot
    t: object = None           # or thigh and shin directions
    c: object = None
    ankle: object = None       # ankle position instead of ground point
    def mirror(s): m = lambda v: None if v is None else M(v); return Leg(m(s.at), m(s.toe), m(s.up), m(s.pole), s.heel, m(s.t), m(s.c), m(s.ankle))

@dataclass
class Pose:
    hip: object = (0, .93, 0)
    pitch: float = 0; yaw: float = 0; roll: float = 0; spin: float = 0   # whole pelvis; pitch + leans forward, spin turns about the body's own length
    flex: float = 0; side: float = 0; twist: float = 0      # spine; flex + rounds forward
    neck: float = 0; look: float = 0                        # head pitch and turn relative to the chest
    L: Arm = None; R: Arm = None; FL: Leg = None; FR: Leg = None
    shrug: float = 0; protract: float = 0
    def arms(s, a): s.L = a; s.R = a.mirror(); return s
    def legs(s, l): s.FL = l; s.FR = l.mirror(); return s

CURL = {"fist": ((62, 78, 45), (18, 40, 60)), "flat": ((-4, 4, 2), (4, 4, 4)), "hook": ((48, 60, 30), (10, 15, 20)), "relax": ((22, 26, 16), (8, 12, 14))}
MX = np.diag([-1., 1, 1]); _h = os.path.join(os.path.dirname(os.path.abspath(__file__)), "hands.json"); HANDS = json.load(open(_h)) if os.path.exists(_h) else {}
SOLE = .0845   # ankle joint height above the ground in the trainers

class Rig:
    def __init__(s, glb):
        b = open(glb, "rb").read(); n = struct.unpack("<I", b[12:16])[0]; g = json.loads(b[20:20 + n]); N = g["nodes"]; W = {}; par = {}
        def m4(d):
            m = np.eye(4); q = np.array(d.get("rotation", [0, 0, 0, 1])); x, y, z, w = q; m[:3, :3] = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)], [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)], [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]) @ np.diag(d.get("scale", [1, 1, 1])); m[:3, 3] = d.get("translation", [0, 0, 0]); return m
        def walk(i, P, p):
            W[i] = P @ m4(N[i]); par[i] = p
            for c in N[i].get("children", []): walk(c, W[i], i)
        for r in g["scenes"][0]["nodes"]: walk(r, np.eye(4), None)
        J = g["skins"][0]["joints"]; s.names = [N[j]["name"] for j in J]; idx = {j: i for i, j in enumerate(J)}; s.parent = [idx.get(par[j], -1) for j in J]; s.rest = [W[j] for j in J]; s.base = W[par[J[s.parent.index(-1)]]] if par[J[s.parent.index(-1)]] is not None else np.eye(4)
        s.i = {n: i for i, n in enumerate(s.names)}; s.p0 = {n: s.rest[i][:3, 3] for n, i in s.i.items()}; s.order = []; todo = list(range(len(J)))
        while todo:
            for i in list(todo):
                if s.parent[i] < 0 or s.parent[i] in s.order: s.order.append(i); todo.remove(i)
        p = s.p0; s.hc = (p["thigh_l"] + p["thigh_r"]) / 2; s.Lu = np.linalg.norm(p["lowerarm_l"] - p["upperarm_l"]); s.Lf = np.linalg.norm(p["hand_l"] - p["lowerarm_l"]); s.Lt = np.linalg.norm(p["calf_l"] - p["thigh_l"]); s.Lc = np.linalg.norm(p["foot_l"] - p["calf_l"])
        s.sh = p["upperarm_l"] - s.hc; s.hw = p["thigh_l"][0]; s.k0 = {}; s.n0 = {}; s.t0 = {}
        for a, sg in (("l", 1), ("r", -1)): k = unit(p["middle_01_" + a] - p["hand_" + a]); t = p["index_01_" + a] - p["pinky_01_" + a]; t = unit(t - t @ k * k); s.k0[a] = k; s.t0[a] = t; s.n0[a] = np.cross(k, t) * sg
        s.kd = np.linalg.norm(p["middle_01_l"] - p["hand_l"]); s.toe0 = {a: unit((p["ball_" + a] - p["foot_" + a]) * A(1, 0, 1)) for a in "lr"}
        s.fingers = [[f"{f}_0{j}" for j in (1, 2, 3)] for f in ("index", "middle", "ring", "pinky")]
    def child(s, n, R, pos): i = s.i[n]; pn = s.names[s.parent[i]]; return pos[pn] + R[pn] @ (s.p0[n] - s.p0[pn])
    def solve(s, P):
        """Returns world rotation (from rest) and position for every joint, plus diagnostics."""
        R, pos, diag = {}, {}, {}
        Rp = ry(P.yaw) @ rx(P.pitch) @ rz(P.roll) @ ry(P.spin); R["pelvis"] = Rp; pos["pelvis"] = np.array(P.hip, float) + Rp @ (s.p0["pelvis"] - s.hc); R["Root"] = np.eye(3); pos["Root"] = s.p0["Root"]
        for j, n in enumerate(("spine_01", "spine_02", "spine_03")): pos[n] = s.child(n, R, pos); w = (.25, .6, 1.)[j]; R[n] = Rp @ ry(P.twist * w) @ rx(P.flex * w) @ rz(P.side * w)
        pos["neck_01"] = s.child("neck_01", R, pos); R["neck_01"] = R["spine_03"] @ ry(P.look * .45) @ rx(P.neck * .5); pos["head"] = s.child("head", R, pos); R["head"] = R["spine_03"] @ ry(P.look) @ rx(P.neck)
        C = R["spine_03"]
        for a, sg, arm in (("l", 1, P.L), ("r", -1, P.R)):
            arm = arm or Arm(u=C @ A(sg * .16, -1, .02), f=C @ A(sg * .06, -1, .18), thumb=C @ A(0, 0, 1), grip="relax")
            cl, ua, la, ha = "clavicle_" + a, "upperarm_" + a, "lowerarm_" + a, "hand_" + a; pos[cl] = s.child(cl, R, pos); el = P.shrug * 14; pr = P.protract * 14
            for it in range(5):
                R[cl] = C @ rz(sg * el) @ ry(-sg * pr); pos[ua] = s.child(ua, R, pos); S = pos[ua]
                if arm.u is not None: u, f = unit(arm.u), unit(arm.f); E = S + u * s.Lu; Wr = E + f * s.Lf; h = np.cross(u, f); h = h if np.linalg.norm(h) > .05 else np.cross(np.array(arm.pole, float), u)
                else:
                    if it == 0: f = unit(np.array(arm.at if arm.at is not None else arm.wrist, float) - S)
                    k, n = s.hand_axes(arm, f, sg); Wr = np.array(arm.wrist, float) if arm.wrist is not None else np.array(arm.at, float) - s.grip_off(arm.grip, k, n); d = Wr - S; D = np.linalg.norm(d); mx = (s.Lu + s.Lf) * .998; diag["reach_" + a] = max(0, D - mx); diag["mv_" + a] = unit(d) * max(0, D - mx); D = min(D, mx); d = unit(d); Wr = S + d * D
                    ca = (s.Lu ** 2 + D ** 2 - s.Lf ** 2) / (2 * s.Lu * D); ca = np.clip(ca, -1, 1); po = np.array(arm.pole, float); po = unit(po - po @ d * d); E = S + d * (s.Lu * ca) + po * (s.Lu * np.sqrt(1 - ca * ca)); u, f = unit(E - S), unit(Wr - E); h = np.cross(po, d)
                up = u @ (C @ A(0, 1, 0)); fw = u @ (C @ A(0, 0, 1)); el = P.shrug * 14 + 22 * max(0, up + .15); pr = P.protract * 14 + 12 * max(0, fw) - 8 * max(0, -fw)
            k, n = s.hand_axes(arm, f, sg); u0, f0 = unit(s.p0[la] - s.p0[ua]), unit(s.p0[ha] - s.p0[la]); h0 = np.cross(u0, f0)
            R[ha] = frame(k, n) @ frame(s.k0[a], s.n0[a]).T; Rb = frame(f, h) @ frame(f0, h0).T; v = unit(s.n0[a] - s.n0[a] @ f0 * f0); w1 = Rb @ v; w2 = R[ha] @ v; w2 = unit(w2 - w2 @ f * f); tau = np.degrees(np.arctan2(np.cross(w1, w2) @ f, w1 @ w2))
            R[ua] = axis_angle(u, tau * .12) @ frame(u, h) @ frame(u0, h0).T; R[la] = axis_angle(f, tau * .62) @ Rb; pos[la] = s.child(la, R, pos); pos[ha] = s.child(ha, R, pos)
            diag["elbow_" + a] = 180 - np.degrees(np.arccos(np.clip(u @ f, -1, 1))); diag["twist_" + a] = tau; diag["wrist_" + a] = np.degrees(np.arccos(np.clip(k @ f, -1, 1)))
            G = HANDS.get({"fist": "fist", "thick": "thick"}.get(arm.grip))
            if G:   # fingers that really close around the handle, see hands.py
                for F, g in [(["thumb_01", "thumb_02", "thumb_03"], G["R"]["thumb"])] + [(F, G["R"][F[0].split("_")[0]]) for F in s.fingers]:
                    for nme, m_ in zip(F, g): q = nme + "_" + a; m_ = np.array(m_); R[q] = R[ha] @ (m_ if sg > 0 else MX @ m_ @ MX); pos[q] = s.child(q, R, pos)
                pos["grip_" + a] = pos[ha] + s.grip_off(arm.grip, k, n); R["grip_" + a] = np.stack([s_(k), s_(np.cross(n, k) if sg > 0 else np.cross(k, n)), s_(n)], 1); continue
            fc, tc = CURL[arm.grip]; ax = np.cross(k, n)
            for F in s.fingers:
                tot = 0
                for nme, d_ in zip(F, fc): tot += d_; q = nme + "_" + a; R[q] = axis_angle(ax, tot) @ R[ha]; pos[q] = s.child(q, R, pos)
            for j, d_ in enumerate(tc): q = f"thumb_0{j + 1}_{a}"; R[q] = axis_angle(ax, d_) @ R[ha]; pos[q] = s.child(q, R, pos)
            pos["grip_" + a] = pos[ha] + s.grip_off(arm.grip, k, n); R["grip_" + a] = np.stack([s_(k), s_(np.cross(n, k) if sg > 0 else np.cross(k, n)), s_(n)], 1)
        for a, sg, leg in (("l", 1, P.FL), ("r", -1, P.FR)):
            leg = leg or Leg(at=(sg * .15, 0, 0), toe=(sg * .15, 0, 1), pole=(sg * .15, 0, 1)); th, ca_, fo, ba = "thigh_" + a, "calf_" + a, "foot_" + a, "ball_" + a; pos[th] = s.child(th, R, pos); H = pos[th]
            up = unit(leg.up); toe = np.array(leg.toe, float); toe = unit(toe - toe @ up * up); Rf = frame(toe, up) @ frame(s.toe0[a], A(0, 1, 0)).T; lat = np.cross(up, toe); Rh = axis_angle(lat, leg.heel) @ Rf
            if leg.t is not None: t, c = unit(leg.t), unit(leg.c); K = H + t * s.Lt; An = K + c * s.Lc; h = np.cross(t, c); po = np.array(leg.pole, float); h = h if np.linalg.norm(h) > .05 else np.cross(po, t)
            else:
                if leg.ankle is not None: An = np.array(leg.ankle, float)
                else:
                    An = np.array(leg.at, float) + up * SOLE
                    if leg.heel: bl = Rf @ (s.p0[ba] - s.p0[fo]); An = An + bl - Rh @ (s.p0[ba] - s.p0[fo])
                d = An - H; D = np.linalg.norm(d); mx = (s.Lt + s.Lc) * .999; diag["reach_f" + a] = max(0, D - mx); D = min(D, mx); d = unit(d); An = H + d * D; c1 = np.clip((s.Lt ** 2 + D ** 2 - s.Lc ** 2) / (2 * s.Lt * D), -1, 1); po = np.array(leg.pole, float); po = unit(po - po @ d * d); K = H + d * (s.Lt * c1) + po * (s.Lt * np.sqrt(1 - c1 * c1)); t, c = unit(K - H), unit(An - K); h = np.cross(po, d)
            t0, c0 = unit(s.p0[ca_] - s.p0[th]), unit(s.p0[fo] - s.p0[ca_]); h0 = np.cross(A(0, 0, 1), t0); h1 = h
            R[th] = frame(t, h1) @ frame(t0, h0).T; R[ca_] = frame(c, h1) @ frame(c0, h0).T; pos[ca_] = s.child(ca_, R, pos); pos[fo] = s.child(fo, R, pos); R[fo] = Rh; pos[ba] = s.child(ba, R, pos); R[ba] = Rf if leg.heel else Rh
            diag["knee_" + a] = 180 - np.degrees(np.arccos(np.clip(t @ c, -1, 1))); diag["ankle_" + a] = np.degrees(np.arccos(np.clip(-c @ (Rh @ s.toe0[a]), -1, 1)))
        return R, pos, diag
    def hand_axes(s, arm, f, sg):
        k = unit(arm.k) if arm.k is not None else f; t = unit(arm.thumb if arm.thumb is not None else (0, 0, 1))
        if arm.k is None: k = unit(k - k @ t * t) if abs(k @ t) < .97 else unit(np.cross(t, A(1, 0, 0)))
        else: t = unit(t - t @ k * k)
        return k, np.cross(k, t) * sg
    def grip_off(s, g, k, n):
        if g in HANDS: return k * s.kd * HANDS[g]["k"] + n * HANDS[g]["n"]
        return k * s.kd * .92 + n * .030 if g in ("fist", "hook") else k * s.kd * .75 + n * .026
    def locals(s, R, pos):
        """Local rotation quaternion for every joint and local translation of the pelvis."""
        W = {}; Q = np.zeros((len(s.names), 4)); tr = None
        for i in s.order:
            n = s.names[i]; Rw = R[n] @ s.rest[i][:3, :3]; Rw = Rw / np.linalg.norm(Rw, axis=0); m = np.eye(4); m[:3, :3] = Rw; m[:3, 3] = pos[n]; W[i] = m; p = s.parent[i]; Pm = W[p] if p >= 0 else s.base; Lm = np.linalg.inv(Pm) @ m; Q[i] = quat(Lm[:3, :3])
            if n == "pelvis": tr = Lm[:3, 3]
        return Q, tr
s_ = unit
