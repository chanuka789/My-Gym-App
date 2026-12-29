"""Hair as geometry: ribbons that grow from the skin."""
import numpy as np
unit = lambda v: v / (np.linalg.norm(v, axis=-1, keepdims=True) + 1e-12)

def scatter(V, F, dens, rng, n):
    """n random points on faces, weighted by area x density. Returns face, barycentric."""
    a, b, c = V[F[:, 0]], V[F[:, 1]], V[F[:, 2]]; w = np.linalg.norm(np.cross(b - a, c - a), axis=1) * dens[F].mean(1); f = rng.choice(len(F), n, p=w / w.sum()); r = rng.uniform(size=(n, 2)); k = r.sum(1) > 1; r[k] = 1 - r[k]; B = np.c_[1 - r.sum(1), r]; keep = (dens[F[f]] * B).sum(1) > rng.uniform(0, .6, n); return f[keep], B[keep]
def at(A_, F, f, B): return (A_[F[f]] * B[..., None]).sum(1)

class Hair:
    """Collects ribbons: position, normal, tangent (along the strand), uv, colour, root face + weights."""
    def __init__(s): s.P, s.N, s.T, s.U, s.C, s.I, s.f, s.B, s.n = [], [], [], [], [], [], [], [], 0
    def add(s, pts, nrm, width, f, B, var, ao, taper=.75, rng=None, twist=0.):
        """pts: (m, k, 3) lines, nrm: (m, 3) skin normal at the root, width: (m,) or number."""
        m, k = pts.shape[:2]; d = unit(np.gradient(pts, axis=1)); w = np.broadcast_to(np.asarray(width, float), (m,)); side = np.cross(d, nrm[:, None]); bad = np.linalg.norm(side, axis=2) < .15; side[bad] = np.cross(d[bad], [.3, .5, .8]); side = unit(side); an = rng.uniform(-1.3, 1.3, m)[:, None] + twist * np.linspace(0, 1, k)[None]; b = np.cross(d, side); side = unit(side * np.cos(an)[..., None] + b * np.sin(an)[..., None]); t = np.linspace(0, 1, k); half = w[:, None] / 2 * (1 - taper * t ** 1.6)
        L, R = pts - side * half[..., None], pts + side * half[..., None]; X = np.stack([L, R], 2).reshape(-1, 3); fn = np.cross(d, side); fn *= np.sign((fn * nrm[:, None]).sum(2, keepdims=True) + 1e-9); N = unit(nrm[:, None] * .75 + fn * .35 + (pts - pts[:, :1]) * 0); s.P.append(X); s.N.append(np.repeat(N.reshape(-1, 3), 2, 0)); s.T.append(np.repeat(d.reshape(-1, 3), 2, 0))
        s.U.append(np.stack([np.tile([0., 1.], m * k), np.repeat(np.tile(t, m), 2)], 1)); a = ao(np.tile(t, m).reshape(m, k)) if callable(ao) else np.broadcast_to(ao, (m, k)); s.C.append(np.repeat(np.stack([a.ravel(), np.repeat(var, k)], 1), 2, 0)); base = s.n + (np.arange(m)[:, None] * k + np.arange(k - 1)[None]) * 2; q = base.ravel(); s.I.append(np.stack([q, q + 1, q + 3, q, q + 3, q + 2], 1)); s.f.append(np.repeat(f, 2 * k)); s.B.append(np.repeat(B, 2 * k, 0)); s.n += m * k * 2
    def done(s): return [np.concatenate(x) for x in (s.P, s.N, s.T, s.U, s.C, s.I, s.f, s.B)]

def curl(root, nrm, length, radius, turns, rng, k=10, droop=0., lean=None, soft=.35):
    """Curly lock: a spiral that grows out of the skin and bends."""
    m = len(root); t = np.linspace(0, 1, k); d = unit(nrm + (lean if lean is not None else 0) + rng.normal(0, soft, (m, 3))); u = unit(np.cross(d, unit(rng.normal(size=(m, 3))))); v = np.cross(d, u); ph = rng.uniform(0, 2 * np.pi, m)[:, None] + 2 * np.pi * turns[:, None] * t[None]; r = radius[:, None] * np.clip(t[None] * 3, 0, 1); ax = d[:, None] * (length[:, None] * (t[None] - .10 * t[None] ** 2))[..., None]
    return root[:, None] + ax + u[:, None] * (np.cos(ph) * r - r * np.cos(ph[:, :1]))[..., None] + v[:, None] * (np.sin(ph) * r - r * np.sin(ph[:, :1]))[..., None] + np.array([0, 0, -1.])[None, None] * (droop * length[:, None] * t[None] ** 2)[..., None]
def straight(root, d, length, rng, k=3, bend=None, soft=.25):
    t = np.linspace(0, 1, k); m = len(root); e = unit(d + rng.normal(0, soft, (m, 3))); g = bend if bend is not None else rng.normal(0, .25, (m, 3)); return root[:, None] + (e[:, None] * t[None, :, None] + g[:, None] * (t[None, :, None] ** 2) * .5) * length[:, None, None]
