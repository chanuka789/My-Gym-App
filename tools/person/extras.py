# Part of dress.py: glasses, chain, bracelet, watch and the user's own training shoes.
import shoe
q4 = lambda P: np.asarray(P) / 4.
def surf(name, mat, P, F, bone, Wt=None, U=None, Nn=None):
    P = np.asarray(P, float); F = np.asarray(F, int); Nn = nrm(P, F) if Nn is None else Nn
    if U is None: a = np.abs(Nn).argmax(1); U = np.where((a == 0)[:, None], P[:, [1, 2]], np.where((a == 1)[:, None], P[:, [0, 2]], P[:, [0, 1]])) / 4.
    put(name, mat, P, Nn, U, F, one(bone, len(P)) if Wt is None else Wt)
def tube(name, mat, pts, r, bone, closed=False, seg=12, flat=1.): X, n_, u_, f_ = ring_tube(np.asarray(pts, float), r, seg, closed, flat); surf(name, mat, X, f_, bone, U=u_ / 4., Nn=n_)
def lathe(name, mat, prof, c, axis, bone, seg=48, sharp=True, uvn=None):
    ax = unit(np.asarray(axis, float)); u = unit(np.cross(ax, [.12, .9, .31])); w = np.cross(ax, u); an = np.linspace(0, 2 * np.pi, seg + 1); P, Nn, U, F = [], [], [], []; o_ = 0
    for (r0, h0), (r1, h1) in zip(prof, prof[1:]):
        d = np.array([h1 - h0, -(r1 - r0)]); d = d / (np.linalg.norm(d) + 1e-12)
        for r, h in ((r0, h0), (r1, h1)): rad = np.cos(an)[:, None] * u + np.sin(an)[:, None] * w; P.append(c + rad * r + ax * h); Nn.append(rad * d[0] + ax * d[1]); U.append(np.c_[.5 + r * np.cos(an) / (2 * uvn), .5 - r * np.sin(an) / (2 * uvn)] if uvn else np.c_[an * max(r0, r1), np.full(seg + 1, h)] / 4.)
        for i in range(seg): a = o_ + i; F += [(a, a + 1, a + seg + 2), (a, a + seg + 2, a + seg + 1)]
        o_ += 2 * (seg + 1)
    P, Nn, F = np.concatenate(P), np.concatenate(Nn), np.array(F); f_ = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]]); k = (f_ * Nn[F].sum(1)).sum(1) < 0; F[k] = F[k][:, ::-1]; surf(name, mat, P, F, bone, U=np.concatenate(U), Nn=Nn)
# ---- glasses, measured on the approved portrait
GLm = lambda u, v: hs(np.array([(u - ue) * s_, 0, ze - (v - ve) * s_])); br = V[(np.abs(V[:, 2] - hs(np.array([0, 0, ze]))[2]) < .012) & (np.abs(V[:, 0]) < .012), 1].min(); fy = br - .004
for sg, uc in ((-1, .379), (1, .6185)):
    c = GLm(uc, .4735); W_ = .096 * s_ * HS; H_ = .0735 * s_ * HS; f = lambda q, p: math.copysign(abs(q) ** p, q); ring = []
    for i in range(72): a = 2 * math.pi * i / 72; ca, sa = math.cos(a), math.sin(a); y_ = f(sa, .80); w_ = W_ * (1 - .15 * max(0, -y_)); ring.append((c[0] + w_ * f(ca, .78) + sg * .0012 * max(0, -y_), fy + .010 * (max(0, ca * sg)) ** 2, c[2] + H_ * y_ + (.0015 if sa > 0 else 0)))
    ring = np.array(ring); tube("rim", "rim", ring, .0021, "head", True, 12, .8); cc = ring.mean(0); L = [cc + (ring - cc) * k_ + np.array([0, -.0016 * (1 - k_ ** 2), 0]) for k_ in (.0, .35, .7, .985)]; P = np.concatenate([L[0][:1]] + L[1:]); F = [(0, 1 + (i + 1) % 72, 1 + i) for i in range(72)]
    for r_ in range(2): F += [t_ for i in range(72) for t_ in ((1 + r_ * 72 + i, 1 + r_ * 72 + (i + 1) % 72, 1 + (r_ + 1) * 72 + i), (1 + r_ * 72 + (i + 1) % 72, 1 + (r_ + 1) * 72 + (i + 1) % 72, 1 + (r_ + 1) * 72 + i))]
    F = np.array(F); n_ = nrm(P, F); surf("lens", "lens", P, F if n_[0][1] < 0 else F[:, ::-1], "head"); outx = c[0] + sg * W_; ear_ = hs(np.array([sg * (.262 * s_ - .006), -.050, ze + .004])); tube("temple", "rim", [(outx, fy + .010, c[2] + H_ * .55), (outx + sg * .003, fy + .014, c[2] + H_ * .55), (outx + sg * .004, fy + .022, c[2] + H_ * .55), (ear_[0] + sg * .002, ear_[1] - .03, ear_[2] + .006), (ear_[0] + sg * .002, ear_[1], ear_[2]), (ear_[0] + sg * .001, ear_[1] + .012, ear_[2] - .010)], .0021, "head", False, 10, 1.5)
