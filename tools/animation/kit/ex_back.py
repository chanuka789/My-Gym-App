from .parts import *

# ------------------------------------------------------------------ lat pulldown
LH = (0, .50, 0); LP = (0, 2.12, .22)
@equip("lat_pulldown", "Lat pulldown", "Back", "You pull a bar down from above. It trains the wide back muscles and the arms, and prepares you for pull-ups.",
    ["Choose a light weight with the pin.", "Set the thigh pad so it presses lightly on your thighs. It stops you from lifting off the seat.", "Stand up to take the bar, then sit down with your arms straight.", "Feet flat on the floor and chest up."], "high pulley")
def _(m):
    built(m); seat(m, LH, d=.34, fwd=.02, adj=False); base(m, [((0, -.20), (0, .92)), ((-.36, .92), (.36, .92)), ((-.30, -.20), (.30, -.20))]); m.beam((0, .05, .52), (0, .60, .52), .07); m.stack(0, .92, 2.02, yaw=180)
    m.beam((0, 2.06, .92), (0, 2.18, .20), .08); m.pulley((0, 2.13, .22), (1, 0, 0), .06); m.node("thigh"); m.box((0, .655, .46), (.055, .20, .055), "steel", .008, None, "thigh"); m.beam((0, .665, .46), (0, .665, .26), .045, to="thigh"); [m.roller((s * .16, .655, .27), (1, 0, 0), .055, .20, to="thigh") for s in (1, -1)]
    m.knob((.04, .56, .52), (1, 0, 0)); m.adjust("Thigh pad height", (.10, .58, .50), "slide", "thigh", dist=.05)
    m.node("bar", optional=True); m.tube([(-.62, -.10, 0), (-.50, 0, 0), (.50, 0, 0), (.62, -.10, 0)], .015, "steel", "bar", bend=.05); [m.grip((s * .34, 0, 0), (s * .52, -.012, 0), .017, "bar") for s in (1, -1)]; m.cyl((0, .03, 0), (0, 1, 0), .012, .06, "steel", "bar", 10)
    m.node("vbar", optional=True); m.tube([(0, .10, 0), (.0, .04, 0)], .012, "steel", "vbar"); [m.tube([(0, .06, 0), (s * .06, -.0, -.06), (s * .06, -.0, .06), (0, .06, 0)], .009, "steel", "vbar", 8, bend=.02) or m.grip((s * .06, 0, -.055), (s * .06, 0, .055), .016, "vbar") for s in (1, -1)]
    m.node("sbar", optional=True); m.cyl((0, 0, 0), (1, 0, 0), .0145, .52, "steel", "sbar", 14); [m.grip((s * .10, 0, 0), (s * .25, 0, 0), .0165, "sbar") for s in (1, -1)]; m.cyl((0, .03, 0), (0, 1, 0), .012, .06, "steel", "sbar", 10); m.cable("cable", (0, 1.6, .2), LP)
def _pull(q, node, x, thumb, pole, y0, y1, z0=.13, z1=.20, lean=(-3, -14), top=.05):
    P = sit(LH, lerp(*lean, q), (.17, 0, .30), neck=lerp(-10, 4, q)); a = lerp((x, y0, z0), (x, y1, z1), q); P.arms(Arm(at=a, thumb=thumb, pole=pole)); P.shrug = .5 * (1 - q); c = A(0, a[1], a[2]); return P, {node: (c, None), "cable": (c + A(0, top, 0), LP), **stk("lat_pulldown", y0 - a[1])}
@ex("pulldown_wide", "lat_pulldown", "Wide-grip pulldown", ["lats"], ["Hold the bar wider than your shoulders, palms forward.", "Lean back a little and lift your chest.", "Breathe out and pull the bar to your upper chest, driving the elbows down.", "Breathe in and let it rise slowly until your arms are straight."],
    ["Pulling the bar behind the neck. This can hurt the shoulder.", "Swinging your body back to move the weight.", "Letting the bar fly up."], second=["mid_back", "biceps"], bad="swing")
