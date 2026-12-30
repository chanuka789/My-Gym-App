from .parts import *

# ------------------------------------------------------------------ pec deck
@equip("pec_deck", "Pec deck", "Chest", "Brings your arms together in front of you. It trains the chest without needing balance, so it is a good first chest machine.",
    ["Pull the yellow pin out of the weight stack and push it in at a light weight.", "Set the seat so your upper arms are level with your shoulders, or slightly lower.", "Sit with your head, back and hips on the pad and both feet flat on the floor.", "Put your forearms on the pads and hold the handles lightly."], "butterfly chest fly pec fly")
def _(m):
    built(m); seat(m); back(m); base(m, [((0, -.30), (0, .30)), ((-.86, -.30), (.42, -.30))]); m.beam((0, .05, -.24), (0, 1.12, -.24), .075); m.beam((0, .36, -.24), (0, .36, .02), .06); m.stack(-.86, -.30)
    y = .525 + .461
    for s, n in ((1, "arm_l"), (-1, "arm_r")):
        px, pz = s * .205, .025; m.node(n, (px, 0, pz)); r = s * .252; f = .078
        m.box((r, y + .10, f + .018), (.15, .30, .065), "pad", .028, None, n); m.box((r, y + .10, f + .062), (.12, .24, .018), "frame", .006, None, n)
        m.beam((0, .36, 0), (r * .92, y - .15, f + .07), .05, to=n); m.beam((r * .92, y - .17, f + .07), (r, y + .27, f + .075), .042, to=n); m.tube([(r, y + .25, f + .075), (r, y + .345, f + .06), (r, y + .352, .035)], .014, "black", n, bend=.04); m.grip((r - .055, y + .352, .035), (r + .055, y + .352, .035), to=n)
        m.beam((px, .30, pz), (px, .38, pz), .07); m.beam((px, .33, pz), (0, .33, -.24), .05)
    m.adjust("Start position of the arms", (.46, .75, .09), "note")
def _fly(l, r):
    P = sit(neck=2); parts = stk("pec_deck", .22 * max(l, r))
    for q, sg, n in ((l, 1, "arm_l"), (r, -1, "arm_r")):
        a = np.radians(-6 + 84 * q); u = A(sg * np.cos(a), -.03, np.sin(a)); arm = Arm(u=u, f=A(0, 1, 0), k=(0, 1, 0), thumb=-u * A(1, 0, 1)); setattr(P, "L" if sg > 0 else "R", arm); parts[n] = (None, ry(-sg * np.degrees(a)))
    P.protract = .3 * max(l, r); return P, parts
@ex("pec_deck_fly", "pec_deck", "Chest fly", ["chest"], ["Breathe out and bring the pads together in front of your chest.", "Hold for 1 second and squeeze your chest.", "Breathe in and open slowly for 2 to 3 seconds.", "Stop when your upper arms are in line with your body."],
    ["Opening too far back. This strains the front of the shoulder.", "Pushing with the hands instead of the forearms.", "Letting the weights crash down between reps."], second=["front_delts"], bad="over", reps="12-15")
def _(p): return _fly(p, p)
@ex("pec_deck_one_arm", "pec_deck", "One-arm fly", ["chest"], ["Keep the resting arm still on its pad and brace your stomach.", "Breathe out and bring one pad to the middle of your chest.", "Return slowly. Finish all reps, then change arms."],
    ["Turning your body to help the arm.", "Using the same weight as with two arms. Start much lighter.", "Rushing the way back."], second=["front_delts", "obliques"], bad="twist", reps="10-12 each arm", level=2)
def _(p): return _fly(p, 0)

# ------------------------------------------------------------------ selectorised chest press
CP = (0, 1.74, .30)
@equip("chest_press", "Seated chest press", "Chest", "Push the handles forward while sitting. It trains the same muscles as a push-up, with a weight you can choose exactly.",
    ["Choose a light weight with the pin.", "Set the seat so the handles are level with the middle or lower half of your chest.", "Sit back so your head, upper back and hips touch the pad.", "Feet flat on the floor. Start with the handles just in front of your chest, not behind it."], "vertical press machine")