a, b_ = GLm(.44, .402), GLm(.557, .402); tube("br1", "rim", [(a[0], fy, a[2]), (b_[0], fy, b_[2])], .0018, "head"); a, b_, m_ = GLm(.470, .452), GLm(.527, .452), GLm(.4985, .436); tube("br2", "rim", [(a[0], fy, a[2]), ((a[0] + m_[0]) / 2, fy - .001, (a[2] + m_[2]) / 2 + .001), (m_[0], fy - .0015, m_[2]), ((b_[0] + m_[0]) / 2, fy - .001, (b_[2] + m_[2]) / 2 + .001), (b_[0], fy, b_[2])], .0018, "head")
# ---- gold chain: small links around the neck, half hidden by the collar
ch = []
for i in range(72):
    a = 2 * math.pi * i / 72; dr = np.array([math.cos(a), math.sin(a), 0]); z = NB + .010 + .006 * abs(math.cos(a)) + .42 * .075 * math.sin(a); h = bvh.ray_cast(V3(np.array([0, -.01, z]) + dr * .4), V3(-dr))[0]; ch.append((np.array(h) + dr * .0016) if h else np.array([0, -.01, z]) + dr * .07)
ch = smooth_loop(np.array(ch), 2); P, F, Nn, o_ = [], [], [], 0
for i in range(len(ch)):
    for h_ in (0, .5):
        p = ch[i] * (1 - h_) + ch[(i + 1) % len(ch)] * h_; t_ = unit(ch[(i + 1) % len(ch)] - ch[i - 1]); u = unit(np.cross(t_, [0, 0, 1.])); w = np.cross(t_, u); k_ = (i * 2 + (h_ > 0)) % 2; th, ph = np.meshgrid(np.linspace(0, np.pi, 5), np.linspace(0, 2 * np.pi, 8), indexing="ij"); d = (np.cos(th)[..., None] * t_ * 1.25 + np.sin(th)[..., None] * (np.cos(ph)[..., None] * u * (.95 if k_ else .62) + np.sin(ph)[..., None] * w * (.62 if k_ else .95))).reshape(-1, 3); P.append(p + d * .00165); Nn.append(unit(d)); F += [t2 for r_ in range(4) for q in range(7) for t2 in ((o_ + r_ * 8 + q, o_ + r_ * 8 + q + 1, o_ + (r_ + 1) * 8 + q), (o_ + r_ * 8 + q + 1, o_ + (r_ + 1) * 8 + q + 1, o_ + (r_ + 1) * 8 + q))]; o_ += 40