def _(p): return _pull(p, "bar", .43, (-1, .12, 0), (.55, -1, -.05), 1.50, 1.06)
@ex("pulldown_close", "lat_pulldown", "Close-grip pulldown", ["lats", "mid_back"], ["Use the V-shaped handle with your palms facing each other.", "Keep your chest up.", "Breathe out and pull the handle to your upper chest.", "Return slowly until you feel a stretch in your back."],
    ["Rounding the back at the bottom.", "Pulling only with the arms.", "Leaning back too far."], second=["biceps"], bad="round")
def _(p): return _pull(p, "vbar", .06, (0, .0, -1), (.45, -1, .15), 1.585, 1.10, .14, .22, top=.10)
@ex("pulldown_under", "lat_pulldown", "Underhand pulldown", ["lats", "biceps"], ["Hold the straight bar at shoulder width, palms facing you.", "Breathe out and pull the bar to your upper chest.", "Keep the elbows close to your body.", "Return slowly to straight arms."],
    ["Bending the wrists.", "Lifting the shoulders at the bottom.", "Using a weight so heavy that you swing."], second=["mid_back"], bad="shrug")
def _(p): return _pull(p, "sbar", .19, (1, 0, 0), (.25, -1, .1), 1.555, 1.06)

# ------------------------------------------------------------------ seated cable row
RH = (0, .46, 0); RP = (0, .62, 1.12)
@equip("cable_row", "Seated cable row", "Back", "You sit and pull a handle to your stomach. It trains the middle of the back and helps your posture.",
    ["Choose a light weight with the pin.", "Put your feet on the foot plates with your knees slightly bent.", "Take the handle with a straight back. Bend your knees to reach it, not your spine.", "Sit tall before the first rep."], "low row")
def _(m):
    built(m); m.box((0, .46 - SH - .035, .02), (.34, .07, .62), "pad", .03); m.beam((0, .05, -.10), (0, .29, -.10), .07); m.beam((0, .27, -.20), (0, .27, 1.05), .07); base(m, [((-.26, -.10), (.26, -.10)), ((0, .95), (0, 1.36))]); m.beam((0, .05, 1.05), (0, .72, 1.05), .07); m.pulley((0, .62, 1.115), (1, 0, 0)); m.stack(0, 1.36, 1.55, yaw=180)
    for s in (1, -1): R = rx(-68); m.box((s * .17, .27, .815), (.17, .02, .30), "dark", .008, R); m.beam((s * .17, .24, .84), (0, .24, 1.0), .045)
    m.node("vbar", optional=True); m.tube([(0, 0, .11), (0, 0, .05)], .012, "steel", "vbar"); [m.tube([(0, 0, .06), (s * .055, -.055, 0), (s * .055, .055, 0), (0, 0, .06)], .009, "steel", "vbar", 8, bend=.02) or m.grip((s * .055, -.05, 0), (s * .055, .05, 0), .016, "vbar") for s in (1, -1)]
    m.node("bar", optional=True); m.cyl((0, 0, 0), (1, 0, 0), .0145, .96, "steel", "bar", 14); [m.grip((s * .27, 0, 0), (s * .44, 0, 0), .0165, "bar") for s in (1, -1)]; m.cyl((0, 0, .03), (0, 0, 1), .012, .06, "steel", "bar", 10); m.cable("cable", (0, .7, .6), RP)
def _row(q, node, x, thumb, pole, z0, z1, y0, y1, hook):
    P = Pose(hip=RH, pitch=lerp(9, -6, q), flex=lerp(5, -3, q), neck=lerp(-10, 2, q), protract=.7 * (1 - q) - .6 * q).legs(Leg(at=(.17, .275, .795), toe=(.08, 1, .40), up=(0, .37, -.93), pole=(.12, 1, .1)))
    a = lerp((x, y0, z0), (x, y1, z1), q); P.arms(Arm(at=a, thumb=thumb, pole=pole)); c = A(0, a[1], a[2]); return P, {node: (c, None), "cable": (c + A(0, 0, hook), RP), **stk("cable_row", z0 - a[2])}