def _(m):
    built(m); seat(m); back(m); base(m, [((0, -.42), (0, .30)), ((-.80, -.42), (.40, -.42)), ((-.36, .30), (.36, .30))]); m.beam((0, .05, -.30), (0, 1.74, -.30), .085); m.beam((0, 1.74, -.34), (0, 1.74, .33), .085); m.beam((0, 1.44, -.30), (0, 1.72, -.02), .06); m.stack(-.80, -.42, 1.62)
    m.node("press", CP); m.cyl((0, 0, 0), (1, 0, 0), .045, .20, "steel", "press")
    for s in (1, -1):
        g = lambda x, y, z: A(x, y, z) - A(*CP); m.tube([(s * .06, 0, 0), g(s * .33, 1.70, .29), g(s * .45, 1.42, .245), g(s * .43, .93, .165)], .026, "frame", "press", bend=.12); m.tube([g(s * .43, .99, .155), g(s * .43, .885, .21), g(s * .36, .885, .21)], .017, "frame", "press", bend=.03); m.grip(g(s * .37, .885, .21), g(s * .235, .885, .21), to="press"); m.tube([g(s * .245, .885, .21), g(s * .215, .885, .22), g(s * .215, .885, .275), g(s * .215, .93, .275)], .015, "frame", "press", bend=.02); m.grip(g(s * .215, .90, .275), g(s * .215, 1.02, .275), to="press")
    m.adjust("Start position", (.10, 1.74, .30), "note")
def _cpress(q, at0, thumb, pole, one=False):
    R = rx(-22 * q); a = rot_about(CP, R, at0); P = sit(neck=1, protract=.35 * q); P.arms(Arm(at=a, thumb=R @ A(*thumb), pole=pole)); return P, {"press": (None, R), **stk("chest_press", .20 * q)}
@ex("chest_press_wide", "chest_press", "Wide-grip press", ["chest"], ["Hold the horizontal handles with your wrists straight.", "Breathe out and push until your arms are almost straight.", "Pause, but don’t lock the elbows.", "Breathe in and return slowly until you feel a light stretch."],
    ["Lifting the shoulders towards the ears.", "Bending the wrists back.", "Lifting your back off the pad to push more weight."], second=["front_delts", "triceps"], bad="shrug")
def _(p): return _cpress(p, (.30, .885, .21), (-1, 0, 0), (1, -.55, -.35))
@ex("chest_press_neutral", "chest_press", "Neutral-grip press", ["chest", "triceps"], ["Hold the vertical handles with your palms facing each other.", "Keep your elbows close to your sides.", "Breathe out and push forward.", "Breathe in and return slowly."],
    ["Letting the elbows open wide.", "Stopping halfway. Use the full movement.", "Pushing the head forward."], second=["front_delts"], bad="half")
def _(p): return _cpress(p, (.215, .962, .275), (0, 1, 0), (.35, -1, -.2))

# ------------------------------------------------------------------ incline machine
IP = (0, 1.80, -.26)
@equip("incline_press", "Incline chest press machine", "Chest", "Pushes up and forward at an angle. It trains the upper part of the chest and the front of the shoulders.",
    ["Choose a light weight with the pin.", "Set the seat so the handles start level with the top of your chest, just below the collarbones.", "Keep your head and back on the angled pad.", "Feet flat on the floor, wrists straight."], "upper chest press")
def _(m):
    built(m); h = (0, .50, 0); seat(m, h, fwd=.08); back(m, h, -28, .74); base(m, [((0, -.72), (0, .34)), ((-.82, -.60), (.42, -.60)), ((-.34, .34), (.34, .34))]); m.beam((0, .05, -.50), (0, 1.84, -.50), .08); m.beam((0, 1.80, -.50), (0, 1.80, -.23), .08); m.beam((0, .62, -.50), (0, .70, -.27), .06); m.stack(-.82, -.60)
    m.node("press", IP); m.cyl((0, 0, 0), (1, 0, 0), .045, .20, "steel", "press")
    for s in (1, -1):
        g = lambda x, y, z: A(x, y, z) - A(*IP); m.tube([(s * .06, 0, 0), g(s * .36, 1.77, -.24), g(s * .49, 1.50, -.12), g(s * .47, 1.10, .035), g(s * .40, 1.10, .04)], .025, "frame", "press", bend=.09); m.grip(g(s * .43, 1.10, .04), g(s * .24, 1.10, .04), to="press")
