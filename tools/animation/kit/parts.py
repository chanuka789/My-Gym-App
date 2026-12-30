"""Shared building blocks for machines and poses."""
from .build import *

MACH = {}
SH, BK = .112, .105          # seat to hip joint, hip joint to backrest surface
def built(m): MACH[m.id] = m; return m
def lerp(a, b, t): return np.array(a, float) * (1 - t) + np.array(b, float) * t
RAW = False   # reach.py makes paths longer and needs the real value, also below zero
def stk(eq, lift):
    a, b = MACH[eq].info["stack"]; d = A(0, lift if RAW else max(0, lift), 0); return {"lift": d, "pin": d, "stackcable": (a + d, b)}
def rot_about(piv, R, p): piv = np.array(piv, float); return piv + R @ (np.array(p, float) - piv)

# ---- machine parts
def seat(m, hip=(0, .525, 0), w=.36, d=.38, pitch=0, node="seat", fwd=.06, post=True, adj=True, base_y=.05):
    hip = A(*hip); m.node(node); c = hip + rx(pitch) @ A(0, -SH - .035, fwd); m.box(c, (w, .07, d), "pad", .03, rx(pitch), node)
    if post: m.box((c[0], (c[1] - .035 + base_y) / 2 + .02, c[2] - .02), (.075, c[1] - .035 - base_y - .02, .075), "frame", .01); m.box((c[0], c[1] - .055, c[2] - .02), (.055, .07, .055), "steel", .006, None, node)
    if adj: m.knob((c[0] + .038, c[1] - .13, c[2] - .02), (1, 0, 0)); m.adjust("Seat height", (c[0] + .09, c[1] - .12, c[2] - .02), "slide", node, dist=.05)
def back(m, hip=(0, .525, 0), pitch=0, h=.70, w=.30, up=.38, node="base", off=0): c = A(*hip) + rx(pitch) @ A(0, up, -BK - .035 - off); m.box(c, (w, h, .07), "pad", .03, rx(pitch), node); return c
def base(m, pts, w=.07, y=.035):
    for a, b in pts: m.beam((a[0], y, a[1]), (b[0], y, b[1]), w, .06)
def bench(m, hip, pitch=-90, L=1.22, up=.30, w=.28, node="base", th=.075): c = A(*hip) + rx(pitch) @ A(0, up, -BK - th / 2); m.box(c, (w, L, th), "pad", .03, rx(pitch), node); return c
def dumbbell(m, node, size=1., optional=True, pos=None, R=None):
    """Rubber hex dumbbell with a knurled steel handle. pos, R: fixed place inside an existing node."""
    if pos is None: m.node(node, optional=optional); pos = (0, 0, 0)
    pos = A(*pos); R = np.eye(3) if R is None else R; ax = R @ A(1, 0, 0); r = .052 * size; w = .068 + .012 * (size - 1)
    if LOD[0]: m.cyl(pos, ax, .0155, .15, "knurl", node)
    else: m.lathe([(.0135, -.076), (.0135, -.062), (.0150, -.045), (.0168, 0), (.0150, .045), (.0135, .062), (.0135, .076)], pos, ax, "knurl", node, 20)
    for s in (-1, 1):
        if not LOD[0]: m.cyl(pos + ax * s * .0715, ax, .021, .006, "steel", node, 20)
        m._prism(pos + ax * s * .074, ax * s, r, w, 6, "black", node, .006 * size)