@ex("row_close", "cable_row", "Close-grip row", ["mid_back", "lats"], ["Start with straight arms and a tall chest.", "Breathe out and pull the handle to your stomach.", "Squeeze your shoulder blades together for 1 second.", "Breathe in and let the arms go straight slowly."],
    ["Rounding the back when you reach forward.", "Swinging the body like a boat.", "Lifting the shoulders."], second=["biceps", "rear_delts"], bad="round", view=-60)
def _(p): return _row(p, "vbar", .055, (0, 1, 0), (.35, -1, -.5), .64, .235, .82, .66, .11)
@ex("row_wide", "cable_row", "Wide-grip row", ["mid_back", "rear_delts"], ["Use the straight bar with a wide grip, palms down.", "Breathe out and pull the bar to the lower part of your chest.", "Let your elbows travel out to the sides.", "Return slowly with control."],
    ["Pulling with a bent wrist.", "Leaning back too far.", "Dropping the chest."], second=["lats", "biceps"], bad="swing", view=-60)
def _(p): return _row(p, "bar", .35, (-1, 0, 0), (1, -.25, -.4), .56, .235, .88, .80, .06)

# ------------------------------------------------------------------ plate loaded row
PP = (.30, 1.66, .44)
@equip("plate_row", "Plate-loaded row", "Back", "A rowing machine with a chest pad and weight plates. The pad supports you, so your lower back can relax.",
    ["Load the same plates on both sides.", "Set the seat so the handles line up with your chest when your arms are straight.", "Set the chest pad so you can just reach the handles with your fingertips.", "Keep your chest on the pad during the whole set."], "iso lateral row hammer strength")
def _(m):
    built(m); seat(m, fwd=0); c, _r = frontpad(m, (0, .525, 0), 4, .33, .150, .26, .34); m.beam((0, .80, c[2] + .05), (0, .80, .92), .055); m.beam((0, .05, .92), (0, 1.70, .92), .085); base(m, [((0, -.20), (0, 1.12)), ((-.45, .92), (.45, .92)), ((-.26, -.20), (.26, -.20))]); m.beam((-.34, 1.68, .88), (.34, 1.68, .88), .075); [m.beam((s * .30, 1.68, .88), (s * .30, 1.68, .40), .06) for s in (1, -1)]; m.adjust("Chest pad distance", (.16, .92, c[2]), "note")
    for s, n in ((1, "arm_l"), (-1, "arm_r")):
        p = A(s * PP[0], *PP[1:]); m.node(n, p); g = lambda x, y, z: A(s * x, y, z) - p; m.cyl((0, 0, 0), (1, 0, 0), .045, .11, "steel", n); m.tube([(0, 0, 0), g(.42, 1.40, .60), g(.42, .96, .68), g(.40, .80, .61), g(.30, .80, .60)], .026, "frame", n, bend=.10); m.grip(g(.255, .74, .60), g(.255, .87, .60), to=n); m.tube([g(.31, .80, .60), g(.255, .80, .60)], .015, "frame", n); m.cyl(g(.56, 1.20, .64), (1, 0, 0), .024, .24, "steel", n); m.plate(g(.52, 1.20, .64), (s, 0, 0), .16, .04, n)
    m.adjust("Weight plates", (.58, 1.20, .56), "note")
def _prow(l, r):
    P = sit(pitch=4, protract=0, neck=-2); parts = {}
    for q, sg, n in ((l, 1, "arm_l"), (r, -1, "arm_r")): c = A(sg * PP[0], *PP[1:]); R = rx(24 * q); setattr(P, "L" if sg > 0 else "R", Arm(at=rot_about(c, R, (sg * .255, .805, .60)), thumb=R @ A(0, 1, 0), pole=(sg * .4, -1, -.3))); parts[n] = (None, R)
    P.protract = .6 - max(l, r); return P, parts
@ex("plate_row_two", "plate_row", "Two-arm row", ["mid_back", "lats"], ["Press your chest lightly into the pad.", "Breathe out and pull both handles back beside your body.", "Squeeze your shoulder blades together for 1 second.", "Breathe in and return slowly."],
    ["Lifting the chest off the pad.", "Shrugging the shoulders.", "Letting the plates bang at the bottom."], second=["biceps", "rear_delts"], bad="shrug", view=-125)
