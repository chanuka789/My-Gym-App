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

MATS = {  # base colour (linear), metallic, roughness, emissive
    "frame": ((.27, .29, .32), .35, .42, 0), "dark": ((.045, .047, .052), .2, .5, 0), "pad": ((.56, .018, .024), 0, .5, 0), "black": ((.016, .016, .018), 0, .6, 0),
    "steel": ((.62, .63, .65), .75, .3, 0), "yellow": ((.95, .60, .02), 0, .45, 0), "rubber": ((.022, .022, .024), 0, .85, 0), "white": ((.80, .80, .82), 0, .5, 0),
    "screen": ((.02, .02, .025), 0, .3, .55), "belt": ((.03, .03, .033), 0, .75, 0), "wood": ((.36, .19, .08), 0, .55, 0), "blue": ((.05, .16, .42), 0, .5, 0), "mat": ((.05, .052, .06), 0, .9, 0), "plate": ((.03, .031, .034), .1, .55, 0), "floor": ((.355, .358, .367), 0, 1., 0),
}

def _grid(idx, nu, nv, off, flip=False):
    for i in range(nu - 1):
        for j in range(nv - 1):
            a, b, c, d = off + i * nv + j, off + i * nv + j + 1, off + (i + 1) * nv + j + 1, off + (i + 1) * nv + j
            idx += [a, c, b, a, d, c] if flip else [a, b, c, a, c, d]

class Node:
    def __init__(s, name, parent=None, pos=(0, 0, 0), R=None, optional=False): s.name, s.parent, s.pos, s.R, s.optional, s.geo = name, parent, np.array(pos, float), np.eye(3) if R is None else R, optional, {}
    def add(s, mat, V, N, I):
        g = s.geo.setdefault(mat, [[], [], [], 0]); g[0].append(V); g[1].append(N); g[2].append(np.asarray(I) + g[3]); g[3] += len(V)