def barbell(m, node="bar", plates=((.225, .045),), L=2.05, optional=False, hub=.66, pos=(0, .225, 0)):
    """Olympic bar: knurled shaft with smooth rings, turning sleeves, plates and spring clips."""
    m.node(node, pos, optional=optional); k = L * .32
    for a, b, mt in ((-k, -.43, "knurl"), (-.43, -.42, "steel"), (-.42, -.12, "knurl"), (-.12, .12, "steel"), (.12, .42, "knurl"), (.42, .43, "steel"), (.43, k, "knurl")): m.cyl(((a + b) / 2, 0, 0), (1, 0, 0), .0142 if mt == "steel" else .0145, b - a, mt, node, 18, .0005)
    for s in (-1, 1):
        m.cyl((s * (hub + .19), 0, 0), (1, 0, 0), .025, .38, "steel", node, 26); m.cyl((s * hub, 0, 0), (1, 0, 0), .037, .02, "steel", node, 28); m.cyl((s * (hub + .3802), 0, 0), (1, 0, 0), .0185, .004, "bolt", node, 20); x = hub + .012
        for r, t in plates: m.plate((s * (x + t / 2), 0, 0), (s, 0, 0), r, t, node); x += t + .003
        m.cyl((s * (x + .014), 0, 0), (1, 0, 0), .040, .022, "black", node, 28); m.box((s * (x + .014), .045, 0), (.018, .020, .026), "black", .004, None, node, solid=False); m.cyl((s * (x + .014), .053, .018), (0, 0, 1), .005, .028, "yellow", node, 14)
def dhandle(m, node, optional=True):
    """Single handle. Grip along x, strap toward +z."""
    m.node(node, optional=optional); m.cyl((0, 0, 0), (1, 0, 0), .0165, .13, "rubber", node, 14)
    for s in (-1, 1): m.tube([(s * .066, 0, 0), (s * .060, 0, .05), (0, 0, .13)], .005, "black", node, 8)
    m.cyl((0, 0, .14), (0, 0, 1), .010, .035, "steel", node, 10)
def toward(at, thumb, target):
    at, x = A(*at), unit(thumb); z = np.array(target, float) - at; z = unit(z - z @ x * x); return at, np.stack([x, np.cross(z, x), z], 1), None
def cable_grip(name, at, thumb, pulley): t = toward(at, thumb, pulley); return {name: t, "c_" + name: (t[0] + t[1] @ A(0, 0, .15), np.array(pulley, float))}
def rope_parts(l, r, pulley, reach=.17):
    """Rope from a hub near the pulley side to both hands."""
    l, r, p = A(*l), A(*r), A(*pulley); mid = (l + r) / 2; w = np.linalg.norm(l - r) / 2; hub = mid + unit(p - mid) * np.sqrt(max(.03 ** 2, .24 ** 2 - w ** 2)); o = {}
    for n, h in (("rope_l", l), ("rope_r", r)): e = h + unit(h - hub) * .085; o[n] = (hub, e); o[n + "e"] = (e, look(h - hub), None)
    o["c_rope"] = (hub, p); return o
def add_rope(m, pulley):
    for n in ("rope_l", "rope_r"): m.cable(n, (0, 1, 0), (0, 1.2, 0), .013, True); m.node(n + "e", optional=True); m.ball((0, 0, 0), .024, "black", n + "e")
    m.cable("c_rope", (0, 1, 0), pulley, .0045, True)

# ---- poses
def sit(hip=(0, .525, 0), pitch=0, feet=(.17, 0, .42), toe=(.12, 0, 1), pole=(.12, .4, 1), **k): P = Pose(hip=hip, pitch=pitch, **k); return P.legs(Leg(at=feet, toe=toe, pole=pole))
def lie(hip=(0, .535, 0), feet=(.21, 0, .36), pole=(.1, 1, .35), **k): P = Pose(hip=hip, pitch=-90, **k); return P.legs(Leg(at=feet, toe=(.15, 0, 1), pole=pole))
def stand(hip=(0, .925, 0), w=.14, z=0., toe=.14, pole=None, **k): P = Pose(hip=hip, **k); return P.legs(Leg(at=(w, 0, z), toe=(toe, 0, 1), pole=pole or (toe, 0, 1)))
def hinge(q, hip0=(0, .925, 0), back_=.24, drop=.10, lean=62, flex=0, w=.13, neck=-24): return stand((0, hip0[1] - drop * q, hip0[2] - back_ * q), w, hip0[2], pitch=lean * q, flex=flex, neck=neck * q)
def squat(q, depth=.44, back_=.20, lean=33, w=.19, toe=.35, z=0., neck=-14): return stand((0, .925 - depth * q, z - back_ * q), w, z, toe, pitch=lean * q, neck=neck * q)
def chest_pt(P, x, up, fwd): """Point relative to the shoulder line, moving with the torso."""; Rm = ry(P.yaw) @ rx(P.pitch) @ rx(P.flex * .75); return A(*P.hip) + Rm @ A(x, .461 + up, fwd)