def _(p): return _prow(p, p)
@ex("plate_row_one", "plate_row", "One-arm row", ["lats", "mid_back"], ["Hold the other handle or the pad to stay steady.", "Breathe out and pull one handle back.", "Keep both shoulders level.", "Finish the set, then change arms."],
    ["Turning the body with the pull.", "Pulling the elbow out to the side.", "Doing fewer reps on one side."], second=["biceps"], bad="twist", reps="10 each arm", level=2, view=-125)
def _(p): return _prow(p, -.30)   # the other arm rests at the start position

# ------------------------------------------------------------------ chest supported T-bar row
TH, TP = (0, .985, -.12), (0, .34, 1.18)
@equip("tbar_row", "Chest-supported T-bar row", "Back", "You lie on an angled pad and pull a loaded arm up. Your lower back is supported, so you can focus on the upper back.",
    ["Load one small plate first.", "Set the foot plate so the top edge of the pad meets your upper chest, just below the collarbones.", "Stand on the foot plates and lean your chest on the pad.", "Take the handles with straight arms and unlock the lever."], "t bar")
def _(m):
    built(m); c, R = frontpad(m, TH, 48, .30, .155, .26, .50); m.beam(c + R @ A(0, -.05, .06), (0, .42, .50), .07); m.beam((0, .05, .36), (0, .55, .42), .07); base(m, [((0, -.35), (0, 1.25)), ((-.34, -.30), (.34, -.30)), ((-.28, 1.20), (.28, 1.20))]); m.beam((0, .05, 1.18), (0, .34, 1.18), .07); m.node("foot"); m.box((0, .055, -.12), (.46, .02, .30), "dark", .006, None, "foot"); m.adjust("Foot plate height", (.25, .08, -.10), "slide", "foot", dist=.04)
    m.node("lever", TP); g = lambda x, y, z: A(x, y, z) - A(*TP); m.cyl((0, 0, 0), (1, 0, 0), .04, .16, "steel", "lever"); m.beam((0, 0, 0), g(0, .50, .74), .055, to="lever"); m.tube([g(0, .50, .76), g(.33, .56, .62), g(.33, .665, .24), g(.25, .665, .24)], .020, "frame", "lever", bend=.05); m.tube([g(0, .50, .76), g(-.33, .56, .62), g(-.33, .665, .24), g(-.25, .665, .24)], .020, "frame", "lever", bend=.05)
    for s in (1, -1): m.grip(g(s * .245, .665, .16), g(s * .245, .665, .31), to="lever")
    m.cyl(g(0, .58, .84), (0, 1, .15), .024, .20, "steel", "lever"); m.cyl(g(0, .575, .84), (0, 1, .15), .16, .045, "plate", "lever", 32); m.adjust("Weight plate", (.18, .60, .86), "note")
@ex("tbar_row_supported", "tbar_row", "T-bar row", ["mid_back", "lats"], ["Let your arms hang straight, chest on the pad.", "Breathe out and pull the handles up beside your chest.", "Squeeze your shoulder blades together for 1 second.", "Breathe in and lower slowly to straight arms."],
    ["Lifting the chest off the pad to help.", "Pulling with short, fast jerks.", "Lifting the head up. Look at the floor in front of you."], second=["rear_delts", "biceps"], bad="neck", level=2, view=-62)
def _(p):
    R = rx(23 * p); a = rot_about(TP, R, (.245, .665, .235)); P = Pose(hip=TH, pitch=48, neck=-18, protract=.5 - p).legs(Leg(at=(.13, .066, -.14), toe=(.1, 0, 1), pole=(.1, 0, 1))); P.arms(Arm(at=a, thumb=R @ A(0, .1, 1), pole=(.5, .5, -1))); return P, {"lever": (None, R)}

