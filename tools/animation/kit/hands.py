"""How a hand closes around a handle. Every finger closes joint by joint until it touches the handle; the thumb comes round from the other side.
Run as a script to calculate hands.json again:  python -m kit.hands <avatar.glb>"""
import json, os, sys
import numpy as np
from .mesh import A, unit, axis_angle
HERE = os.path.dirname(os.path.abspath(__file__)); FN = ("index", "middle", "ring", "pinky")
RF = {"thumb": (.0135, .0115, .0100), "index": (.0100, .0092, .0078), "middle": (.0102, .0094, .0078), "ring": (.0098, .0088, .0074), "pinky": (.0086, .0076, .0066)}; TIP = {"thumb": .027, "index": .025, "middle": .0255, "ring": .026, "pinky": .020}
rv = lambda v: (np.eye(3) if np.linalg.norm(v) < 1e-9 else axis_angle(unit(v), np.degrees(np.linalg.norm(v))))
def seg2(c, a, b): d = b - a; t = np.clip((c - a) @ d / (d @ d + 1e-12), 0, 1); return np.linalg.norm(c - a - d * t)
def segseg(p1, q1, p2, q2, n=7):
    s = np.linspace(0, 1, n); X = p1 + (q1 - p1) * s[:, None]; Y = p2 + (q2 - p2) * s[:, None]; return np.sqrt(((X[:, None] - Y[None]) ** 2).sum(-1)).min()
class Hand:
    """Left hand in its own axes: k = along the fingers, n = out of the palm, t = towards the thumb."""
    def __init__(s, rig):
        s.F = np.stack([rig.k0["l"], rig.n0["l"], rig.t0["l"]]); h = rig.p0["hand_l"]; s.kd = rig.kd; s.J = {f: [s.F @ (rig.p0[f"{f}_0{j}_l"] - h) for j in (1, 2, 3)] for f in FN + ("thumb",)}
        for f, J in s.J.items(): J.append(J[2] + unit(J[2] - J[1]) * TIP[f])
        s.pt = {}
    def chain(s, f, R):
        J = s.J[f]; P = [J[0]]
        for j in range(3): P.append(P[-1] + R[j] @ (J[j + 1] - J[j]))
        return P
    def fingers(s, c, r, press=.0022):
        """c = centre of the handle in (k, n). Each joint turns until its bone touches the handle."""
        ax = A(0, 0, 1); out = {}; lim = (88, 105, 78)   # turning k towards n is a turn about t = k x n
        for f in FN:
            a = [0., 0., 0.]
            for j in range(3):
                lo = -24 if j == 0 else 0; best = lo
                for d in np.arange(lo, lim[j] + .1, 1.):
                    b = list(a); b[j] = d; R = [axis_angle(ax, sum(b[:q + 1])) for q in range(3)]; P = s.chain(f, R); gap = seg2(c, P[j][:2], P[j + 1][:2]) - r - RF[f][j] + press; tipn = P[j + 1][1] if P[j + 1][0] < .085 else 9
                    if (gap < 0 and d > lo) or tipn < .021: break
                    best = d
                a[j] = best
            R = [axis_angle(ax, sum(a[:q + 1])) for q in range(3)]; out[f] = R; s.pt[f] = s.chain(f, R); s.a = a; print(f, [float(v) for v in a])
        return out
    def thumb(s, c, r, over=True):
        from scipy.optimize import minimize
        J = s.J["thumb"]; d0 = unit(J[2] - J[1]); fx = unit(np.cross(d0, A(.35, 0, -1))); rt = RF["thumb"]; C = A(c[0], c[1], 0); T = A(0, 0, 1)
        def rots(x): R1 = rv(x[:3]); R2 = R1 @ axis_angle(fx, x[3]); return [R1, R2, R2 @ axis_angle(fx, x[4])]
        def cost(x):
            R = rots(x); P = s.chain("thumb", R); e = 0
            for j in (0, 1, 2):
                g = seg2(c, P[j][:2], P[j + 1][:2]) - r - rt[j] + .0015; e += 60 * min(0, g * 100) ** 2 + (0 if j == 0 else (1.2, 2.)[j - 1] * (g * 100) ** 2 * (.0 if over else 1))
                for f in FN[:3]:
                    for q in (0, 1, 2): h = segseg(P[j], P[j + 1], s.pt[f][q], s.pt[f][q + 1]) - rt[j] - RF[f][q] + .0015; e += 40 * min(0, h * 100) ** 2
            if over:   # the ball of the thumb rests on the ends of the first two fingers
                g = min(segseg(P[2], P[3], s.pt[f][2], s.pt[f][3]) - rt[2] - RF[f][2] for f in ("index", "middle")); e += 6 * (g * 100) ** 2; m = (s.pt["index"][3] + s.pt["middle"][3]) / 2; e += .5 * ((P[3][2] - m[2]) * 100) ** 2 + .25 * ((P[3][0] - m[0]) * 100) ** 2
            else: e += .6 * ((P[3][0] - c[0] - .012) * 100) ** 2 + .3 * ((P[3][2] - .045) * 100) ** 2
            e += 30 * (min(0, P[3][1] - c[1] - r * .5) * 100) ** 2; e += .9 * (np.linalg.norm(x[:3]) / .8) ** 4 + .5 * (min(0, x[3] + 5) / 10) ** 2 + (max(0, x[3] - 45) / 8) ** 2 + (min(0, x[4]) / 8) ** 2 + (max(0, x[4] - 60) / 8) ** 2; return e
        best = None; rng = np.random.default_rng(3)
        for q in range(26):
            x0 = np.r_[rng.normal(0, .35, 3), rng.uniform(5, 35), rng.uniform(5, 40)]; o = minimize(cost, x0, method="Nelder-Mead", options=dict(maxiter=2600, xatol=1e-4, fatol=1e-6))
            if best is None or o.fun < best.fun: best = o
        R = rots(best.x); s.pt["thumb"] = s.chain("thumb", R); print("thumb cost", round(best.fun, 3), "base", np.degrees(best.x[:3]).round(0), "bend", best.x[3:].round(0), "tip", (s.pt["thumb"][3] * 1000).round(0), "index tip", (s.pt["index"][3] * 1000).round(0)); return R
if __name__ == "__main__":
    from .rig import Rig
    rig = Rig(sys.argv[1]); out = {}
    for name, r, over in (("fist", .0152, False), ("thick", .0230, False)):
        H = Hand(rig); c = A(.88 * H.kd, .0152 + r)[:2] if False else np.array([.88 * H.kd, .0152 + r]); F = H.fingers(c, r); th = H.thumb(c, r, over); G = {}
        for f in FN: G[f] = [np.round(H.F.T @ q @ H.F, 5).tolist() for q in F[f]]
        G["thumb"] = [np.round(H.F.T @ q @ H.F, 5).tolist() for q in th]; out[name] = dict(k=.88, n=round(.0152 + r, 4), R=G)
    json.dump(out, open(HERE + "/hands.json", "w"), separators=(",", ":"))