D = lambda deg, x=0.: A(x, -np.cos(np.radians(deg)), np.sin(np.radians(deg)))   # direction in the side plane: 0 = down, 90 = forward, 180 = up
def turn(P, deg, shift=(0, 0, 0)):
    """Turn a whole pose about the vertical axis, then move it."""
    Q, s = ry(deg), A(*shift); d = lambda v: None if v is None else Q @ A(*v); p = lambda v: None if v is None else Q @ A(*v) + s
    P.hip = tuple(p(P.hip)); P.yaw += deg
    for n in "LR":
        a = getattr(P, n)
        if a: setattr(P, n, replace(a, at=p(a.at), wrist=p(a.wrist), thumb=d(a.thumb), pole=d(a.pole), u=d(a.u), f=d(a.f), k=d(a.k)))
    for n in ("FL", "FR"):
        l = getattr(P, n)
        if l: setattr(P, n, replace(l, at=p(l.at), ankle=p(l.ankle), toe=d(l.toe), up=d(l.up), pole=d(l.pole), t=d(l.t), c=d(l.c)))
    return P
def crossed(P):
    """Arms folded on the chest."""
    C = ry(P.yaw) @ rx(P.pitch) @ rx(P.flex * .8); o = A(*P.hip) + ry(P.yaw) @ rx(P.pitch) @ rx(P.flex * .45) @ A(0, .23, 0); pt = lambda x, y, z: o + C @ A(x, y, z)
    P.L = Arm(at=pt(-.085, .165, .150), k=C @ A(-1, .45, .05), thumb=C @ A(.4, 1, 0), pole=C @ A(.7, -1, .25), grip="flat"); P.R = Arm(at=pt(.085, .135, .172), k=C @ A(1, .45, .05), thumb=C @ A(-.4, 1, 0), pole=C @ A(-.7, -1, .25), grip="flat"); return P
def frontpad(m, hip, pitch, up=.33, off=.150, w=.30, h=.32, node="base"):
    R = rx(pitch); c = A(*hip) + R @ A(0, up, off + .035); m.box(c, (w, h, .07), "pad", .03, R, node); return c, R
HANG = dict(t=(.06, -1, .06), c=(.02, -1, -.16), toe=(.1, -.62, .78), up=(0, .78, .62))
KNEEL = dict(toe=(0, -.62, -.78), up=(0, -.78, .62))
def shin(phi, point=0):
    """Shin direction angle (0 = down, 90 = forward) with the foot following. point > 0 points the toes."""
    R = rx(-phi); F = rx(point); return dict(c=R @ A(0, -1, 0), toe=R @ F @ A(0, 0, 1), up=R @ F @ A(0, 1, 0))
def foot_at(ankle, toe=(0.1, 0, 1), up=(0, 1, 0), heel=0.):
    """Ground point for a wanted ankle position while the heel is lifted."""
    up = unit(up); toe = np.array(toe, float); toe = unit(toe - toe @ up * up); Rf = frame(toe, up) @ frame(RIG.toe0["l"], A(0, 1, 0)).T; b0 = RIG.p0["ball_l"] - RIG.p0["foot_l"]; Rh = axis_angle(np.cross(up, toe), heel) @ Rf
    return np.array(ankle, float) - up * SOLE - Rf @ b0 + Rh @ b0