# ------------------------------------------------------------------ assisted pull-up and dip
@equip("assisted_pullup", "Assisted pull-up and dip", "Back", "The knee pad pushes you up, so pull-ups and dips become easier. More weight on the stack means more help.",
    ["Remember: a heavier weight makes it easier. Start with about half of your body weight.", "Step up on the foot rests first, hold the handles, then put one knee at a time on the pad.", "Keep your body straight and your stomach tight.", "To finish, step back to the foot rests before you let go."], "gravitron")
def _(m):
    built(m); base(m, [((-.42, -.45), (-.42, .55)), ((.42, -.45), (.42, .55)), ((-.42, .55), (.42, .55))]); [m.beam((s * .42, .05, .48), (s * .42, 2.24, .30), .075) for s in (1, -1)]; m.beam((-.42, 1.45, .36), (.42, 1.45, .36), .06); m.stack(0, .66, 1.62, yaw=180); m.beam((-.46, 2.24, .30), (.46, 2.24, .30), .07)
    for s in (1, -1): m.tube([(s * .30, 2.24, .30), (s * .30, 2.24, .02), (s * .50, 2.21, -.02), (s * .62, 2.17, -.02)], .017, "frame", bend=.06); m.grip((s * .43, 2.222, -.016), (s * .60, 2.176, -.02)); m.tube([(s * .42, 1.16, .39), (s * .30, 1.18, .24), (s * .30, 1.18, -.10)], .020, "frame", bend=.06); m.grip((s * .30, 1.18, -.08), (s * .30, 1.18, .10), .018); m.box((s * .42, .34, -.12), (.16, .03, .22), "dark", .008); m.beam((s * .42, .05, -.12), (s * .42, .33, -.12), .05)
    m.node("knee"); m.box((0, -.035, -.02), (.42, .07, .34), "pad", .03, None, "knee"); m.beam((0, -.08, .02), (0, -.08, .50), .06, to="knee"); m.box((0, -.08, .50), (.24, .12, .08), "dark", .01, None, "knee")
def _as(y, a0, thumb, pole, q, lift, **k): P = Pose(hip=(0, y, 0), **k); P.legs(Leg(t=(.10, -1, .04), c=(0, -.10, -1), **KNEEL)); P.arms(Arm(at=a0, thumb=thumb, pole=pole)); return P, {"knee": ((0, y - .4185 - .065, .02), None), **stk("assisted_pullup", lift)}
@ex("assisted_pull_up", "assisted_pullup", "Assisted pull-up", ["lats"], ["Hold the wide handles with straight arms.", "Breathe out and pull your chest up towards the bar.", "Drive your elbows down and back.", "Breathe in and lower slowly until your arms are straight."],
    ["Stopping halfway down.", "Pushing the chin forward to reach the bar.", "Jumping off the pad at the end."], second=["biceps", "mid_back"], bad="half", reps="8-10", rest=90, view=145)
def _(p): return _as(1.105 + .32 * p, (.50, 2.203, -.018), (-1, .25, 0), (.8, -1, .1), p,   .32 * (1 - p), pitch=-6 * p, neck=-12, shrug=.6 * (1 - p))
@ex("assisted_dip", "assisted_pullup", "Assisted dip", ["triceps", "chest"], ["Hold the lower handles and straighten your arms.", "Breathe in and lower until your elbows are at about 90 degrees.", "Breathe out and push back up.", "Keep your shoulders away from your ears."],
    ["Going too deep. Stop at 90 degrees.", "Letting the elbows open wide.", "Shrugging at the top."], second=["front_delts"], bad="shrug", reps="8-10", rest=90, view=145)
def _(p): return _as(.965 + .245 * p, (.30, 1.18, .02), (0, 0, 1), (.35, .15, -1), p, .245 * (1 - p), pitch=lerp(17, 5, p), neck=-8)

# ------------------------------------------------------------------ pull-up bar
@equip("pullup_bar", "Pull-up bar", "Back", "Only your body weight. Start by hanging. When you can hang for 30 seconds, begin slow pull-ups.",
    ["Use a step or a box to reach the bar.", "Wrap your thumbs around the bar.", "Check that the floor is clear before you come down.", "Step down. Don’t jump."], "chin up bar bodyweight")
