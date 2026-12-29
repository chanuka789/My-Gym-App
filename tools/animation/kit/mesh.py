"""Small mesh builder for gym equipment. Space: x = character's left, y = up, z = forward. Units are metres."""
import json, struct
import numpy as np

A = lambda *v: np.array(v, float)
def unit(v): v = np.asarray(v, float); n = np.linalg.norm(v); return v / n if n > 1e-9 else v
def rx(d): c, s = np.cos(np.radians(d)), np.sin(np.radians(d)); return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])   # + leans up toward forward
def ry(d): c, s = np.cos(np.radians(d)), np.sin(np.radians(d)); return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
def rz(d): c, s = np.cos(np.radians(d)), np.sin(np.radians(d)); return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])
def axis_angle(a, d):
    a = unit(a); t = np.radians(d); K = np.array([[0, -a[2], a[1]], [a[2], 0, -a[0]], [-a[1], a[0], 0]]); return np.eye(3) + np.sin(t) * K + (1 - np.cos(t)) * K @ K
def frame(u, h): u = unit(u); h = np.asarray(h, float); h = unit(h - h @ u * u); return np.stack([u, h, np.cross(u, h)], 1)
def look(d, up=(0, 1, 0)):
    """Rotation whose y axis points along d."""
    d = unit(d); up = np.asarray(up, float)
    if abs(d @ unit(up)) > .98: up = A(0, 0, 1) if abs(d[2]) < .9 else A(1, 0, 0)
    x = unit(np.cross(d, up)); return np.stack([x, d, np.cross(x, d)], 1)
def quat(R):
    m = R; t = np.trace(m)
    if t > 0: s = np.sqrt(t + 1) * 2; q = A((m[2, 1] - m[1, 2]) / s, (m[0, 2] - m[2, 0]) / s, (m[1, 0] - m[0, 1]) / s, .25 * s)
    else:
        i = int(np.argmax(np.diag(m))); j, k = (i + 1) % 3, (i + 2) % 3; s = np.sqrt(max(1e-12, 1 + m[i, i] - m[j, j] - m[k, k])) * 2; q = np.zeros(4)
        q[i] = .25 * s; q[3] = (m[k, j] - m[j, k]) / s; q[j] = (m[j, i] + m[i, j]) / s; q[k] = (m[k, i] + m[i, k]) / s
    return q / np.linalg.norm(q)

MATS = {  # preview colour (linear), metallic, roughness. The app uses its own scanned materials with the same names (tools/look/look.json).
    "frame": ((.27, .29, .32), .35, .42), "dark": ((.045, .047, .052), .2, .5), "pad": ((.42, .014, .018), 0, .5), "piping": ((.10, .008, .010), 0, .5), "black": ((.016, .016, .018), 0, .6), "steel": ((.62, .63, .65), .9, .2),
    "knurl": ((.60, .61, .63), .9, .35), "yellow": ((.95, .60, .02), 0, .45), "rubber": ((.022, .022, .024), 0, .85), "white": ((.80, .80, .82), 0, .5), "screen": ((.02, .02, .025), 0, .3), "belt": ((.03, .03, .033), 0, .75), "wood": ((.36, .19, .08), 0, .55),
    "blue": ((.05, .16, .42), 0, .5), "mat": ((.05, .052, .06), 0, .9), "plate": ((.03, .031, .034), .1, .55), "platetext": ((.05, .05, .055), .1, .55), "cap": ((.012, .012, .013), 0, .5), "bolt": ((.35, .36, .38), .9, .35), "cable": ((.015, .015, .016), 0, .35), "label": ((.7, .7, .7), 0, .5), "saddle": ((.014, .014, .015), 0, .45),
}
UVS = 4.          # texture coordinates are stored in units of 4 metres
LOD = [0]         # 1 = simple version for the background of the gym room

def _grid(idx, nu, nv, off, flip=False):
    for i in range(nu - 1):
        for j in range(nv - 1):
            a, b, c, d = off + i * nv + j, off + i * nv + j + 1, off + (i + 1) * nv + j + 1, off + (i + 1) * nv + j
            idx += [a, c, b, a, d, c] if flip else [a, b, c, a, c, d]
def _tan(N, Tu, Tv):
    """Tangent with sign. Tu, Tv: directions in which u and v grow (v grows downwards in the picture)."""
    Tu = np.broadcast_to(Tu, N.shape); Tv = np.broadcast_to(Tv, N.shape); t = Tu - (Tu * N).sum(1)[:, None] * N; t /= np.linalg.norm(t, axis=1)[:, None] + 1e-9; w = np.sign((np.cross(N, t) * -Tv).sum(1)); return np.c_[t, np.where(w == 0, 1, w)]
