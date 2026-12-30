from .parts import *

SP = (0, 1.16, -.78)
def _tower(m, x=-.82, z=-.55): m.stack(x, z)
@equip("shoulder_press", "Shoulder press machine", "Shoulders", "Push two handles above your head while sitting. The backrest supports you, so it is easier than using dumbbells.",
    ["Choose a light weight with the pin.", "Set the seat so the handles start at shoulder height or just above.", "Sit with your whole back on the pad and feet flat.", "Hold the handles with straight wrists."], "overhead press")
def _(m):
    built(m); seat(m); back(m, h=.78, up=.41); base(m, [((0, -.80), (0, .32)), ((-.82, -.55), (.44, -.55)), ((-.34, .32), (.34, .32))]); m.beam((0, .05, -.28), (0, 1.25, -.28), .08); m.beam((0, 1.16, -.28), (0, 1.16, -.80), .07); _tower(m)
    m.node("press", SP); g = lambda x, y, z: A(x, y, z) - A(*SP); m.beam((-.47, 0, 0), (.47, 0, 0), .06, to="press")
    for s in (1, -1): m.tube([g(s * .46, 1.16, -.78), g(s * .46, 1.08, -.20), g(s * .46, 1.09, .06), g(s * .42, 1.09, .10)], .024, "frame", "press", bend=.06); m.grip(g(s * .44, 1.09, .10), g(s * .27, 1.09, .10), to="press"); m.tube([g(s * .28, 1.09, .10), g(s * .245, 1.09, .10), g(s * .245, 1.09, .04)], .015, "frame", "press"); m.grip(g(s * .245, 1.09, .08), g(s * .245, 1.09, -.03), to="press")
@ex("shoulder_press_machine", "shoulder_press", "Overhead press", ["front_delts", "side_delts"], ["Hold the wide handles, palms forward.", "Breathe out and push straight up.", "Stop just before your elbows lock.", "Breathe in and lower slowly to shoulder height."],
    ["Arching the lower back.", "Lowering only halfway.", "Shrugging the shoulders to the ears."], second=["triceps"], bad="arch")
def _(p): R = rx(-34 * p); a = rot_about(SP, R, (.36, 1.09, .10)); P = sit(neck=0, shrug=.15 * p); P.arms(Arm(at=a, thumb=(-1, 0, 0), pole=(.9, -1, .25))); return P, {"press": (None, R), **stk("shoulder_press", .22 * p)}

LS = .525 + .461
@equip("lateral_raise", "Lateral raise machine", "Shoulders", "Lifts your arms out to the sides. It trains the side of the shoulder, which makes the shoulders look wider.",
    ["Choose a very light weight. This muscle is small.", "Set the seat so your shoulders are level with the turning points of the machine.", "Put your upper arms against the pads and hold the handles lightly.", "Keep your back on the pad."], "side raise")
def _(m):
    built(m); seat(m); back(m); base(m, [((0, -.42), (0, .30)), ((-.82, -.42), (.42, -.42))]); m.beam((0, .05, -.26), (0, LS + .10, -.26), .08); m.beam((-.24, LS, -.22), (.24, LS, -.22), .06); m.stack(-.82, -.42)
    for s, n in ((1, "arm_l"), (-1, "arm_r")): m.node(n, (s * .205, LS, .025)); m.cyl((0, 0, -.20), (0, 0, 1), .05, .06, "dark", n); m.beam((0, 0, -.17), (s * .10, -.10, -.14), .045, to=n); m.beam((s * .10, -.10, -.14), (s * .115, -.24, -.05), .04, to=n); m.box((s * .105, -.215, .03), (.055, .13, .20), "pad", .022, None, n); m.tube([(s * .115, -.25, .08), (s * .06, -.255, .30), (s * .0, -.255, .345)], .015, "frame", n, bend=.04); m.grip((s * .0, -.255, .28), (s * .0, -.255, .42), to=n)
    m.adjust("Shoulder lines up here", (.205, LS + .02, -.10), "note")
@ex("lateral_raise_machine", "lateral_raise", "Lateral raise", ["side_delts"], ["Start with your arms at your sides, elbows bent.", "Breathe out and push the pads out and up with your elbows.", "Stop at shoulder height.", "Breathe in and lower slowly."],
    ["Lifting above shoulder height.", "Shrugging the shoulders.", "Pushing with the hands."], second=["traps"], bad="shrug", reps="12-15", view=-15)
def _(p):
    a = 14 + 66 * p; P = sit(neck=0); t = np.radians(a); u = A(np.sin(t), -np.cos(t), 0); P.arms(Arm(u=u, f=A(0, 0, 1), thumb=-u, pole=(1, 0, 0))); return P, {"arm_l": (None, rz(a)), "arm_r": (None, rz(-a)), **stk("lateral_raise", .18 * p)}