def ankle_of(at, toe, up, heel): return np.array(at, float) * 2 - foot_at(at, toe, up, heel)
def joint(P, n): return RIG.solve(P)[1][n]
REACH = (RIG.Lu + RIG.Lf) * .9945 + float(RIG.grip_off("fist", A(0, 0, 1), A(0, 1, 0))[2])   # shoulder to handle with an almost straight arm
GRIP = float(RIG.grip_off("fist", A(0, 0, 1), A(0, 1, 0))[2])
def far(elbow): return np.sqrt(RIG.Lu ** 2 + RIG.Lf ** 2 - 2 * RIG.Lu * RIG.Lf * np.cos(np.radians(elbow))) + GRIP   # shoulder to handle for this elbow angle
def _sh(P, a): Q = replace(P); Q.arms(Arm(at=a, thumb=(-1, 0, 0), pole=(.7, -.5, -1))); return joint(Q, "upperarm_l")
def reach(P, d, elbow=168):
    """Handle in the direction d from the left shoulder. The shoulder itself moves a little towards the hand, so this is done in small steps."""
    d = unit(d); a = joint(P, "upperarm_l") + d * far(elbow)
    for _ in range(5): a = _sh(P, a) + d * far(elbow)
    return a
def hang(P, x, z, elbow=168):
    """Handle position straight below the shoulders with (almost) straight arms."""
    f = lambda s: A(x, s[1] - np.sqrt(max(.01, far(elbow) ** 2 - (x - s[0]) ** 2 - (z - s[2]) ** 2)), z); a = f(joint(P, "upperarm_l"))
    for _ in range(5): a = f(_sh(P, a))
    return a
def ahead(P, x, y, elbow=168):
    """The same, but in front of the body at a fixed height."""
    f = lambda s: A(x, y, s[2] + np.sqrt(max(.01, far(elbow) ** 2 - (x - s[0]) ** 2 - (y - s[1]) ** 2))); a = f(joint(P, "upperarm_l"))
    for _ in range(5): a = f(_sh(P, a))
    return a
def over(P, x, elbow=167, z=None):
    """Handle position straight above the shoulders with almost straight arms: the end of every free press."""
    f = lambda s: A(x, s[1] + np.sqrt(max(.01, far(elbow) ** 2 - (x - s[0]) ** 2 - ((s[2] if z is None else z) - s[2]) ** 2)), s[2] if z is None else z); a = f(joint(P, "upperarm_l"))
    for _ in range(5): a = f(_sh(P, a))
    return a
def grips(P): _, pos, _ = RIG.solve(P); return pos["grip_l"], pos["grip_r"]
def shift(P, d):
    P.hip = tuple(A(*P.hip) + d); return P
SEATARMS = lambda x=.30, y=.47, z=.02: Arm(at=(x, y, z), thumb=(0, .15, 1), pole=(.6, .2, -1))
def sidegrips(m, x=.30, y=.47, z=.02, to="base"):
    for s in (1, -1): m.tube([(s * .12, y - .10, z - .02), (s * x, y - .10, z - .02), (s * x, y, z - .07)], .014, "frame", to, bend=.04); m.tube([(s * x, y - .09, z - .02), (s * x, y, z - .07), (s * x, y + .005, z + .09)], .014, "frame", to, bend=.02); m.grip((s * x, y, z - .06), (s * x, y + .004, z + .08), .018, to)

BY = float(ankle_of((0, 0, 0), (0, 0, 1), (0, 1, 0), 74)[1]); BZ = float(ankle_of((0, 0, 0), (0, 0, 1), (0, 1, 0), 74)[2])
def toes(P, x=.10, bend=0., heel=74):
    """Both feet on their toes behind the body (plank position), legs straight."""
    a = ankle_of((0, 0, 0), (0, 0, 1), (0, 1, 0), heel); L = (RIG.Lt + RIG.Lc) * .996 - bend; dz = np.sqrt(max(.01, L * L - (P.hip[1] - a[1]) ** 2)); return P.legs(Leg(at=(x, 0, P.hip[2] - dz - a[2]), toe=(0, 0, 1), heel=heel, pole=(0, -1, .2)))
def flathand(x, y, z, k=(0, 0, 1), pole=(1, .2, -1), thumb=(-1, 0, 0)): return Arm(at=(x, y, z), k=k, thumb=thumb, pole=pole, grip="flat")
KNEELLEG = lambda x=.10, z=-1.: dict(c=(0, -.06, -1), toe=(0, -.35, -.94), up=(0, -.94, .35))
def mat_(m, node="base", L=1.85, z=0.): m.box((0, .008, z), (.66, .016, L), "mat", .006, None, node, solid=False)
FLOORB = .016 + BK   # hip height when lying on the mat