def _axis_uv(V, N):
    """Box projection in metres for shapes without their own mapping."""
    a = np.abs(N).argmax(1); U = np.zeros((len(V), 2)); Tu = np.zeros_like(V); Tv = np.zeros_like(V)
    for ax, (u, v) in enumerate(((2, 1), (0, 2), (0, 1))): k = a == ax; U[k] = V[k][:, [u, v]] * [1, -1]; Tu[k, u] = 1; Tv[k, v] = -1
    return U, _tan(N, Tu, Tv)
def _fill(a, b, step):
    if LOD[0]: step *= 3.5
    n = max(1, int(np.ceil((b - a) / step))); return np.linspace(a, b, n + 1)

class Node:
    def __init__(s, name, parent=None, pos=(0, 0, 0), R=None, optional=False): s.name, s.parent, s.pos, s.R, s.optional, s.geo = name, parent, np.array(pos, float), np.eye(3) if R is None else R, optional, {}
    def add(s, mat, V, N, I, U=None, T=None):
        V, N = np.asarray(V, float), np.asarray(N, float)
        if U is None: U, T = _axis_uv(V, N)
        g = s.geo.setdefault(mat, [[], [], [], 0, [], []]); g[0].append(V); g[1].append(N); g[2].append(np.asarray(I) + g[3]); g[3] += len(V); g[4].append(np.asarray(U, float)); g[5].append(np.asarray(T, float))