class Machine:
    """Named nodes with geometry. Moving parts are separate nodes, so a clip can drive them."""
    def __init__(s, id): s.id = id; s.nodes = {"base": Node("base")}; s.adjusts = []; s.boxes = []; s.info = {}
    def node(s, name, pos=(0, 0, 0), R=None, optional=False): s.nodes[name] = Node(name, None, pos, R, optional); return name
    # --- primitives. All coordinates are given in the space of the node they are attached to.
    def box(s, c, size, mat="frame", r=.012, R=None, to="base", soft=False, solid=True):
        h = np.array(size, float) / 2; r = min(r, h.min() * .98); n = 4 if r > .02 else 3; V, N, I = [], [], []
        t = np.linspace(0, 1, n); R = np.eye(3) if R is None else R; c = np.array(c, float); off = 0
        for ax in range(3):
            u, v = (ax + 1) % 3, (ax + 2) % 3; gu = np.r_[-h[u] + r * t, h[u] - r * t[::-1]]; gv = np.r_[-h[v] + r * t, h[v] - r * t[::-1]]
            for sg in (1, -1):
                P = np.zeros((len(gu), len(gv), 3)); P[..., ax] = sg * h[ax]; P[..., u] = gu[:, None]; P[..., v] = gv[None]
                P = P.reshape(-1, 3); q = np.clip(P, -(h - r), h - r); m = P - q; m /= np.linalg.norm(m, axis=1)[:, None] + 1e-9
                V.append(q + r * m); N.append(m); _grid(I, len(gu), len(gv), off, sg < 0); off += len(P)
        V = np.vstack(V) @ R.T + c; N = np.vstack(N) @ R.T; s.nodes[to].add(mat, V, N, I)
        if solid: s.boxes.append((to, c, R, h, mat == "pad" or soft))
    def beam(s, a, b, w=.06, d=None, mat="frame", to="base", r=.010, up=(0, 0, 1)):
        a, b = np.array(a, float), np.array(b, float); s.box((a + b) / 2, (w, np.linalg.norm(b - a), d or w), mat, r, look(b - a, up), to)
    def tube(s, pts, r=.016, mat="frame", to="base", seg=10, closed=False, bend=0, cap=True):
        P = [np.array(p, float) for p in pts]
        if bend and len(P) > 2:
            Q = [P[0]]
            for i in range(1, len(P) - 1):
                a, b, c = P[i - 1], P[i], P[i + 1]; k = min(bend, np.linalg.norm(a - b) * .48, np.linalg.norm(c - b) * .48); p0, p1 = b + unit(a - b) * k, b + unit(c - b) * k
                Q += [(1 - t) ** 2 * p0 + 2 * t * (1 - t) * b + t * t * p1 for t in np.linspace(0, 1, 6)]
            P = Q + [P[-1]]
        n = len(P); T = [unit((P[(i + 1) % n] - P[i - 1]) if closed else (P[min(i + 1, n - 1)] - P[max(i - 1, 0)])) for i in range(n)]; u = look(T[0])[:, 0]; V, N, I = [], [], []; an = np.linspace(0, 2 * np.pi, seg + 1)
        for p, t in zip(P, T):
            u = unit(u - u @ t * t); w = np.cross(t, u); m = np.cos(an)[:, None] * u + np.sin(an)[:, None] * w; V.append(p + r * m); N.append(m)
        if closed: V.append(V[0]); N.append(N[0])
        _grid(I, len(V), seg + 1, 0); off = len(V) * (seg + 1); V = [np.vstack(V)]; N = [np.vstack(N)]
        if cap and not closed:
            for p, t, sg in ((P[0], -T[0], 1), (P[-1], T[-1], -1)):
                ring = V[0][:seg + 1] if sg == 1 else V[0][-(seg + 1):]; V.append(np.vstack([ring, p + t * r * .25])); N.append(np.tile(t, (seg + 2, 1)))
                for j in range(seg): I += [off + seg + 1, off + j + 1, off + j] if sg == 1 else [off + seg + 1, off + j, off + j + 1]
                off += seg + 2
        s.nodes[to].add(mat, np.vstack(V), np.vstack(N), I)
    def lathe(s, prof, c, axis=(0, 1, 0), mat="steel", to="base", seg=24):
        """prof: list of (radius, height). Sharp corners are kept by splitting."""
        R = look(axis); an = np.linspace(0, 2 * np.pi, seg + 1); V, N, I = [], [], []; off = 0; c = np.array(c, float)
        for (r0, h0), (r1, h1) in zip(prof, prof[1:]):
            d = unit([h1 - h0, -(r1 - r0)])
            for r, h in ((r0, h0), (r1, h1)): V.append(np.stack([r * np.cos(an), np.full_like(an, h), r * np.sin(an)], 1)); N.append(np.stack([d[0] * np.cos(an), np.full_like(an, d[1]), d[0] * np.sin(an)], 1))
            _grid(I, 2, seg + 1, off, True); off += 2 * (seg + 1)
        s.nodes[to].add(mat, np.vstack(V) @ R.T + c, np.vstack(N) @ R.T, I)
    def cyl(s, c, axis, r, h, mat="steel", to="base", seg=24, bev=.004, solid=False):
        bev = min(bev, r * .5, h * .4); s.lathe([(0, -h / 2), (r - bev, -h / 2), (r, -h / 2 + bev), (r, h / 2 - bev), (r - bev, h / 2), (0, h / 2)], c, axis, mat, to, seg)
        if solid: s.boxes.append((to, np.array(c, float), look(axis), np.array([r * .8, h / 2, r * .8]), mat == "pad"))
    def roller(s, c, axis, r=.055, h=.30, mat="pad", to="base"):
        b = r * .35; s.lathe([(0, -h / 2), (r - b, -h / 2), (r - b * .3, -h / 2 + b * .3), (r, -h / 2 + b), (r, h / 2 - b), (r - b * .3, h / 2 - b * .3), (r - b, h / 2), (0, h / 2)], c, axis, mat, to); s.cyl(c, axis, r * .35, h + .05, "steel", to)
        s.boxes.append((to, np.array(c, float), look(axis), np.array([r * .75, h / 2, r * .75]), True))
    def ball(s, c, r, mat="black", to="base", sy=1.):
        nu, nv = (24, 40) if r > .06 else (9, 14); th, ph = np.meshgrid(np.linspace(0, np.pi, nu), np.linspace(0, 2 * np.pi, nv), indexing="ij"); N = np.stack([np.sin(th) * np.cos(ph), -np.cos(th), np.sin(th) * np.sin(ph)], -1).reshape(-1, 3); I = []; _grid(I, nu, nv, 0, False); s.nodes[to].add(mat, N * r + np.array(c, float), N, I)
    # --- gym parts
    def plate(s, c, axis=(1, 0, 0), r=.225, t=.045, to="base", mat="plate"):
        s.lathe([(.028, t * .5), (.075, t * .5), (.085, t * .22), (r * .80, t * .22), (r * .86, t * .5), (r * .97, t * .5), (r, t * .3), (r, -t * .3), (r * .97, -t * .5), (r * .86, -t * .5), (r * .80, -t * .22), (.085, -t * .22), (.075, -t * .5), (.028, -t * .5)], c, axis, mat, to, 32); s.cyl(c, axis, .029, t * 1.04, "steel", to, 16)
    def pulley(s, c, axis=(1, 0, 0), r=.055, to="base"): s.lathe([(0, .013), (r, .013), (r * .82, 0), (r, -.013), (0, -.013)], c, axis, "black", to, 20); s.cyl(c, axis, .012, .05, "steel", to, 10)
    def grip(s, a, b, r=.0165, to="base", mat="rubber"): s.tube([a, b], r, mat, to, 12)
    def stack(s, x, z, h=1.62, n=15, sel=5, yaw=0, y0=.09, shroud=True):
        """Weight stack tower. The lifted part is node 'lift', the selector is node 'pin'. Front of the stack faces +z turned by yaw."""
        R = ry(yaw); c = A(x, 0, z); T = lambda *v: c + R @ A(*v); s.node("lift"); s.node("pin")
        for d in (-.18, .18): s.box(T(d, h / 2, 0), (.05, h, .07), "frame", .01, R)
        s.box(T(0, h, 0), (.44, .075, .10), "frame", .015, R); s.box(T(0, .035, 0), (.44, .07, .16), "frame", .012, R)
        for d in (-.075, .075): s.cyl(T(d, h / 2, 0), (0, 1, 0), .009, h - .08, "steel", seg=10)
        ph = .034
        for i in range(n): s.box(T(0, y0 + ph * (i + .5), 0), (.27, ph - .004, .12), "plate", .004, R, "lift" if i >= n - sel else "base")
        top = y0 + ph * n; s.box(T(0, top + .02, 0), (.10, .035, .06), "steel", .006, R, "lift"); s.pulley(T(0, h - .05, .0), R @ A(0, 0, 1)); s.info["stack"] = (T(0, top + .035, 0), T(0, h - .07, 0))
        py = y0 + ph * (n - sel + .5); s.nodes["pin"].pos = T(0, py, .065); s.nodes["pin"].R = R; s.cyl((0, 0, .012), (0, 0, 1), .007, .05, "steel", "pin", 10); s.ball((0, 0, .045), .017, "yellow", "pin")
        s.cable("stackcable", T(0, top + .035, 0), T(0, h - .07, 0)); s.adjust("Weight pin", T(0, py, .10), "pin", "pin", R)
        s.info["lift_dir"] = 1
    def cable(s, name, a, b, r=.0045, optional=False):
        s.node(name, optional=optional); s.nodes[name].cable = (np.array(a, float), np.array(b, float)); s.nodes[name].add("steel", *cyl_unit(r))
    def knob(s, c, axis=(1, 0, 0), to="base"): s.cyl(np.array(c, float) + unit(axis) * .02, axis, .010, .05, "steel", to, 10); s.ball(np.array(c, float) + unit(axis) * .05, .020, "yellow", to)
    def adjust(s, label, pos, kind="note", node=None, R=None, axis=(0, 1, 0), dist=.06): s.adjusts.append(dict(label=label, pos=np.array(pos, float), kind=kind, node=node, R=R, axis=np.array(axis, float), dist=dist))
    # --- rest transform and export
    def rest(s, name):
        n = s.nodes[name]
        if hasattr(n, "cable"): return cable_trs(*n.cable)
        return n.pos, n.R, A(1, 1, 1)
    def save(s, path):
        buf = bytearray(); views, accs, meshes, nodes = [], [], [], []; mats = []; mi = {}
        def push(arr, target):
            while len(buf) % 4: buf.append(0)
            views.append(dict(buffer=0, byteOffset=len(buf), byteLength=arr.nbytes, target=target)); buf.extend(arr.tobytes()); return len(views) - 1
        for n in s.nodes.values():
            prims = []
            for m, (V, N, I, _) in n.geo.items():
                if m not in mi:
                    c, me, ro, em = MATS[m]; mi[m] = len(mats); d = dict(name=m, pbrMetallicRoughness=dict(baseColorFactor=[*c, 1], metallicFactor=me, roughnessFactor=ro))
                    if em: d["emissiveFactor"] = [em * .75, em * .85, em]
                    mats.append(d)
                V = np.vstack(V).astype("<f4"); N = np.vstack(N); N8 = np.zeros((len(N), 4), np.int8); N8[:, :3] = np.round(np.clip(N, -1, 1) * 127); I = np.concatenate(I); I = I.astype("<u2" if len(V) < 65535 else "<u4")
                a = len(accs); accs.append(dict(bufferView=push(V, 34962), componentType=5126, count=len(V), type="VEC3", min=V.min(0).tolist(), max=V.max(0).tolist()))
                views_n = push(N8, 34962); views[views_n]["byteStride"] = 4; accs.append(dict(bufferView=views_n, componentType=5120, normalized=True, count=len(V), type="VEC3"))
                accs.append(dict(bufferView=push(I, 34963), componentType=5123 if I.dtype.itemsize == 2 else 5125, count=len(I), type="SCALAR")); prims.append(dict(attributes=dict(POSITION=a, NORMAL=a + 1), indices=a + 2, material=mi[m]))
            t, R, sc = s.rest(n.name); d = dict(name=n.name, translation=t.tolist(), rotation=quat(R).tolist(), scale=sc.tolist())
            if prims: meshes.append(dict(primitives=prims)); d["mesh"] = len(meshes) - 1
            nodes.append(d)
        while len(buf) % 4: buf.append(0)
        g = dict(asset=dict(version="2.0"), extensionsUsed=["KHR_mesh_quantization"], extensionsRequired=["KHR_mesh_quantization"], scene=0, scenes=[dict(nodes=list(range(len(nodes))))], nodes=nodes, meshes=meshes, materials=mats, accessors=accs, bufferViews=views, buffers=[dict(byteLength=len(buf))])
        j = json.dumps(g, separators=(",", ":"), default=float).encode(); j += b" " * (-len(j) % 4)
        with open(path, "wb") as f: f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(j) + len(buf)) + struct.pack("<II", len(j), 0x4E4F534A) + j + struct.pack("<II", len(buf), 0x004E4942) + buf)

def cyl_unit(r, seg=8):
    an = np.linspace(0, 2 * np.pi, seg + 1); V = np.vstack([np.stack([r * np.cos(an), np.full_like(an, h), r * np.sin(an)], 1) for h in (0, 1)]); N = np.tile(np.stack([np.cos(an), 0 * an, np.sin(an)], 1), (2, 1)); I = []; _grid(I, 2, seg + 1, 0, True); return V, N, I
def cable_trs(a, b): d = b - a; L = max(1e-3, np.linalg.norm(d)); return a, look(d), A(1, L, 1)