@ex("incline_press_machine", "incline_press", "Incline press", ["chest", "front_delts"], ["Hold the handles a little wider than your shoulders.", "Breathe out and push up along the angle of the machine.", "Stop just before your elbows lock.", "Breathe in and lower slowly to the top of your chest."],
    ["Arching the lower back off the pad.", "Setting the seat too low, so the handles start at your neck.", "Dropping the weight fast."], second=["triceps"], bad="arch")
def _(p):
    R = rx(-24 * p); a = rot_about(IP, R, (.32, 1.10, .04)); P = sit((0, .50, 0), -28, (.18, 0, .43), neck=8, protract=.25 * p); P.arms(Arm(at=a, thumb=(-1, 0, 0), pole=(1, -.8, -.1))); return P, {"press": (None, R), **stk("incline_press", .20 * p)}

# ------------------------------------------------------------------ plate loaded press
@equip("plate_press", "Plate-loaded chest press", "Chest", "Two separate arms with weight plates. Each side works alone, so a stronger arm can’t help the weaker one.",
    ["Load the same plates on both sides. Start with a small plate on each side.", "Push each plate fully onto its post and add a clip if there is one.", "Set the seat so the handles are level with the middle of your chest.", "Sit back with your whole back on the pad."], "iso lateral hammer strength")
def _(m):
    built(m); seat(m); back(m); base(m, [((0, -.55), (0, .30)), ((-.55, -.55), (.55, -.55)), ((-.36, .30), (.36, .30))]); m.beam((0, .05, -.45), (0, 1.78, -.45), .085); m.beam((-.34, 1.76, -.40), (.34, 1.76, -.40), .075)
    for s, n in ((1, "arm_l"), (-1, "arm_r")):
        c = (s * .30, 1.76, .26); m.node(n, c); g = lambda x, y, z: A(s * x, y, z) - A(*c); m.beam((s * .30, 1.76, -.42), c, .06); m.cyl((0, 0, 0), (1, 0, 0), .045, .11, "steel", n)
        m.tube([(0, 0, 0), g(.40, 1.70, .26), g(.47, 1.46, .245), g(.46, .90, .20), g(.40, .90, .21)], .027, "frame", n, bend=.12); m.grip(g(.43, .90, .21), g(.235, .90, .21), to=n); m.beam(g(.47, 1.44, .245), g(.47, 1.40, .37), .045, to=n); m.cyl(g(.60, 1.40, .37), (1, 0, 0), .024, .24, "steel", n); m.plate(g(.555, 1.40, .37), (s, 0, 0), .16, .04, n)
    m.adjust("Weight plates", (.60, 1.40, .40), "note")
def _pp(l, r):
    P = sit(neck=1, protract=.3 * max(l, r)); parts = {}
    for q, sg, n in ((l, 1, "arm_l"), (r, -1, "arm_r")):
        c = (sg * .30, 1.76, .26); R = ry(-sg * 7 * q) @ rx(-21 * q); arm = Arm(at=rot_about(c, R, (sg * .305, .90, .21)), thumb=R @ A(-sg, 0, 0), pole=(sg, -.55, -.35)); setattr(P, "L" if sg > 0 else "R", arm); parts[n] = (None, R)
    return P, parts
@ex("plate_press_two", "plate_press", "Two-arm press", ["chest"], ["Hold both handles and press your upper back into the pad.", "Breathe out and push both arms forward together.", "Stop just before the elbows lock.", "Breathe in and return slowly."],
    ["Loading different weights on each side.", "Bouncing the weight at the bottom.", "Lifting the shoulders."], second=["front_delts", "triceps"], bad="shrug")