class Machine:
    """Named nodes with geometry. Moving parts are separate nodes, so a clip can drive them."""
    def __init__(s, id): s.id = id; s.nodes = {"base": Node("base")}; s.adjusts = []; s.boxes = []; s.info = {}
    def node(s, name, pos=(0, 0, 0), R=None, optional=False): s.nodes[name] = Node(name, None, pos, R, optional); return name
    # --- primitives. All coordinates are given in the space of the node they are attached to.
    def box(s, c, size, mat="frame", r=.012, R=None, to="base", soft=False, solid=True):
        h = np.array(size, float) / 2; r = min(r, h.min() * .98); R = np.eye(3) if R is None else R; c = np.array(c, float)
        if solid: s.boxes.append((to, c, R, h, mat == "pad" or soft))
        if mat == "pad" or (soft and h.min() > .015): s._pad(c, h, "saddle" if mat == "black" else mat, r, R, to); return
        if mat == "screen": s._screen(c, h, r, R, to); return
        n = (2 if r <= .02 else 3) if LOD[0] else 5 if r > .02 else 4 if r > .006 else 3; V, N, I, U, T = [], [], [], [], []; t = np.linspace(0, 1, n); off = 0
        for ax in range(3):
            u, v = (ax + 1) % 3, (ax + 2) % 3; inn = lambda k: _fill(-h[k] + r, h[k] - r, .14)[1:-1]; gu = np.r_[-h[u] + r * t, inn(u), h[u] - r * t[::-1]]; gv = np.r_[-h[v] + r * t, inn(v), h[v] - r * t[::-1]]
            for sg in (1, -1):
                P = np.zeros((len(gu), len(gv), 3)); P[..., ax] = sg * h[ax]; P[..., u] = gu[:, None]; P[..., v] = gv[None]
                P = P.reshape(-1, 3); q = np.clip(P, -(h - r), h - r); m = P - q; m /= np.linalg.norm(m, axis=1)[:, None] + 1e-9; X = q + r * m; long = v if h[v] >= h[u] else u; short = u if long == v else v; eu, ev = np.eye(3)[short], np.eye(3)[long]
                V.append(X); N.append(m); U.append(np.c_[P[:, short], P[:, long]] + (ax * .37, sg * .21)); T.append(_tan(m, eu, ev)); _grid(I, len(gu), len(gv), off, sg > 0); off += len(P)
        V, N, U, T = np.vstack(V) @ R.T + c, np.vstack(N) @ R.T, np.vstack(U), np.vstack(T); T[:, :3] = T[:, :3] @ R.T; s.nodes[to].add(mat, V, N, I, U, T)
    def _screen(s, c, h, r, R, to):
        """Console display: glass in a black housing. The picture faces the user."""
        s.box(c, h * 2, "cap", r, R, to, solid=False); ax = int(np.argmin(h)); u, v = [(2, 1), (0, 2), (0, 1)][ax]; k = np.array([[-1, -1], [1, -1], [1, 1], [-1, 1]], float) * .90
        for sg in (1, -1):
            P = np.zeros((4, 3)); P[:, ax] = sg * (h[ax] + .0006); P[:, u] = k[:, 0] * h[u]; P[:, v] = k[:, 1] * h[v]; N = np.tile(np.eye(3)[ax] * sg, (4, 1)); right = -1 if (sg < 0 or ax == 1) else 1; U = np.c_[.5 + .5 * right * k[:, 0] / .9, .5 - .5 * k[:, 1] / .9] * UVS
            I = [0, 1, 2, 0, 2, 3] if np.cross(P[1] - P[0], P[2] - P[0]) @ N[0] > 0 else [0, 2, 1, 0, 3, 2]; T = _tan(N, np.eye(3)[u] * right, -np.eye(3)[v]); T[:, :3] = T[:, :3] @ R.T; s.nodes[to].add("screen", P @ R.T + c, N @ R.T, I, U, T)
    def _pad(s, c, h, mat, r, R, to):
        """Upholstered cushion: soft bulge, rounded edge, sewn piping."""
        ax = int(np.argmin(h)); u, v = (ax + 1) % 3, (ax + 2) % 3; r = min(max(r, h[ax] * .62), h.min() * .98); t = np.linspace(0, 1, 3 if LOD[0] else 6); V, N, I, U, T = [], [], [], [], []; off = 0; b = min(.007, h[ax] * .22)
        for a_ in range(3):
            p, q_ = (a_ + 1) % 3, (a_ + 2) % 3; st = .035 if a_ == ax else .07; g = lambda k: np.r_[-h[k] + r * t, _fill(-h[k] + r, h[k] - r, st)[1:-1], h[k] - r * t[::-1]]; gu, gv = g(p), g(q_)
            for sg in (1, -1):
                P = np.zeros((len(gu), len(gv), 3)); P[..., a_] = sg * h[a_]; P[..., p] = gu[:, None]; P[..., q_] = gv[None]; P = P.reshape(-1, 3); q = np.clip(P, -(h - r), h - r); m = P - q; m /= np.linalg.norm(m, axis=1)[:, None] + 1e-9; X = q + r * m
                if a_ == ax:
                    x, y = X[:, u] / h[u], X[:, v] / h[v]; f = np.clip(1 - x ** 4, 0, 1) * np.clip(1 - y ** 4, 0, 1); X[:, ax] += sg * b * f; e = 1e-3; fx = -4 * x ** 3 / h[u] * np.clip(1 - y ** 4, 0, 1); fy = -4 * y ** 3 / h[v] * np.clip(1 - x ** 4, 0, 1); flat = np.abs(m[:, ax]) > .999; m = m.copy(); m[:, u] -= b * fx * np.abs(m[:, ax]); m[:, v] -= b * fy * np.abs(m[:, ax]); m /= np.linalg.norm(m, axis=1)[:, None]
                V.append(X); N.append(m); U.append(np.c_[P[:, p], P[:, q_]] + (a_ * .31, sg * .17)); T.append(_tan(m, np.eye(3)[p], np.eye(3)[q_])); _grid(I, len(gu), len(gv), off, sg > 0); off += len(P)
        V, N, U, T = np.vstack(V) @ R.T + c, np.vstack(N) @ R.T, np.vstack(U), np.vstack(T); T[:, :3] = T[:, :3] @ R.T; s.nodes[to].add(mat, V, N, I, U, T)
        if min(h[u], h[v]) < .05 or LOD[0]: return
        k = r * (1 - np.sqrt(.5)) * .82; a, d = h[u] - k, h[v] - k; rc = min(r * .9, a * .5, d * .5); path = []
        for cx, cy, a0 in ((a - rc, d - rc, 0), (-a + rc, d - rc, 90), (-a + rc, -d + rc, 180), (a - rc, -d + rc, 270)):
            for w in np.radians(np.linspace(a0, a0 + 90, 5)): P = np.zeros(3); P[u] = cx + rc * np.cos(w); P[v] = cy + rc * np.sin(w); path.append(P)
        for sg in (1, -1): s.tube([R @ (P + np.eye(3)[ax] * sg * (h[ax] - k)) + c for P in path], .0026, "piping" if mat == "pad" else "cap", to, 6, True)
    def bolt(s, c, axis, to="base", r=.0085):
        if LOD[0]: return
        axis = unit(axis); c = np.array(c, float); s.lathe([(0, .0018), (r * 1.55, .0018), (r * 1.7, .0008), (r * 1.7, -.002)], c, -axis, "bolt", to, 16); s._prism(c + axis * .0015, axis, r, .0062, 6, "bolt", to, .0012)
    def _prism(s, c, axis, r, h, n, mat, to, bev, spin=0., uvn=None):
        """n-sided block with flat faces and a chamfer. r = distance from the centre to a side."""
        R = look(axis); c = np.array(c, float); ro = r / np.cos(np.pi / n); an = 2 * np.pi * (np.arange(n + 1) + .5) / n + spin; V, N, I, U, T = [], [], [], [], []; off = 0
        def ring(rad, y): return np.stack([rad * np.cos(an), np.full(n + 1, y), rad * np.sin(an)], 1)
        prof = [(ro - bev, 0), (ro, bev), (ro, h - bev), (ro - bev, h)]
        for (r0, y0), (r1, y1) in zip(prof, prof[1:]):
            A0, A1 = ring(r0, y0), ring(r1, y1)
            for i in range(n):
                q = np.array([A0[i], A0[i + 1], A1[i + 1], A1[i]]); nn = np.cross(q[2] - q[0], q[1] - q[0]); nn /= np.linalg.norm(nn) + 1e-12; mid = q.mean(0) - [0, h / 2, 0]
                if nn @ (mid * [1, 0, 1]) < 0: nn = -nn
                tu = unit(q[1] - q[0]); V.append(q); N.append(np.tile(nn, (4, 1))); U.append(np.c_[(q - q[0]) @ tu + i * .03, -q[:, 1]]); T.append(_tan(N[-1], tu, A(0, -1, 0))); I += [off, off + 2, off + 1, off, off + 3, off + 2] if np.cross(q[2] - q[0], q[1] - q[0]) @ nn > 0 else [off, off + 1, off + 2, off, off + 2, off + 3]; off += 4
        for y, sg in ((0, -1), (h, 1)):
            q = ring(ro - bev, y)[:n]; q = np.vstack([[0, y, 0], q]); V.append(q); N.append(np.tile([0., sg, 0], (n + 1, 1))); U.append(q[:, [0, 2]] * [1, -1] if uvn is None else np.c_[.5 + q[:, 0] * sg / (2 * r) , .5 - q[:, 2] / (2 * r)] * UVS); T.append(_tan(N[-1], A(1 if uvn is None else sg, 0, 0), A(0, 0, -1)))
            for i in range(n): a, b = off + 1 + i, off + 1 + (i + 1) % n; I += [off, b, a] if sg > 0 else [off, a, b]
            off += n + 1
        V, N, U, T = np.vstack(V) @ R.T + c, np.vstack(N) @ R.T, np.vstack(U), np.vstack(T); T[:, :3] = T[:, :3] @ R.T; s.nodes[to].add(mat, V, N, I, U, T)
    def beam(s, a, b, w=.06, d=None, mat="frame", to="base", r=.010, up=(0, 0, 1), trim=True):
        a, b = np.array(a, float), np.array(b, float); d = d or w; L = np.linalg.norm(b - a); R = look(b - a, up); s.box((a + b) / 2, (w, L, d), mat, r, R, to)
        if LOD[0] or not trim or mat not in ("frame", "dark") or min(w, d) < .038 or L < .16: return
        for p, sg in ((a, -1), (b, 1)):
            s.box(p + R @ A(0, sg * .002, 0), (w * .985, .008, d * .985), "cap", .0035, R, to, solid=False)
            if L > .34:
                for x in (-1, 1): s.bolt(p + R @ A(x * w / 2, -sg * .042, 0), R @ A(x, 0, 0), to)
    def tube(s, pts, r=.016, mat="frame", to="base", seg=None, closed=False, bend=0, cap=True):
        P = [np.array(p, float) for p in pts]; seg = (8 if r > .012 else 5) if LOD[0] else seg or (18 if r > .02 else 14 if r > .012 else 10)
        if bend and len(P) > 2:
            Q = [P[0]]
            for i in range(1, len(P) - 1):
                a, b, c = P[i - 1], P[i], P[i + 1]; k = min(bend, np.linalg.norm(a - b) * .48, np.linalg.norm(c - b) * .48); p0, p1 = b + unit(a - b) * k, b + unit(c - b) * k
                Q += [(1 - t) ** 2 * p0 + 2 * t * (1 - t) * b + t * t * p1 for t in np.linspace(0, 1, 4 if LOD[0] else 9)]
            P = Q + [P[-1]]
        if not closed:   # extra rings on long straight parts, for the corner shade
            Q = [P[0]]
            for a, b in zip(P, P[1:]): Q += [a + (b - a) * t for t in _fill(0, 1, max(.02, .16 / max(1e-6, np.linalg.norm(b - a))))[1:]]
            P = Q
        n = len(P); T_ = [unit((P[(i + 1) % n] - P[i - 1]) if closed else (P[min(i + 1, n - 1)] - P[max(i - 1, 0)])) for i in range(n)]; u = look(T_[0])[:, 0]; V, N, I, U, T = [], [], [], [], []; an = np.linspace(0, 2 * np.pi, seg + 1); L = 0
        for i, (p, t) in enumerate(zip(P, T_)):
            u = unit(u - u @ t * t); w = np.cross(t, u); m = np.cos(an)[:, None] * u + np.sin(an)[:, None] * w; V.append(p + r * m); N.append(m); L += np.linalg.norm(p - P[i - 1]) if i else 0; U.append(np.c_[an * r, np.full(seg + 1, L)]); T.append(_tan(m, -np.sin(an)[:, None] * u + np.cos(an)[:, None] * w, t))
        if closed: V.append(V[0]); N.append(N[0]); U.append(U[0] + [0, L + np.linalg.norm(P[0] - P[-1])]); T.append(T[0])
        _grid(I, len(V), seg + 1, 0); s.nodes[to].add(mat, np.vstack(V), np.vstack(N), I, np.vstack(U), np.vstack(T))
        if cap and not closed and not LOD[0]:
            cm = "cap" if mat in ("frame", "dark") else mat
            for p, t in ((P[0], -T_[0]), (P[-1], T_[-1])): s.lathe([(r * .995, -.002), (r * .97, .0022), (r * .75, .0042), (0, .0052)], p, t, cm, to, seg)
    def lathe(s, prof, c, axis=(0, 1, 0), mat="steel", to="base", seg=None, uvn=None):
        """prof: list of (radius, height). Sharp corners are kept by splitting. uvn: picture cell (x, y, size, radius) for flat faces."""
        rm = max(r for r, _ in prof); seg = (20 if rm > .12 else 12 if rm > .04 else 7) if LOD[0] else seg or (40 if rm > .12 else 28 if rm > .04 else 18); R = look(axis); an = np.linspace(0, 2 * np.pi, seg + 1); V, N, I, U, T = [], [], [], [], []; off = 0; c = np.array(c, float); L = 0; ca, sa = np.cos(an), np.sin(an)
        for (r0, h0), (r1, h1) in zip(prof, prof[1:]):
            d = unit([h1 - h0, -(r1 - r0)]); flat = abs(r1 - r0) > abs(h1 - h0) * 1.2; nn = np.stack([d[0] * ca, np.full_like(an, d[1]), d[0] * sa], 1); sl = np.hypot(r1 - r0, h1 - h0)
            for r, h, l in ((r0, h0, L), (r1, h1, L + sl)):
                P = np.stack([r * ca, np.full_like(an, h), r * sa], 1); V.append(P); N.append(nn); sy = np.sign(d[1]) or 1
                if flat and uvn: x0, y0, z0, R0 = uvn; U.append(np.c_[x0 + z0 * (.5 + P[:, 0] / (2 * R0)), y0 + z0 * (.5 + sy * P[:, 2] / (2 * R0))] * UVS); T.append(_tan(nn, A(1, 0, 0), A(0, 0, sy)))
                elif flat: U.append(P[:, [0, 2]]); T.append(_tan(nn, A(1, 0, 0), A(0, 0, 1)))
                else: U.append(np.c_[an * rm, np.full(seg + 1, l)]); T.append(_tan(nn, np.stack([-sa, 0 * sa, ca], 1), unit([0, h1 - h0, 0]) if abs(h1 - h0) > 1e-9 else A(0, 1, 0)))
            _grid(I, 2, seg + 1, off, True); off += 2 * (seg + 1); L += sl
        T = np.vstack(T); T[:, :3] = T[:, :3] @ R.T; s.nodes[to].add(mat, np.vstack(V) @ R.T + c, np.vstack(N) @ R.T, I, np.vstack(U), T)
    def cyl(s, c, axis, r, h, mat="steel", to="base", seg=None, bev=.004, solid=False):
        if LOD[0]:
            s.lathe([(0, -h / 2), (r, -h / 2), (r, h / 2), (0, h / 2)], c, axis, mat, to)
            return
        bev = min(bev, r * .5, h * .4); k = bev * .3; prof = [(0, -h / 2), (r - bev, -h / 2), (r - k, -h / 2 + k), (r, -h / 2 + bev)] + [(r, y) for y in _fill(-h / 2 + bev, h / 2 - bev, .2)[1:-1]] + [(r, h / 2 - bev), (r - k, h / 2 - k), (r - bev, h / 2), (0, h / 2)]
        s.lathe(prof, c, axis, mat, to, None if seg is None else max(seg, 14))
        if solid: s.boxes.append((to, np.array(c, float), look(axis), np.array([r * .8, h / 2, r * .8]), mat == "pad"))
    def roller(s, c, axis, r=.055, h=.30, mat="pad", to="base"):
        """Foam roller with end discs on a steel tube."""
        b = r * .34; a = np.radians(np.linspace(0, 90, 6)); e = [(r - b + b * np.sin(x), -h / 2 + b - b * np.cos(x)) for x in a]; s.lathe([(0, -h / 2)] + e + [(r * 1.012, 0)] + [(x, -y) for x, y in e[::-1]] + [(0, h / 2)], c, axis, "saddle" if mat == "pad" else mat, to, 32); s.cyl(c, axis, r * .32, h + .05, "steel", to); ax = unit(axis)
        for sg in (-1, 1): s.cyl(np.array(c, float) + ax * sg * (h / 2 + .003), axis, r * .72, .007, "cap", to); s.cyl(np.array(c, float) + ax * sg * (h / 2 + .027), axis, r * .42, .010, "cap", to)
        s.boxes.append((to, np.array(c, float), look(axis), np.array([r * .75, h / 2, r * .75]), True))
    def ball(s, c, r, mat="black", to="base", sy=1.):
        nu, nv = ((10, 16) if r > .06 else (5, 7)) if LOD[0] else (28, 48) if r > .06 else (12, 18); th, ph = np.meshgrid(np.linspace(0, np.pi, nu), np.linspace(0, 2 * np.pi, nv), indexing="ij"); N = np.stack([np.sin(th) * np.cos(ph), -np.cos(th), np.sin(th) * np.sin(ph)], -1).reshape(-1, 3); I = []; _grid(I, nu, nv, 0, True)
        U = np.c_[(ph * r).ravel(), -(th * r).ravel()]; T = _tan(N, np.stack([-np.sin(ph), 0 * ph, np.cos(ph)], -1).reshape(-1, 3), np.stack([-np.cos(th) * np.cos(ph), -np.sin(th), -np.cos(th) * np.sin(ph)], -1).reshape(-1, 3)); s.nodes[to].add(mat, N * r + np.array(c, float), N, I, U, T)
    # --- gym parts
    KG = [(.24, 20, 0, 0), (.205, 15, .5, 0), (.185, 10, 0, .5), (.17, 5, .5, .5)]
    def plate(s, c, axis=(1, 0, 0), r=.225, t=.045, to="base", mat="plate"):
        """Iron plate with a raised rim, hub and cast letters."""
        cell = (0, 0) if r > .21 else (.5, 0) if r > .175 else (0, .5) if r > .13 else (.5, .5); f = t * .24; uv = (*cell, .5, r)
        for sg in (1, -1):
            k = lambda *p: [(a, b * sg) for a, b in p][::-sg]
            s.lathe(k((.0275, t * .46), (.030, t * .5), (r * .30, t * .5), (r * .325, t * .46), (r * .345, f + .001), (r * .36, f)), c, axis, mat, to, 48); s.lathe(k((r * .36, f), (r * .80, f)), c, axis, "platetext", to, 48, uv)
            s.lathe(k((r * .80, f), (r * .815, f + .001), (r * .85, t * .46), (r * .87, t * .5), (r * .965, t * .5), (r * .99, t * .45), (r, t * .34), (r, 0)), c, axis, mat, to, 48)
        s.lathe([(.0275, t * .46), (.0275, -t * .46)][::-1], c, axis, "steel", to, 24)
    def pulley(s, c, axis=(1, 0, 0), r=.055, to="base", side=True):
        c = np.array(c, float); ax = unit(axis); s.lathe([(0, .012), (r * .30, .012), (r * .34, .008), (r * .80, .008), (r * .86, .0125), (r, .0125), (r, .0105), (r * .86, .0035), (r * .86, -.0035), (r, -.0105), (r, -.0125), (r * .86, -.0125), (r * .80, -.008), (r * .34, -.008), (r * .30, -.012), (0, -.012)][::-1], c, axis, "black", to, 32); s.cyl(c, axis, .0065, .046, "bolt", to)
        if side:
            for sg in (-1, 1): s.cyl(c + ax * sg * .0185, axis, r * .46, .004, "dark", to, 24); s.bolt(c + ax * sg * .0205, ax * sg, to, .0075)
    def grip(s, a, b, r=.0165, to="base", mat="rubber"):
        """Rubber grip with a small collar at both ends."""
        a, b = np.array(a, float), np.array(b, float); d = b - a; L = np.linalg.norm(d); R_ = r * 1.13; prof = [(r * .7, -L / 2), (R_, -L / 2), (R_, -L / 2 + .004), (r, -L / 2 + .009)] + [(r, y) for y in _fill(-L / 2 + .009, L / 2 - .009, .03)[1:-1]]
        prof += [(r, L / 2 - .009), (R_, L / 2 - .004), (R_, L / 2), (r * .7, L / 2)]; s.lathe(prof, (a + b) / 2, d, mat, to, 20)
    def stack(s, x, z, h=1.62, n=15, sel=5, yaw=0, y0=.09, shroud=True):
        """Weight stack tower. The lifted part is node 'lift', the selector is node 'pin'. Front of the stack faces +z turned by yaw."""
        R = ry(yaw); c = A(x, 0, z); T = lambda *v: c + R @ A(*v); D = lambda *v: R @ A(*v); s.node("lift"); s.node("pin")
        for d in (-.18, .18): s.box(T(d, h / 2, 0), (.05, h, .07), "frame", .01, R)
        s.box(T(0, h, 0), (.44, .075, .10), "frame", .015, R); s.box(T(0, .035, 0), (.44, .07, .16), "frame", .012, R); s.box(T(0, h + .040, 0), (.445, .008, .105), "cap", .003, R, solid=False)
        for d in (-.18, .18):
            for y in (h - .015, .05): s.bolt(T(d, y, .0505 if y > .1 else .0805), D(0, 0, 1))
        if shroud: s.box(T(0, h * .5, -.047), (.315, h - .10, .006), "dark", .002, R, solid=False); s._label(T(0, h - .20, -.0435), R, .15, .20, (0, .75, .25, .25))
        for d in (-.075, .075): s.cyl(T(d, h / 2, 0), (0, 1, 0), .009, h - .08, "steel", seg=16); s.cyl(T(d, .079, 0), (0, 1, 0), .019, .018, "rubber", seg=18)
        ph = .034
        for i in range(n):
            y = y0 + ph * (i + .5); to = "lift" if i >= n - sel else "base"; s.box(T(0, y, 0), (.27, ph - .0035, .12), "plate", .0045, R, to); s.cyl(T(0, y, .0598), D(0, 0, 1), .0062, .0016, "cap", to, 14); k = n - 1 - i; s._label(T(-.092, y, .0604), R, .040, .020, (.25 * (k % 4), .125 * (k // 4), .25, .125), to)
        top = y0 + ph * n; s.box(T(0, top + .012, 0), (.25, .020, .105), "plate", .005, R, "lift"); s.cyl(T(0, top + .035, 0), (0, 1, 0), .017, .032, "steel", "lift"); s.cyl(T(0, top + .055, 0), (0, 1, 0), .010, .016, "bolt", "lift"); s.pulley(T(0, h - .075, 0), D(0, 0, 1)); s.info["stack"] = (T(0, top + .060, 0), T(0, h - .07, 0))
        py = y0 + ph * (n - sel + .5); s.nodes["pin"].pos = T(0, py, .065); s.nodes["pin"].R = R; s.cyl((0, 0, .012), (0, 0, 1), .0055, .05, "steel", "pin", 14); s.lathe([(0, .030), (.010, .030), (.0125, .034), (.0135, .042), (.019, .050), (.0205, .058), (.019, .066), (.012, .070), (0, .071)], (0, 0, -.004), (0, 0, 1), "yellow", "pin", 24)
        s.cable("stackcable", T(0, top + .060, 0), T(0, h - .07, 0)); s.adjust("Weight pin", T(0, py, .10), "pin", "pin", R)
        s.info["lift_dir"] = 1
    def _label(s, c, R, w, h, cell, to="base"):
        """Small printed sticker facing local +z. cell: x, y, w, h in the label sheet."""
        P = np.array([[-w, -h, 0], [w, -h, 0], [w, h, 0], [-w, h, 0]]) / 2; N = np.tile([0., 0, 1], (4, 1)); x, y, a, b = cell; U = np.array([[x, y + b], [x + a, y + b], [x + a, y], [x, y]]) * UVS; T = np.c_[np.tile(R @ A(1, 0, 0), (4, 1)), np.ones(4)]; s.nodes[to].add("label", P @ R.T + c, N @ R.T, [0, 1, 2, 0, 2, 3], U, T)
    def cable(s, name, a, b, r=.0045, optional=False):
        s.node(name, optional=optional); s.nodes[name].cable = (np.array(a, float), np.array(b, float)); V, N, I = cyl_unit(r, 10); s.nodes[name].add("steel" if r > .0149 else "cable", V, N, I)
    def knob(s, c, axis=(1, 0, 0), to="base"):
        c = np.array(c, float); ax = unit(axis); s.cyl(c + ax * .004, ax, .017, .014, "bolt", to); s.cyl(c + ax * .02, ax, .0085, .045, "steel", to); s.lathe([(0, .036), (.0095, .036), (.0125, .040), (.0140, .046), (.0205, .053), (.0225, .061), (.0205, .069), (.0135, .074), (0, .075)], c, ax, "yellow", to, 24)
    def adjust(s, label, pos, kind="note", node=None, R=None, axis=(0, 1, 0), dist=.06): s.adjusts.append(dict(label=label, pos=np.array(pos, float), kind=kind, node=node, R=R, axis=np.array(axis, float), dist=dist))
    # --- rest transform and export
    def rest(s, name):
        n = s.nodes[name]
        if hasattr(n, "cable"): return cable_trs(*n.cable)
        return n.pos, n.R, A(1, 1, 1)
    def shade(s, bake=None):
        """Corner shade (r) and dust (g) for every vertex. bake(V, I) returns the open sky part 0..1 for each vertex."""
        parts, V, I, o = [], [], [], 0
        for n in s.nodes.values():
            t, R, sc = s.rest(n.name)
            for m, g in n.geo.items():
                P = np.vstack(g[0]); Q = (P * sc) @ R.T + t; Nw = np.vstack(g[1]) @ R.T; parts.append((g, len(P), Nw, Q, n.optional))
                if not n.optional: V.append(Q); I.append(np.concatenate(g[2]) + o); o += len(P)
        ao = bake(np.vstack(V), np.concatenate(I)) if bake and V else np.ones(o); k = 0
        for g, n, Nw, Q, opt in parts:
            a = np.ones(n) if opt else ao[k:k + n]; k += 0 if opt else n; up = np.clip((Nw[:, 1] - .55) / .45, 0, 1); low = np.clip(1 - Q[:, 1] / .5, 0, 1); g.append(np.c_[a, np.clip(up * (.25 + .55 * low) + .25 * low * (1 - a), 0, 1), np.zeros(n), np.ones(n)])
    def save(s, path):
        buf = bytearray(); views, accs, meshes, nodes = [], [], [], []; mats = []; mi = {}
        def push(arr, target, stride=None):
            while len(buf) % 4: buf.append(0)
            d = dict(buffer=0, byteOffset=len(buf), byteLength=arr.nbytes, target=target)
            if stride: d["byteStride"] = stride
            views.append(d); buf.extend(arr.tobytes()); return len(views) - 1
        i8 = lambda a: np.round(np.clip(a, -1, 1) * 127).astype(np.int8)
        for n in s.nodes.values():
            prims = []
            for m, g in n.geo.items():
                if m not in mi: c, me, ro = MATS[m]; mi[m] = len(mats); mats.append(dict(name=m, pbrMetallicRoughness=dict(baseColorFactor=[*c, 1], metallicFactor=me, roughnessFactor=ro)))
                V, N, U, T = np.vstack(g[0]).astype("<f4"), np.vstack(g[1]), np.vstack(g[4]) / UVS, np.vstack(g[5]); C = g[6] if len(g) > 6 else np.tile([1., 0, 0, 1], (len(V), 1)); I = np.concatenate(g[2])
                V, N, U, T, C, I = weld(V, N, U, T, C, I); I = I.astype("<u2" if len(V) < 65535 else "<u4"); a = len(accs)
                N8 = np.zeros((len(N), 4), np.int8); N8[:, :3] = i8(N); T8 = i8(T); U16 = np.round(np.clip(U, -1, 1) * 32767).astype("<i2"); C8 = np.round(np.clip(C, 0, 1) * 255).astype(np.uint8)
                accs.append(dict(bufferView=push(V, 34962), componentType=5126, count=len(V), type="VEC3", min=V.min(0).tolist(), max=V.max(0).tolist()))
                accs.append(dict(bufferView=push(N8, 34962, 4), componentType=5120, normalized=True, count=len(V), type="VEC3")); accs.append(dict(bufferView=push(T8, 34962, 4), componentType=5120, normalized=True, count=len(V), type="VEC4"))
                accs.append(dict(bufferView=push(U16, 34962, 4), componentType=5122, normalized=True, count=len(V), type="VEC2")); accs.append(dict(bufferView=push(C8, 34962, 4), componentType=5121, normalized=True, count=len(V), type="VEC4"))
                accs.append(dict(bufferView=push(I, 34963), componentType=5123 if I.dtype.itemsize == 2 else 5125, count=len(I), type="SCALAR")); prims.append(dict(attributes=dict(POSITION=a, NORMAL=a + 1, TANGENT=a + 2, TEXCOORD_0=a + 3, COLOR_0=a + 4), indices=a + 5, material=mi[m]))
            t, R, sc = s.rest(n.name); d = dict(name=n.name, translation=t.tolist(), rotation=quat(R).tolist(), scale=sc.tolist())
            if prims: meshes.append(dict(primitives=prims)); d["mesh"] = len(meshes) - 1
            nodes.append(d)
        while len(buf) % 4: buf.append(0)
        g = dict(asset=dict(version="2.0"), extensionsUsed=["KHR_mesh_quantization"], extensionsRequired=["KHR_mesh_quantization"], scene=0, scenes=[dict(nodes=list(range(len(nodes))))], nodes=nodes, meshes=meshes, materials=mats, accessors=accs, bufferViews=views, buffers=[dict(byteLength=len(buf))])
        j = json.dumps(g, separators=(",", ":"), default=float).encode(); j += b" " * (-len(j) % 4)
        with open(path, "wb") as f: f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(j) + len(buf)) + struct.pack("<II", len(j), 0x4E4F534A) + j + struct.pack("<II", len(buf), 0x004E4942) + buf)

def weld(V, N, U, T, C, I):
    """Joins equal vertices and removes empty triangles."""
    k = np.c_[np.round(V * 2e4), np.round(N * 100), np.round(U * 3e4), np.round(T * 40), np.round(C * 60)].astype(np.int32); _, first, inv = np.unique(k, axis=0, return_index=True, return_inverse=True); inv = inv.ravel(); order = np.argsort(first); rank = np.empty_like(order); rank[order] = np.arange(len(order)); first = first[order]; I = rank[inv[I]].reshape(-1, 3)
    ok = (I[:, 0] != I[:, 1]) & (I[:, 1] != I[:, 2]) & (I[:, 0] != I[:, 2]); return V[first], N[first], U[first], T[first], C[first], I[ok].ravel()

def cyl_unit(r, seg=8):
    an = np.linspace(0, 2 * np.pi, seg + 1); V = np.vstack([np.stack([r * np.cos(an), np.full_like(an, h), r * np.sin(an)], 1) for h in (0, 1)]); N = np.tile(np.stack([np.cos(an), 0 * an, np.sin(an)], 1), (2, 1)); I = []; _grid(I, 2, seg + 1, 0, True); return V, N, I
def cable_trs(a, b): d = b - a; L = max(1e-3, np.linalg.norm(d)); return a, look(d), A(1, L, 1)