@equip("rear_delt", "Rear delt machine", "Shoulders", "You sit facing the pad and open your arms backwards. It trains the back of the shoulder and improves posture.",
    ["Choose a very light weight.", "Sit facing the pad with your chest touching it.", "Set the seat so the handles are at shoulder height.", "Start with the handles close together in front of you."], "reverse pec deck reverse fly")
def _(m):
    built(m); seat(m, fwd=0); c, _r = frontpad(m, (0, .525, 0), 2, .36, .150, .26, .42); m.beam((0, .05, .55), (0, 1.72, .55), .085); m.beam((0, .90, c[2] + .05), (0, .90, .55), .055); base(m, [((0, -.24), (0, .62)), ((-.82, .55), (.36, .55)), ((-.26, -.24), (.26, -.24))]); m.stack(-.82, .55, yaw=180); m.beam((0, 1.70, .55), (0, 1.70, .02), .08)
    for s, n in ((1, "arm_l"), (-1, "arm_r")): m.node(n, (s * .205, LS, .025)); m.beam((s * .205, 1.66, .025), (0, 1.70, .025), .06); m.cyl((0, .66, 0), (0, 1, 0), .045, .10, "steel", n); m.tube([(0, .64, 0), (s * .10, .60, .30), (s * .10, .30, .60), (s * .035, .09, .60), (s * .015, .07, .60)], .022, "frame", n, bend=.08); m.grip((s * .0, .08, .60), (s * .0, -.08, .60), to=n)
@ex("reverse_fly_machine", "rear_delt", "Reverse fly", ["rear_delts"], ["Hold the handles with almost straight arms.", "Breathe out and open your arms out to the sides.", "Stop when your hands are in line with your shoulders.", "Breathe in and return slowly."],
    ["Shrugging the shoulders.", "Bending the elbows to turn it into a row.", "Lifting the chest off the pad."], second=["mid_back", "traps"], bad="shrug", reps="12-15", view=150)
def _(p):
    a = np.radians(4 + 80 * p); P = sit(feet=(.17, 0, .28), neck=-2, pitch=2, protract=-.1 - .6 * p); u = A(np.sin(a), 0, np.cos(a)); s0 = A(.205, LS, .025); P.arms(Arm(at=s0 + u * (REACH - .004), thumb=(0, 1, 0), pole=(np.cos(a) * 1., -.5, -np.sin(a)))); r = np.degrees(a); return P, {"arm_l": (None, ry(r)), "arm_r": (None, ry(-r)), **stk("rear_delt", .20 * p)}

PS = (.42, 1.10, -.80)
@equip("plate_shoulder_press", "Plate-loaded shoulder press", "Shoulders", "The same movement as the shoulder press machine, but with weight plates and a separate arm for each side.",
    ["Load the same plates on both sides.", "Set the seat so the handles start at shoulder height.", "Sit back with your whole back on the pad.", "Push the handles up a little to free them before the first rep."], "iso lateral overhead hammer strength")
def _(m):
    built(m); seat(m); back(m, h=.78, up=.41); base(m, [((0, -.90), (0, .32)), ((-.50, -.80), (.50, -.80)), ((-.34, .32), (.34, .32))]); m.beam((0, .05, -.28), (0, 1.20, -.28), .08); [m.beam((s * .42, .05, -.80), (s * .42, 1.08, -.80), .07) for s in (1, -1)]; m.beam((-.42, .60, -.80), (.42, .60, -.80), .06); m.beam((0, .60, -.80), (0, .60, -.30), .06)
    for s, n in ((1, "arm_l"), (-1, "arm_r")): p = A(s * PS[0], *PS[1:]); m.node(n, p); g = lambda x, y, z: A(s * x, y, z) - p; m.cyl((0, 0, 0), (1, 0, 0), .045, .10, "steel", n); m.tube([(0, 0, 0), g(.46, 1.09, -.25), g(.46, 1.09, .06), g(.42, 1.09, .10)], .026, "frame", n, bend=.06); m.grip(g(.44, 1.09, .10), g(.27, 1.09, .10), to=n); m.cyl(g(.60, 1.09, -.36), (1, 0, 0), .024, .24, "steel", n); m.plate(g(.55, 1.09, -.36), (s, 0, 0), .18, .04, n)
    m.adjust("Weight plates", (.62, 1.09, -.24), "note")
@ex("plate_shoulder_press_two", "plate_shoulder_press", "Overhead press", ["front_delts", "side_delts"], ["Hold both handles and press your back into the pad.", "Breathe out and push both arms up together.", "Stop just before your elbows lock.", "Breathe in and lower slowly."],
    ["Lifting the hips off the seat.", "Pushing one side faster than the other.", "Going down too fast."], second=["triceps"], bad="arch", level=2)
def _(p): R = rx(-33 * p); a = rot_about(PS, R, (.36, 1.09, .10)); P = sit(neck=0, shrug=.15 * p); P.arms(Arm(at=a, thumb=(-1, 0, 0), pole=(.9, -1, .25))); return P, {"arm_l": (None, R), "arm_r": (None, R)}