P, Nn, F = np.concatenate(P), np.concatenate(Nn), np.array(F); f_ = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]]); k_ = (f_ * Nn[F].sum(1)).sum(1) < 0; F[k_] = F[k_][:, ::-1]; surf("chain", "gold", P, F, "neck_01", Nn=Nn)
# ---- white bracelet on the right wrist, watch on the left
def wrist(s, k_):
    p0, p1 = J["lowerarm_" + s][0], J["hand_" + s][0]; ax = unit(p1 - p0); wc = p0 + (p1 - p0) * k_; sg = 1 if s == "l" else -1; m = (V[:, 0] * sg > 0) & (np.abs((V - wc) @ ax) < .012) & (np.linalg.norm(V - wc, axis=1) < .07); wc = V[m].mean(0); wc = wc + 0 * ax; return wc, ax
def around(c, ax, off, n=64):
    e1 = unit(np.cross(ax, [0, 1., .1])); e2 = np.cross(ax, e1); out = []
    for i in range(n):
        a = 2 * math.pi * i / n; d = e1 * math.cos(a) + e2 * math.sin(a); h = bvh.ray_cast(V3(c + d * .09), V3(-d))[0]; out.append(np.array(h) + d * off if h else c + d * .032)
    return smooth_loop(np.array(out), 3)