def _(p): return _pp(p, p)
@ex("plate_press_one", "plate_press", "One-arm press", ["chest"], ["Hold the other handle and keep it still.", "Brace your stomach so your body doesn’t turn.", "Breathe out and push with one arm.", "Finish the set, then change arms."],
    ["Turning the body away from the pad.", "Using momentum to start.", "Forgetting to train both sides equally."], second=["front_delts", "triceps", "obliques"], bad="twist", reps="10 each arm", level=2)
def _(p): return _pp(p, .52)   # the other arm rests at the start position

# ------------------------------------------------------------------ flat bench with bar
BH = (0, .535, 0); BS = -.461  # hips on the bench; shoulders are 46 cm toward the head
def _uprights(m, z, h, w=.55, depth=.45):
    for s in (1, -1): m.beam((s * w, .03, z), (s * w, h + .06, z), .07); m.beam((s * w, .035, z - depth * .6), (s * w, .035, z + depth), .07, .06); m.tube([(s * w, h - .02, z), (s * w, h - .03, z + .07), (s * w, h + .045, z + .085)], .014, "steel", bend=.03)
    m.beam((-w, .12, z - .10), (w, .12, z - .10), .06)
@equip("flat_bench", "Flat bench with bar", "Chest", "The classic bench press. The bar alone usually weighs 20 kg, so many beginners start with the empty bar.",
    ["Start with the empty bar. It usually weighs 20 kg.", "Lie down so your eyes are under the bar.", "Hold the bar a little wider than your shoulders, with your thumbs around it.", "Pull your shoulder blades together and put both feet flat on the floor.", "Ask someone to stand behind you, or use safety bars, when the weight feels hard."], "barbell bench press")
def _(m):
    built(m); bench(m, BH, L=1.25, up=.21); m.beam((0, .05, .30), (0, .36, .30), .07); m.beam((0, .05, -.60), (0, .36, -.60), .07); base(m, [((0, -.95), (0, .30)), ((-.15, .28), (.15, .28))]); _uprights(m, -.80, 1.02); barbell(m, pos=(0, 1.015, -.725))
def _bp(q, x, touch, pole, z1=-.50):
    P = lie(BH, protract=.15 * q); a = lerp((x, .765, touch), over(P, x), q); P.arms(Arm(at=a, thumb=(-1, 0, 0), pole=pole)); return P, {"bar": ((0, a[1], a[2]), None)}
_bpmove = ["Lift the bar out and hold it above your shoulders.", "Breathe in and lower it slowly to the middle of your chest.", "Touch the chest lightly. Don’t bounce.", "Breathe out and push the bar back up."]
@ex("bench_press", "flat_bench", "Bench press", ["chest"], _bpmove, ["Bouncing the bar on the chest.", "Lifting the hips off the bench.", "Holding the bar without wrapping the thumbs around it."], second=["front_delts", "triceps"], bad="hips", level=2, reps="8-10", rest=120, tempo=(1.3, .4, 1.9, .4))
def _(p): return _bp(p, .375, -.36, (1, -.7, .25))
@ex("close_grip_bench", "flat_bench", "Close-grip bench press", ["triceps", "chest"], ["Hold the bar at shoulder width, not closer.", "Breathe in and lower it to your lower chest with elbows close to your body.", "Breathe out and push up until your arms are almost straight."],
    ["Holding the bar too close. This hurts the wrists.", "Letting the elbows open to the sides.", "Lowering the bar to the neck."], second=["front_delts"], bad="flare", level=2, reps="8-10", rest=120)
def _(p): return _bp(p, .21, -.31, (.55, -1, .35), -.49)

# ------------------------------------------------------------------ incline bench with bar
IH = (0, .50, 0)
@equip("incline_bench", "Incline bench with bar", "Chest", "A bench press on a raised backrest, usually 30 to 45 degrees. It trains the upper chest more than the flat bench.",
    ["Start with the empty bar.", "Set the backrest to about 30 degrees if it can move.", "Sit so your eyes are under the bar, with your feet flat.", "Hold the bar a little wider than your shoulders."], "barbell incline press")