def _(m):
    built(m); base(m, [((-.62, -.55), (-.62, .55)), ((.62, -.55), (.62, .55)), ((-.62, -.0), (.62, .0))]); [m.beam((s * .62, .05, 0), (s * .62, 2.28, 0), .08) for s in (1, -1)]; m.cyl((0, 2.24, 0), (1, 0, 0), .017, 1.22, "steel"); [m.beam((s * .62, .05, .45), (s * .62, .62, .02), .05) for s in (1, -1)]
def _hang(y, x, thumb, pole, **k): P = Pose(hip=(0, y, -.02), **k); P.legs(Leg(**HANG)); P.arms(Arm(at=(x, 2.24, 0), thumb=thumb, pole=pole)); return P, {}
@ex("dead_hang", "pullup_bar", "Dead hang", ["forearms", "lats"], ["Hold the bar at shoulder width.", "Lift your feet and hang with straight arms.", "Pull your shoulders slightly away from your ears.", "Breathe slowly. Step down before your grip fails."],
    ["Holding your breath.", "Swinging your legs.", "Dropping from the bar."], second=["traps"], kind="hold", bad="shrug", sets=3, reps="20-30 s", rest=60, unit_="time")
def _(p): return _hang(1.056 + .012 * p, .225, (-1, 0, 0), (1, 0, -.4), shrug=.75 - .35 * p)
@ex("pull_up", "pullup_bar", "Pull-up", ["lats"], ["Hold the bar wider than your shoulders, palms forward.", "Breathe out and pull until your chin is above the bar.", "Lower slowly for 3 seconds."],
    ["Kicking the legs to go up.", "Stopping halfway down.", "Pushing the head forward."], second=["biceps", "mid_back", "abs"], bad="half", level=3, reps="3-8", rest=120, tempo=(1.4, .3, 2.6, .4), unit_="body")
def _(p): return _hang(1.098 + .472 * p, .38, (-1, 0, 0), (.8, -1, .1), pitch=-7 * p, neck=-10, shrug=.5 * (1 - p))
@ex("chin_up", "pullup_bar", "Chin-up", ["lats", "biceps"], ["Hold the bar at shoulder width, palms facing you.", "Breathe out and pull your chest to the bar.", "Keep your elbows close.", "Lower slowly until your arms are straight."],
    ["Half reps.", "Swinging the body.", "Shrugging at the top."], second=["mid_back"], bad="swing", level=3, reps="3-8", rest=120, tempo=(1.4, .3, 2.6, .4), unit_="body")
def _(p): return _hang(1.066 + .529 * p, .20, (1, 0, 0), (.25, -1, .35), pitch=-9 * p, neck=-10, shrug=.5 * (1 - p))

# ------------------------------------------------------------------ pullover machine
OH = (0, .56, 0); OS = (0, .56 + .461, .025)
@equip("pullover", "Pullover machine", "Back", "Your upper arms push pads from above your head down to your sides. It trains the wide back muscles without tiring the arms.",
    ["Choose a light weight with the pin.", "Set the seat so your shoulders line up with the turning point of the machine.", "Fasten the seat belt if there is one.", "Use the foot bar to bring the arm pads closer, if your machine has it."], "nautilus lat pullover")
def _(m):
    built(m); seat(m, OH); back(m, OH, 0, .62, up=.34); base(m, [((0, -.42), (0, .42)), ((-.80, -.42), (.46, -.42))]); m.beam((0, .05, -.26), (0, .95, -.26), .08); m.stack(-.80, -.42); [m.beam((s * .42, .05, -.42), (s * .42, OS[1] + .05, -.12), .06) or m.beam((s * .42, OS[1] + .04, -.14), (s * .42, OS[1], .03), .06) for s in (1, -1)]
    m.node("arm", OS); y = -.252
    for s in (1, -1): m.cyl((s * .40, 0, 0), (1, 0, 0), .06, .06, "dark", "arm"); m.beam((s * .37, 0, 0), (s * .37, y, .0), .05, to="arm"); m.box((s * .24, y + .04, -.085), (.17, .17, .06), "pad", .025, None, "arm"); m.beam((s * .37, y, -.03), (s * .25, y, -.11), .035, to="arm"); m.tube([(s * .37, y, 0), (s * .37, y - .12, .30), (s * .12, y - .12, .345)], .017, "frame", "arm", bend=.06)
    m.grip((-.27, y - .12, .328), (.27, y - .12, .328), to="arm"); m.adjust("Shoulder lines up here", (.46, OS[1], .03), "note")