wc, ax = wrist("r", .93); tube("bracelet", "white", around(wc, ax, .0022), .0019, "lowerarm_r", True, 10)
wc, ax = wrist("l", .90); R1 = around(wc, ax, .0006, 72); up_ = unit((np.array([.55, 0, 1.]) - (np.array([.55, 0, 1.]) @ ax) * ax)); w2 = .0105; prof = [(-w2, 0), (-w2, .0016), (-w2 * .85, .0026), (w2 * .85, .0026), (w2, .0016), (w2, 0)]; P = []; ctr_ = R1.mean(0)
for x_, h_ in prof: d = unit((R1 - ctr_) - ((R1 - ctr_) @ ax)[:, None] * ax); P.append(R1 + ax * x_ + d * h_)
P = np.concatenate(P); n_ = 72; F = [t_ for r_ in range(5) for i in range(n_) for t_ in ((r_ * n_ + i, r_ * n_ + (i + 1) % n_, (r_ + 1) * n_ + i), (r_ * n_ + (i + 1) % n_, (r_ + 1) * n_ + (i + 1) % n_, (r_ + 1) * n_ + i))]; F = np.array(F); nn = nrm(P, F); mid = P[2 * n_:4 * n_].mean(0); s0 = np.sign((nn[2 * n_:4 * n_] * (P[2 * n_:4 * n_] - mid)).sum()); surf("strap", "strap", P, F if s0 > 0 else F[:, ::-1], "lowerarm_l")
t_ = R1[np.argmax((R1 - ctr_) @ up_)]; base_ = t_ + up_ * .0016; lathe("case", "watchcase", [(0, -.001), (.0215, -.001), (.0232, .0012), (.0234, .0060), (.0226, .0082), (.0206, .0094), (.0196, .0094)], base_, up_, "lowerarm_l", 56); lathe("bezel", "watchring", [(.0196, .0094), (.0188, .0097), (.0180, .0091)], base_, up_, "lowerarm_l", 56); lathe("dial", "watchface", [(.0182, .0091), (0, .0093)], base_, up_, "lowerarm_l", 56, uvn=.0182)
e2 = unit(np.cross(up_, ax)); 
for a_ in (35, -30): d = ax * math.sin(math.radians(a_)) * 1. - e2 * math.cos(math.radians(a_)); lathe("crown", "watchring", [(0, .0262), (.0030, .0262), (.0034, .0254), (.0034, .0230), (0, .0225)][::-1], base_ + up_ * .0042, d, "lowerarm_l", 20)
# ---- shoes
shoe.atlas(S + "/shoetex.png"); fV = np.array(BP); FTW = {}
for s, sg in (("l", 1), ("r", -1)):
    f = fV[(fV[:, 0] * sg > 0) & (fV[:, 2] < .075)]; y0, y1 = f[:, 1].min(), f[:, 1].max(); toe = f[f[:, 1] < y0 + .06].mean(0); hl = f[f[:, 1] > y1 - .05].mean(0); d = toe[:2] - hl[:2]; ang = math.atan2(d[0], -d[1]); Ln = (y1 - y0) + .030; cen_ = np.array([(toe[0] + hl[0]) / 2, (y0 + y1) / 2 - .004]); ca, sa = math.cos(ang), math.sin(ang)
    def Wd(P): P = np.atleast_2d(np.asarray(P, float)); x, y, z = P[:, 0] * sg, P[:, 1], P[:, 2]; return np.stack([cen_[0] + x * ca - y * sa, cen_[1] + x * sa + y * ca, z - .012], 1)
    def wt(P): y = -(P[:, 0] - cen_[0]) * sa + (P[:, 1] - cen_[1]) * ca; k_ = sm(((Ln / 2 - y) / Ln - .655) / .10); w = np.zeros((len(P), nb)); w[:, bi["foot_" + s]] = 1 - k_; w[:, bi["ball_" + s]] = k_; return w
    def sh(name, mat, P, F, U=None, Nn=None): surf(name, mat, P, F, None, wt(np.asarray(P)), U, Nn)
    sv, sf, suv, tt_, lat_, med_ = shoe.loft(Ln, 64, 44); P = Wd(sv); tri = []; uvt = []
    for q in sf:
        q = q if sg > 0 else q[::-1]; us = [suv[i] for i in q]; tp = sum(u[1] < .5 for u in us) >= 2; uu = [(suv[i][0], .5 * (.5 + sv[i][0] / .108)) if tp else (suv[i][0], .5 + .5 * min(1, sv[i][2] / .112)) for i in q]
        for a, b2, c in ((0, 1, 2), (0, 2, 3)): tri.append([q[a], q[b2], q[c]]); uvt.append([uu[a], uu[b2], uu[c]])
    tri, uvt = np.array(tri), np.array(uvt); n_ = nrm(P, tri); i_, u2, F2 = split(tri, uvt); out_ = (n_[i_] * (P[i_] - P.mean(0))).sum(1).mean(); F2 = F2 if out_ > 0 else F2[:, ::-1]; n_ = n_ if out_ > 0 else -n_; put("shoe", "shoe", P[i_], n_[i_], u2, F2, wt(P[i_]))
    # sole: a band of foam pods
    for i, u in enumerate(np.linspace(.035, .955, 11)):
        for sd in (1, -1):
            w = float(np.interp(u, tt_, lat_ if sd > 0 else med_)); c = Wd((sd * (w * .66), Ln / 2 - Ln * u, .0095 + .010 * max(0, (u - .86) / .14) ** 2))[0]; th, ph = np.meshgrid(np.linspace(0, np.pi, 8), np.linspace(0, 2 * np.pi, 15), indexing="ij"); se = lambda v, p: np.sign(v) * np.abs(v) ** p; loc = np.stack([se(np.sin(th), .7) * se(np.cos(ph), .75) * 1.12, se(np.sin(th), .7) * se(np.sin(ph), .75) * .98, se(np.cos(th), .8) * .60], -1).reshape(-1, 3) * .0155; X = c + np.stack([loc[:, 0] * ca - loc[:, 1] * sa, loc[:, 0] * sa + loc[:, 1] * ca, loc[:, 2]], 1); F = np.array([t2 for r_ in range(7) for q in range(14) for t2 in ((r_ * 15 + q, r_ * 15 + q + 1, (r_ + 1) * 15 + q), (r_ * 15 + q + 1, (r_ + 1) * 15 + q + 1, (r_ + 1) * 15 + q))]); n2 = nrm(X, F); k_ = (n2 * (X - c)).sum() > 0; seam = np.isclose(np.tile(np.linspace(0, 2 * np.pi, 15), 8), 2 * np.pi); sh("pod", "shoepod", X, F if k_ else F[:, ::-1], None, unit(X - c) * .5 + (n2 if k_ else -n2) * .5)
    ring = []
    for i in range(36): a = 2 * math.pi * i / 36; u = .200 + .196 * math.cos(a); ring.append((.0375 * math.sin(a), Ln / 2 - Ln * u, .086 + .022 * max(0, math.cos(a)) + .014 * max(0, -math.cos(a))))
    X, n2, u2, f2 = ring_tube(Wd(ring), .0078, 14, True); sh("collar", "shoecollar", X, f2, u2 / 4., n2)
    P = []; ks = np.linspace(-1, 1, 9)
    for u, z in ((.56, .080), (.53, .086), (.49, .096), (.455, .106), (.42, .120), (.395, .131), (.388, .134)):
        for off in (0, .008): P += [(q * .030 * (1 if off == 0 else .96), Ln / 2 - Ln * u + off * .3, z - .0105 * abs(q) ** 1.4 * 1.4 - off) for q in ks]
    P = Wd(P); g = np.arange(7 * 2 * 9).reshape(7, 2, 9); F = []
    for r_ in range(6):
        for q in range(8): a, b2, c, d2 = g[r_, 0, q], g[r_, 0, q + 1], g[r_ + 1, 0, q + 1], g[r_ + 1, 0, q]; F += [(a, b2, c), (a, c, d2)]; a, b2, c, d2 = g[r_, 1, q], g[r_, 1, q + 1], g[r_ + 1, 1, q + 1], g[r_ + 1, 1, q]; F += [(a, c, b2), (a, d2, c)]
    for q in range(8): F += [(g[6, 0, q], g[6, 0, q + 1], g[6, 1, q + 1]), (g[6, 0, q], g[6, 1, q + 1], g[6, 1, q])]
    for r_ in range(6): F += [(g[r_, 0, 0], g[r_ + 1, 0, 0], g[r_ + 1, 1, 0]), (g[r_, 0, 0], g[r_ + 1, 1, 0], g[r_, 1, 0]), (g[r_, 0, 8], g[r_ + 1, 1, 8], g[r_ + 1, 0, 8]), (g[r_, 0, 8], g[r_, 1, 8], g[r_ + 1, 1, 8])]
    F = np.array(F); n2 = nrm(P, F); F = F if n2[:9, 2].mean() > 0 else F[:, ::-1]; sh("tongue", "shoecollar", P, F)
    sb = BVHTree.FromPolygons(Wd(sv).tolist(), [tuple(q) for q in sf])
    def on(x, u, h=.0032): q = Wd((x, Ln / 2 - Ln * u, 0))[0]; r_ = sb.ray_cast(V3((q[0], q[1], .4)), V3((0, 0, -1)))[0]; return (np.array(r_) if r_ else np.array([q[0], q[1], .08])) + [0, 0, h]
    def lace(p, r_=.0025): X, n2, u2, f2 = ring_tube(np.array(p), r_, 8, False, .6); sh("lace", "shoelace", X, f2, u2 / 4., n2)
    rows = [.475, .515, .555, .595, .635]
    for i, u in enumerate(rows):
        w = .027 - .0022 * i; lace([on(w * q, u, .0036 - .002 * abs(q) ** 4) for q in np.linspace(-1, 1, 9)], .0027)
        if i < 4: [lace([on(w * q * (1 - 2 * z), u + (rows[i + 1] - u) * z, .0050 - .003 * abs(1 - 2 * z) ** 4) for z in np.linspace(0, 1, 9)]) for q in (1, -1)]
    for q in (1, -1): lace([on(0, .475, .008), on(.010 * q, .478, .012), on(.020 * q, .488, .013), on(.030 * q, .505, .009), on(.034 * q, .525, .005), on(.028 * q, .520, .005), on(.014 * q, .495, .007), on(0, .478, .008)], .0021); lace([on(0, .476, .009), on(.008 * q, .455, .009), on(.018 * q, .447, .006), on(.024 * q, .47, .004), on(.026 * q, .50, .003)], .0019)