def _(m):
    built(m); seat(m, IH, w=.30, d=.34, post=False, adj=False, node="base", fwd=.10); back(m, IH, -55, .86, .28, .45); m.beam((0, .05, .10), (0, .33, .10), .07); m.beam((0, .05, -.52), (0, .60, -.52), .07); base(m, [((0, -.95), (0, .32)), ((-.25, .32), (.25, .32))]); _uprights(m, -.72, 1.20); barbell(m, pos=(0, 1.195, -.645))
@ex("incline_bench_press", "incline_bench", "Incline bench press", ["chest", "front_delts"], ["Lift the bar out and hold it above your upper chest.", "Breathe in and lower it slowly to just below your collarbones.", "Breathe out and push it straight up.", "Keep your back and hips on the bench."],
    ["Pushing the bar forward instead of up.", "Lifting the hips.", "Lowering only halfway."], second=["triceps"], bad="hips", level=2, reps="8-10", rest=120)
def _(p): P = sit(IH, -55, (.20, 0, .45), neck=10, protract=.15 * p); a = lerp((.375, .965, -.20), over(P, .375), p); P.arms(Arm(at=a, thumb=(-1, 0, 0), pole=(1, -.9, .1))); return P, {"bar": ((0, a[1], a[2]), None)}

# ------------------------------------------------------------------ decline bench (dumbbells)
DH = (0, .60, .10)
@equip("decline_bench", "Decline bench", "Chest", "Your head is lower than your hips. This angle trains the lower part of the chest. Lock your legs before you lie back.",
    ["Hook your feet under the leg rollers first.", "Hold the dumbbells on your thighs while you sit.", "Lie back slowly with the weights close to your chest.", "Avoid this bench if you have high blood pressure, eye problems or feel dizzy with your head down."], "decline press dumbbell")
def _(m):
    built(m); bench(m, DH, -106, 1.12, .27); m.beam((0, .05, .32), (0, .50, .32), .07); m.beam((0, .04, -.55), (0, .28, -.55), .07); base(m, [((0, -.75), (0, .62)), ((-.28, -.75), (.28, -.75)), ((-.28, .62), (.28, .62))])
    m.beam((0, .50, .32), (0, .62, .56), .06); m.beam((0, .62, .54), (0, .16, .62), .055); m.roller((0, .655, .505), (1, 0, 0), .055, .46); m.roller((0, .33, .665), (1, 0, 0), .05, .46); dumbbell(m, "db_l"); dumbbell(m, "db_r")
@ex("decline_press", "decline_bench", "Decline dumbbell press", ["chest"], ["Hold the dumbbells above your lower chest with straight arms.", "Breathe in and lower them slowly to the sides of your chest.", "Breathe out and push up until the arms are almost straight."],
    ["Letting the elbows drop too far below the bench.", "Knocking the dumbbells together.", "Standing up quickly after the set. Sit up slowly first."], second=["triceps", "front_delts"], bad="over", level=2)
def _(p):
    P = Pose(hip=DH, pitch=-106, neck=10); P.legs(Leg(ankle=(.13, .335, .575), toe=(.1, .25, 1), up=(0, 1, -.25), pole=(.05, 1, .5))); a = lerp((.375, .60, -.315), over(P, .215, 163), p); P.arms(Arm(at=a, thumb=(-1, 0, .15), pole=(1, -.8, .35))); return P, {"db_l": "l", "db_r": "r"}

# ------------------------------------------------------------------ cable crossover
@equip("crossover", "Cable crossover", "Chest", "Two cable towers. The cables pull all the time, so your chest works during the whole movement.",
    ["Set both pulleys to the same height.", "Choose the same light weight on both sides.", "Take one handle, then the other, and stand in the middle.", "Take one step forward, bend your elbows a little and lean forward slightly."], "cable fly tower")