@ex("pullover_machine", "pullover", "Pullover", ["lats"], ["Start with your elbows on the pads above your head.", "Breathe out and push down with your elbows, not your hands.", "Stop when your arms are beside your body.", "Breathe in and let the arms rise slowly."],
    ["Pulling with the hands.", "Lifting your lower back off the pad.", "Starting further back than your shoulders like."], second=["chest", "triceps"], bad="arch", level=2, view=-55)
def _(p):
    a = lerp(150, 22, p); P = sit(OH, 0, (.17, 0, .42), neck=0, shrug=.3 * (1 - p)); R = rx(-a); off = R @ A(0, -.252 - .12, .328); u = R @ A(.06, -1, 0); f = unit(R @ A(-.02, -.12 - .02, .27)); P.arms(Arm(u=u, f=f, thumb=(-1, 0, 0))); return P, {"arm": (None, R), **stk("pullover", .25 * p)}

# ------------------------------------------------------------------ back extension
EH = (0, .98, .05); LD = unit((0, -.72, -.70)); NF = unit((0, -.70, .72))
@equip("back_extension", "Back extension bench", "Back", "You bend at the hips and lift your body back to a straight line. It trains the lower back, glutes and hamstrings.",
    ["Set the hip pad just below your hip bones, so you can bend freely.", "Put your heels under the rollers and stand on the foot plate.", "Cross your arms on your chest.", "Start without extra weight."], "roman chair hyperextension")
def _(m):
    built(m); c = A(*EH) + LD * .115 + NF * .155; R = rx(44); m.node("hip"); [m.box(c + A(s * .10, 0, 0), (.17, .24, .08), "pad", .03, R, "hip") for s in (1, -1)]; m.beam(c + NF * .04, (0, .48, .06), .06, to="hip"); m.beam((0, .05, .18), (0, .62, .10), .07); an = A(*EH) + LD * .852; m.beam((0, .30, .14), an + LD * .02 + NF * .02, .06)
    base(m, [((0, -.95), (0, .50)), ((-.32, .50), (.32, .50)), ((-.32, -.90), (.32, -.90))]); m.beam((0, .05, -.55), an + LD * .05, .06); m.box(an + LD * .096 + NF * .03, (.44, .02, .24), "dark", .006, rx(44 + 90 - 88)); [m.roller(an + A(s * .13, 0, 0) - NF * .115 - LD * .02, (1, 0, 0), .05, .17) for s in (1, -1)]; m.beam(an - NF * .115 - LD * .02, an + LD * .06, .03); m.adjust("Hip pad height", c + A(.20, .05, 0), "slide", "hip", axis=-LD, dist=.05)
    [m.tube([(s * .24, .62, .16), (s * .24, .86, .44)], .016, "black") for s in (1, -1)]
@ex("back_extension_45", "back_extension", "Back extension", ["lower_back", "glutes"], ["Start with your body in one straight line.", "Breathe in and bend slowly at the hips.", "Go down until you feel a light stretch behind your thighs.", "Breathe out and lift back to the straight line. Stop there."],
    ["Lifting too high and bending backwards.", "Rounding the back.", "Moving fast or swinging."], second=["hamstrings"], bad="round", reps="10-15", rest=60, view=-65, unit_="body")
def _(p): P = Pose(hip=EH, pitch=lerp(100, 45, p), flex=lerp(12, 0, p), neck=lerp(-10, -14, p)); P.legs(Leg(t=LD + A(.05, 0, 0), c=LD + A(.03, 0, 0), toe=NF + A(.08, 0, 0), up=-LD)); return crossed(P), {}
