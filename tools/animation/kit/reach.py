"""Last step for every movement: elbows and knees open and close as far as a trainer would ask for.
The exercise files describe the path. Here the path is made longer or shorter until the joint angles are right,
so handles, cables, weights and pads always stay together."""
import os
from .build import *
from . import parts
from .parts import joint, lerp

def angle(P, knee=False, side="l", R_=None):
    R, pos, dg = R_ or RIG.solve(P); a, b, c = ((pos[n + side] for n in (("thigh_", "calf_", "foot_") if knee else ("upperarm_", "lowerarm_", "hand_")))); u, v = np.array(a) - b, np.array(c) - b
    return float(np.degrees(np.arccos(np.clip(u @ v / np.linalg.norm(u) / np.linalg.norm(v), -1, 1))))

# elbow (or knee) angle at the start and at the end; None keeps the place where the bar touches the body
ELBOW = dict(chest_press_wide=(62, 165), chest_press_neutral=(62, 165), incline_press_machine=(64, 165), plate_press_two=(62, 165), plate_press_one=(62, 165), 
    smith_bench=(None, 167), smith_incline=(None, 167), shoulder_press_machine=(66, 165), plate_shoulder_press_two=(66, 165), standing_press=(42, 170), seated_dip=(62, 165), assisted_dip=(85, 167), push_up=(None, 167), knee_push_up=(None, 167),
    row_close=(166, None), row_wide=(166, None), plate_row_two=(166, 56), plate_row_one=(166, 56), tbar_row_supported=(168, None), face_pull=(166, None), pulldown_wide=(168, None), pulldown_close=(168, None), pulldown_under=(168, None), band_row=(166, None))
KNEE = dict(leg_press_standard=(76, 160), leg_press_high=(76, 160), leg_press_narrow=(76, 160), seated_leg_press=(76, 160), hack_squat_machine=(70, 166))
def _find(f, p, goal, lo=-1.6, hi=2.6):
    """The value nearest to p where f reaches the goal."""
    s = np.sign(goal - f(p)); st = .04
    if s == 0: return p
    for d in sorted((1, -1), key=lambda d: -s * (f(p + d * .06) - f(p))):
        q = p
        while lo < q + d * st < hi:
            if np.sign(goal - f(q + d * st)) != s:
                a, b = q, q + d * st
                for _ in range(14): m = (a + b) / 2; a, b = (m, b) if np.sign(goal - f(m)) == s else (a, m)
                return a
            q += d * st
    return p
def _shift(parts_, low):
    q = dict(parts_)
    for k in ("lift", "pin"):
        if k in q: q[k] = A(0, max(0, q[k][1] - low), 0)
    if "stackcable" in q: a, b = q["stackcable"]; q["stackcable"] = (A(a[0], a[1] - low, a[2]), b)
    return q
def _stretch(e, goals, knee):
    f = e["fn"]
    def raw(p):
        parts.RAW = True
        try: return f(float(p))
        finally: parts.RAW = False
    g = lambda p: angle(raw(p)[0], knee); p0 = 0. if goals[0] is None else _find(g, 0., goals[0]); p1 = 1. if goals[1] is None else _find(g, 1., goals[1]); lifts = [raw(p)[1].get("lift", A(0, 0, 0))[1] for p in (p0, p1)]; low = min(lifts)
    def fn(p): P, q = raw(p0 + (p1 - p0) * p); return P, _shift(q, low)
    e["fn"] = fn; return p0, p1

def _straight(P, goal=169):
    """The hands are fixed (a bar on the floor): the upper body rises until the arms are straight."""
    for _ in range(6):
        R, pos, dg = RIG.solve(P); S, W = np.array(pos["upperarm_l"]), np.array(pos["hand_l"]); d = S - W; D = np.linalg.norm(d); want = np.sqrt(RIG.Lu ** 2 + RIG.Lf ** 2 - 2 * RIG.Lu * RIG.Lf * np.cos(np.radians(goal)))
        if D > want - .0005: break
        P.hip = tuple(np.array(P.hip, float) + A(0, d[1], d[2]) / D * (want - D) * 1.1)
    return P
def _body(e, goal):
    f = e["fn"]
    def fn(p): P, q = f(p); return _straight(P, goal), q
    e["fn"] = fn
def _lean(e, goal, side="l", when=(0.,), what="pitch", span=(-34, 12)):
    """The hands are fixed (a handlebar, the floor): the upper body leans less until the arms are open enough. The same change is used for the whole movement."""
    f = e["fn"]
    def moved(p, d):
        P, q = f(p)
        if what == "pitch": P.pitch += d
        else: P.hip = tuple(np.array(P.hip, float) + A(0, 0, d))
        return P, q
    g = lambda d: max(angle(moved(p, d)[0], False, side) for p in when); xs = np.linspace(0, span[0], 60); ys = [g(x) for x in xs]; k = next((i for i, y in enumerate(ys) if y >= goal), int(np.argmax(ys))); d = float(xs[k]); e["fn"] = lambda p: moved(p, d); return d

BODY = dict(deadlift=169, kb_deadlift=169, rack_pull=169)
LEAN = dict(spin_seated=dict(goal=148), spin_standing=dict(goal=140), upright_bike_steady=dict(goal=148), upright_bike_intervals=dict(goal=140), db_row=dict(goal=165, side="r", span=(-16, 0)),
    air_bike_steady=dict(goal=152, when=(0., .25, .5, .75), span=(-7, 0)), air_bike_sprints=dict(goal=145, when=(0., .25, .5, .75), span=(-10, 0)), elliptical_forward=dict(goal=150, when=(0., .25, .5, .75), what="z", span=(-.09, 0)), elliptical_backward=dict(goal=150, when=(0., .25, .5, .75), what="z", span=(-.09, 0)))
def fit(e, log=bool(os.environ.get("LOG"))):
    """Called once for every exercise, after its machine was built."""
    i = e["id"]
    if i in ELBOW or i in KNEE: r = _stretch(e, KNEE.get(i) or ELBOW[i], i in KNEE); log and print(f"  {i:26s} path {r[0]:5.2f} to {r[1]:5.2f}")
    if i in BODY: _body(e, BODY[i])
    if i in LEAN: d = _lean(e, **LEAN[i]); log and print(f"  {i:26s} {LEAN[i].get('what', 'pitch')} {d:.3f}")