def _(m):
    built(m)
    for s, n in ((1, "l"), (-1, "r")):
        x = s * 1.12; m.box((x, 1.05, -.10), (.07, 2.1, .07)); m.box((x + s * .30, 1.05, -.10), (.07, 2.1, .07)); m.box((x + s * .15, .035, -.10), (.46, .07, .62), "frame", .015); m.box((x + s * .15, 2.10, -.10), (.40, .08, .10), "frame", .015)
        for i in range(14): m.box((x + s * .15, .11 + .034 * (i + .5), -.10), (.20, .030, .11), "plate", .004)
        m.cyl((x + s * .15, 1.0, -.10), (0, 1, 0), .008, 1.9, "steel", seg=8); m.node("car_" + n, (x, 1.9, -.10)); m.box((0, 0, 0), (.10, .14, .10), "dark", .01, None, "car_" + n); m.pulley((-s * .075, 0, .0), (0, 0, 1), .045, "car_" + n); m.knob((0, 0, .05), (0, 0, 1), "car_" + n); dhandle(m, "h_" + n); m.cable("c_h_" + n, (x, 1.9, -.1), (0, 1, 0), optional=True)
    m.beam((-1.12, 2.10, -.10), (1.12, 2.10, -.10), .07); m.adjust("Pulley height, both sides", (1.12, 1.9, 0), "slide", "car_l", dist=.12); m.adjust("Same weight on both stacks", (1.27, .45, .0), "note")
def _cross(q, y0, a0, a1, lean=10):
    P = stand((0, .905, .32), .10, .38, pitch=lean, neck=-4); P.FL = Leg(at=(.09, 0, .56), toe=(.05, 0, 1)); P.FR = Leg(at=(-.10, 0, .12), toe=(-.15, 0, 1), heel=14); parts = {}
    for s, n in ((1, "l"), (-1, "r")): parts["car_" + n] = ((s * 1.12, y0, -.10), None)
    c = chest_pt(P, .205, -.02, .02); a = reach(P, lerp(unit(A(*a0) - c), unit(A(*a1) - c), q), 150); f = unit(a - c); th = unit(np.cross(f, A(0, 1, 0)) * 0 + A(0, .9, .35)) ; P.arms(Arm(at=a, thumb=th, pole=(.7, -.2, -1)))
    for s, n in ((1, "l"), (-1, "r")): at = a if s > 0 else M(a); parts.update(cable_grip("h_" + n, at, th if s > 0 else M(th), (s * 1.045, y0, -.10)))
    return P, parts
_cw = ["Bending and straightening the elbows. Keep the same small bend.", "Swinging the body forward.", "Letting the weight pull your arms far behind you."]
@ex("fly_high_low", "crossover", "High-to-low fly", ["chest"], ["Set the pulleys above your head.", "Breathe out and bring your hands down and together in front of your hips.", "Squeeze your chest for 1 second.", "Breathe in and open slowly to shoulder height."], _cw, second=["front_delts", "abs"], bad="swing", reps="12-15", level=2, zoom=1.05)
def _(p): return _cross(p, 1.95, (.70, 1.48, .30), (.075, .93, .72))
@ex("fly_mid", "crossover", "Straight fly", ["chest"], ["Set the pulleys at chest height.", "Breathe out and bring your hands together in front of your chest.", "Squeeze for 1 second.", "Breathe in and open slowly until your hands are in line with your chest."], _cw, second=["front_delts"], bad="swing", reps="12-15", level=2, zoom=1.05)
def _(p): return _cross(p, 1.32, (.74, 1.27, .30), (.075, 1.27, .84))
@ex("fly_low_high", "crossover", "Low-to-high fly", ["chest", "front_delts"], ["Set the pulleys near the floor.", "Breathe out and bring your hands up and together in front of your upper chest.", "Squeeze for 1 second.", "Breathe in and lower slowly to hip height."], _cw, second=["abs"], bad="swing", reps="12-15", level=2, zoom=1.05)
def _(p): return _cross(p, .35, (.54, .92, .30), (.075, 1.36, .73), 5)
