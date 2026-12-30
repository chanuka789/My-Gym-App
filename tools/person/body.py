"""Step 1: head and body. The approved face shape stays the same; mesh, skin and hair are new.
Reads human0.blend + the face pictures, writes body.pkl and the skin textures. Space here: Blender (x left, -y forward, z up)."""
import os, sys, gzip, math, pickle
import numpy as np, bpy, bmesh
from mathutils import Vector as V3
from mathutils.bvhtree import BVHTree
from scipy.interpolate import RBFInterpolator
from scipy.ndimage import gaussian_filter
from PIL import Image, ImageDraw, ImageFilter
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from skin import *
from strands import *
S = os.environ["SPOTTER_WORK"]; rng = np.random.default_rng(4)
bpy.ops.wm.open_mainfile(filepath=S + "/human0.blend"); b = bpy.data.objects["Human"]; rig = [o for o in bpy.data.objects if o.type == "ARMATURE"][0]
for m in b.modifiers:
    if m.name in ("Hide helpers", "Armature"): m.show_viewport = False
dg = bpy.context.evaluated_depsgraph_get(); me = bpy.data.meshes.new_from_object(b.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg)
names = {g.index: g.name for g in b.vertex_groups}; bones = {x.name: x for x in rig.data.bones}; nv = len(me.vertices); co = np.empty(nv * 3); me.vertices.foreach_get("co", co); co = co.reshape(-1, 3); GW = {}
for v in me.vertices:
    for g in v.groups: GW.setdefault(names[g.group], np.zeros(nv))[v.index] = g.weight
isb = GW["body"] > .5; BN = [n for n in bones if n in GW]; print("groups", [n for n in GW if n not in bones][:40])
# ---- approved face shape: same measuring points as before
lt = np.load(S + "/img/tmpl.npy"); lr = np.load(S + "/img/tf2.npy"); O = .36; ZE0 = 1.62; F0 = [p.vertices[:] for p in me.polygons if all(isb[i] for i in p.vertices)]; bv0 = BVHTree.FromPolygons(co.tolist(), F0); src, tgt = [], []
s_ = (np.linalg.norm(lt[10, :2] - lt[152, :2]) * O) / np.linalg.norm(lr[10, :2] - lr[152, :2]); ue, ve = (lr[468, :2] + lr[473, :2]) / 2; ze = ZE0 - ((lt[468, 1] + lt[473, 1]) / 2 - .5) * O; EC = [33, 133, 362, 263]; zt0, zr0 = lt[EC, 2].mean(), lr[EC, 2].mean()
for i in range(468):
    x, z = (lt[i, 0] - .5) * O, ZE0 - (lt[i, 1] - .5) * O; h = bv0.ray_cast(V3((x, -1, z)), V3((0, 1, 0)))[0]
    if h is None or h.y > .0: continue
    dy = .6 * ((lr[i, 2] - zr0) * s_ - (lt[i, 2] - zt0) * O); src.append(h[:]); tgt.append(((lr[i, 0] - ue) * s_, h.y + max(-.012, min(.012, dy)), ze - (lr[i, 1] - ve) * s_))
for sg in (1, -1):
    for y, z, w0, w1 in ((-.045, 1.60, .086, .262 * s_), (-.03, 1.66, .074, .080), (.01, 1.62, .070, .078), (.0, 1.70, .055, .060)): src.append((sg * w0, y, z)); tgt.append((sg * w1, y + .004, z + .002))
for q in ((0, .055, 1.64), (0, .04, 1.70), (0, -.03, 1.735), (0, .03, 1.55), (.055, .0, 1.47), (-.055, 0, 1.47), (0, -.06, 1.45), (0, .05, 1.45), (.06, -.03, 1.45), (-.06, -.03, 1.45)): src.append(q); tgt.append((q[0] * 1.06, q[1] * 1.05, q[2]))
rbf = RBFInterpolator(np.array(src), np.array(tgt) - np.array(src), kernel="thin_plate_spline", smoothing=2e-6); HS = 1.13; piv = np.array([0, -.03, 1.50])
def warp(P):
    k = sm((P[:, 2] - 1.46) / .05); Q = P.copy(); m = k > 0; Q[m] += rbf(P[m]) * k[m][:, None]; return Q
hs = lambda P, w=1.: piv + (np.asarray(P) - piv) * (1 + (HS - 1) * (w[:, None] if np.ndim(w) else w))
Vp = warp(co); headw = np.minimum(1, GW["head"])
# ---- face movements, taken through the same shape change
def target(name, k=1.):
    d = np.zeros((nv, 3))
    for l in gzip.open(f"{S}/dl/mpfb/data/targets/expression/units/caucasian/{name}.target.gz", "rt"):
        if l[0] in "#\n": continue
        i, x, y, z = l.split(); d[int(i)] = np.array([float(x), -float(z), float(y)]) * .1 * k
    return d
MORPH = {"blink": target("eye-left-closure", 1.) + target("eye-right-closure", 1.), "mouth": target("mouth-open", .42), "effort": target("eyebrows-left-down", .7) + target("eyebrows-right-down", .7) + target("mouth-compression", .5) + target("nose-left-elevation", .5) + target("nose-right-elevation", .5) + target("eye-left-slit", .5) + target("eye-right-slit", .5)}
MD = {k: hs(warp(co + d), headw) - hs(Vp, headw) for k, d in MORPH.items()}; print({k: round(float(np.linalg.norm(d, axis=1).max()) * 1000, 1) for k, d in MD.items()}, "mm")
# ---- finer mesh: keep only what can be seen, then one round of subdivision
arm_b = [n for n in BN if n.startswith(("upperarm", "lowerarm", "hand", "index", "middle", "ring", "pinky", "thumb"))]; hand_b = [n for n in arm_b if not n.startswith(("upperarm", "lowerarm"))]; armw = sum(GW[n] for n in arm_b); handw = sum(GW[n] for n in hand_b)
J = {n: (np.array(bones[n].head_local), np.array(bones[n].tail_local)) for n in bones}
uv0 = np.empty(len(me.loops) * 2); me.uv_layers[0].data.foreach_get("uv", uv0); uv0 = uv0.reshape(-1, 2)
def armt(P): a, t = J["upperarm_l"]; d = t - a; Q = P * [1, 1, 1]; Q[:, 0] = np.abs(Q[:, 0]); return (Q - a) @ d / (d @ d)
at_ = armt(co); hide = (((co[:, 2] > .52) & (co[:, 2] < 1.36) & (armw < .25)) | ((armw >= .25) & (at_ < .42) & (co[:, 2] > .9)) | (co[:, 2] < .095))
polys = [p for p in me.polygons if all(isb[i] and not hide[i] for i in p.vertices)]; used = np.unique(np.concatenate([p.vertices[:] for p in polys])); rem = -np.ones(nv, int); rem[used] = np.arange(len(used))
cage = bpy.data.meshes.new("cage"); cage.from_pydata(hs(Vp, headw)[used].tolist(), [], [[int(rem[i]) for i in p.vertices] for p in polys]); 
uvl = cage.uv_layers.new(name="mh"); uvl.data.foreach_set("uv", np.concatenate([uv0[list(p.loop_indices)] for p in polys]).astype(np.float32).ravel())
def fa(name, A, kind="FLOAT_VECTOR"): a = cage.attributes.new(name, kind, "POINT"); a.data.foreach_set("vector" if kind == "FLOAT_VECTOR" else "value", np.asarray(A[used], np.float32).ravel())
fa("vp", Vp); [fa("m_" + k, d) for k, d in MD.items()]; fa("ear", GW.get("ears", np.zeros(nv)), "FLOAT"); fa("lip", GW.get("lips", np.zeros(nv)), "FLOAT"); [fa("w_" + n, GW[n], "FLOAT") for n in BN]
o = bpy.data.objects.new("cage", cage); bpy.context.scene.collection.objects.link(o); q = o.modifiers.new("s", "SUBSURF"); q.levels = 1; q.uv_smooth = "PRESERVE_BOUNDARIES"; dg = bpy.context.evaluated_depsgraph_get(); m2 = bpy.data.meshes.new_from_object(o.evaluated_get(dg), preserve_all_data_layers=True, depsgraph=dg); m2.calc_loop_triangles()
n = len(m2.vertices); g3 = lambda a: a.reshape(-1, 3); V = np.empty(n * 3); m2.vertices.foreach_get("co", V); V = g3(V); T = np.empty(len(m2.loop_triangles) * 3, int); m2.loop_triangles.foreach_get("vertices", T); T = g3(T); TL = np.empty(len(T) * 3, int); m2.loop_triangles.foreach_get("loops", TL); TL = g3(TL); UM = np.empty(len(m2.loops) * 2); m2.uv_layers["mh"].data.foreach_get("uv", UM); UM = UM.reshape(-1, 2)[TL]
def ra(name, k=3): a = np.empty(n * k); m2.attributes[name].data.foreach_get("vector" if k == 3 else "value", a); return g3(a) if k == 3 else a
Vp2 = ra("vp"); M2 = {k: ra("m_" + k) for k in MD}; ear, lip = ra("ear", 1), ra("lip", 1); W = np.stack([ra("w_" + k, 1) for k in BN], 1); W = np.clip(W, 0, None); W /= W.sum(1, keepdims=True) + 1e-9
def normals(P, F): f = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]]); N = np.zeros_like(P); [np.add.at(N, F[:, i], f) for i in range(3)]; return unit(N)
N = normals(V, T); Np = normals(Vp2, T); print("skin vertices", n, "triangles", len(T))
bi = {k: i for i, k in enumerate(BN)}; aw = W[:, [bi[k] for k in arm_b]].sum(1); hw = W[:, [bi[k] for k in hand_b]].sum(1)
# ---- picture coordinates: head = cylinder with more room for the face, limbs = cylinders, hands = photo layout
HEAD = (V[:, 2] > 1.33) & (aw < .5) & (np.abs(V[:, 0]) < .2); th = np.arctan2(V[:, 0], -(V[:, 1] + .012)); a_ = np.abs(th) / np.pi; fr = np.where(a_ < .44, a_ / .44 * .68, .68 + (a_ - .44) / .56 * .32); hz0, hz1 = 1.345, V[:, 2].max() + .004; UVh = np.stack([.5 + np.sign(th) * fr / 2, (V[:, 2] - hz0) / (hz1 - hz0)], 1)
Lsz = 2048; RECT = {"leg_l": (40, 20, 600, 800), "leg_r": (720, 20, 600, 800), "arm_l": (1400, 20, 600, 800), "arm_r": (40, 860, 560, 760), "hand_l": (660, 860, 690, 1170), "hand_r": (1360, 860, 680, 1170)}
UVl = np.zeros((n, 2)); reg = np.full(n, "", object)
for s, sg in (("l", 1), ("r", -1)):
    side = V[:, 0] * sg > 0; k = side & (aw < .5) & ~HEAD & (V[:, 2] < .9); a0, a1, a2 = J["thigh_" + s][0], J["calf_" + s][0], J["foot_" + s][0]; x0, y0, w0, h0 = RECT["leg_" + s]; zc = V[k, 2]; c = np.where((zc > a1[2])[:, None], a1 + (a0 - a1) * ((zc - a1[2]) / (a0[2] - a1[2]))[:, None], a2 + (a1 - a2) * ((zc - a2[2]) / (a1[2] - a2[2]))[:, None]); an = np.arctan2((V[k, 0] - c[:, 0]) * sg, -(V[k, 1] - c[:, 1])) / (2 * np.pi) + .5; UVl[k] = np.stack([x0 + an * w0, y0 + (.54 - zc) / (.54 - .085) * h0], 1); reg[k] = "leg_" + s
    k = side & (aw >= .5); p0, p1, p2 = J["upperarm_" + s][0], J["lowerarm_" + s][0], J["hand_" + s][0]; L1, L2 = np.linalg.norm(p1 - p0), np.linalg.norm(p2 - p1); d1, d2 = (p1 - p0) / L1, (p2 - p1) / L2; P = V[k]; t1 = (P - p0) @ d1; t2 = (P - p1) @ d2; lo = t2 > 0; ax = np.where(lo[:, None], d2, d1); c = np.where(lo[:, None], p1 + t2[:, None] * d2, p0 + t1[:, None] * d1); r = P - c; e1 = unit(np.cross(ax, [0, 1, 0.])); e2 = np.cross(ax, e1); an = np.arctan2((r * e1).sum(1) * sg, (r * e2).sum(1)) / (2 * np.pi) + .5; tt = np.where(lo, L1 + t2, t1); x0, y0, w0, h0 = RECT["arm_" + s]; UVl[k] = np.stack([x0 + an * w0, y0 + (tt - .40 * L1) / (L1 * .60 + L2 * 1.03) * h0], 1); reg[k] = "arm_" + s
    reg[side & (aw >= .5) & (hw >= .55)] = "hand_" + s
UT = np.zeros((len(T), 3, 2)); kind = np.zeros(len(T), int); HF = HEAD[T].all(1)
for i in np.nonzero(HF)[0]: q = UVh[T[i]].copy(); q[:, 0] += (q[:, 0].max() - q[:, 0] > .5); UT[i] = q
cen = UM.mean(1)
for i in np.nonzero(~HF)[0]:
    r = reg[T[i]]; h = [x for x in r if x.startswith("hand")]; kind[i] = 1
    if len(h) >= 2 and UM[i][:, 1].max() < .215: kind[i] = 2 if h[0][-1] == "l" else 3; UT[i] = UM[i]
    else:
        q = UVl[T[i]].copy(); g = [x for x in r if x and not x.startswith("hand")] or ["arm_" + h[0][-1]]; x0, y0, w0, h0 = RECT[g[0]]
        q[:, 0] += w0 * (q[:, 0].max() - q[:, 0] > w0 * .5); UT[i] = np.stack([q[:, 0] / Lsz, 1 - q[:, 1] / Lsz], 1)
for k, s in ((2, "l"), (3, "r")):
    m = kind == k; q = UT[m].reshape(-1, 2); lo_, hi_ = q.min(0), q.max(0); x0, y0, w0, h0 = RECT["hand_" + s]; sc = min(w0 / (hi_[0] - lo_[0]), h0 / (hi_[1] - lo_[1])); q = (q - lo_) * sc; UT[m] = np.stack([(x0 + q[:, 0]) / Lsz, 1 - (y0 + h0 - q[:, 1]) / Lsz], 1).reshape(-1, 3, 2); print("hand box", (hi_ - lo_).round(3), "scale", round(sc))
# ---- head picture from the approved face pictures
lum = lambda a: a @ np.array([.3, .59, .11])
IF = np.asarray(Image.open(S + "/img/tf2.png").convert("RGB")).astype(np.float32) / 255; IS = np.asarray(Image.open(S + "/img/ts2.png").convert("RGB")).astype(np.float32) / 255
kn = (np.abs(Vp2[:, 0]) < .012) & (Vp2[:, 2] > ze - .06) & (Vp2[:, 2] < ze - .02); nose = Vp2[kn, 1].min(); EF = -.062; UN, UE = .838, .512; bs = (UN - UE) / (EF - nose)
def samp(I, u, v): h, w = I.shape[:2]; x = np.clip(u * w - .5, 0, w - 1.001); y = np.clip(v * h - .5, 0, h - 1.001); xi, yi = x.astype(int), y.astype(int); fx, fy = (x - xi)[..., None], (y - yi)[..., None]; return (I[yi, xi] * (1 - fx) + I[yi, xi + 1] * fx) * (1 - fy) + (I[yi + 1, xi] * (1 - fx) + I[yi + 1, xi + 1] * fx) * fy
SKC = np.median(samp(IF, np.array([.36, .64, .5, .38, .62]), np.array([.55, .55, .30, .52, .52])), 0); HAIRC = np.array([.055, .05, .05]); SKT = np.array([.555, .372, .285]); GAIN = SKT / SKC
def blurp(I, k): return np.stack([gaussian_filter(I[..., c], k) for c in range(3)], -1)
# the photographed eyes are covered: the lids sample this place, and the real eyes are own 3D balls
from PIL import ImageDraw as _ID, Image as _IM
_h, _w = IF.shape[:2]; _m = _IM.new("L", (_w, _h), 0); _d = _ID.Draw(_m)
for _e in ((33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246), (362, 382, 381, 380, 374, 373, 390, 249, 263, 466, 388, 387, 386, 385, 384, 398)):
    _q = lr[list(_e)][:, :2] * [_w, _h]; _c = _q.mean(0); _q = _c + (_q - _c) * [1.05, 1.32]; _d.polygon([tuple(v) for v in _q], fill=255)
_a = np.clip(gaussian_filter(np.asarray(_m, np.float32) / 255, _w * .0016), 0, 1)[..., None]; IF = (IF * (1 - _a) + (np.asarray(SKC, np.float32) * np.array([.62, .46, .42], np.float32)) * _a).astype(IF.dtype)
IFb, ISb = blurp(IF, 34), blurp(IS, 34)
def albedo(P, Nn, er=0.):
    """Front and side picture together: fine detail switches quickly, the tone changes slowly."""
    vv = ve + (ze - P[:, 2]) / s_; uf, us = ue + P[:, 0] / s_, UN - (P[:, 1] - nose) * bs; f, d, fb, db = samp(IF, uf, vv), samp(IS, us, vv), samp(IFb, uf, vv), samp(ISb, us, vv); fs = sm((-Nn[:, 1] - .24) / .20); ft = sm((-Nn[:, 1] - .10) / .55); ok = lambda c: 1 - np.clip((c.min(1) - .50) / .06, 0, 1); of, od = ok(f), ok(d)
    skin_ = np.clip((np.minimum(f.mean(1), d.mean(1)) - .22) / .10, 0, 1)[:, None]; tone_ = fb * ft[:, None] + db * SIDEGAIN * (1 - ft[:, None]); tone_ = tone_ * .42 + SKC * .58; f2 = f / (fb + .02) * (tone_ + .02); d2 = d / (db + .02) * (tone_ + .02); f = f * (1 - skin_) + f2 * skin_; d = d * (1 - skin_) + d2 * skin_
    wf = fs * of + 1e-4; ws = (1 - fs + (1 - of)) * od + 1e-4; t = wf + ws; c = (f * wf[:, None] + d * ws[:, None] + HAIRC * 1e-3) / (t + 1e-3)[:, None]
    back = np.clip((P[:, 1] + .048) / .03, 0, 1); nk = np.clip((1.522 + .034 * back - P[:, 2]) / .024, 0, 1)[:, None]; c = c * (1 - nk) + SKC * nk; dn = np.clip((-Nn[:, 2] - .55) / .25, 0, 1)[:, None] * np.clip((ze - .085 - P[:, 2]) / .02, 0, 1)[:, None] * (1 - nk); c = c * (1 - dn) + SKC * .50 * dn; er = np.asarray(er)[..., None]; return np.clip(c * (1 - er) + SKC * np.array([.93, .88, .86]) * er, 0, 1)
_z = np.array([ze + .055, ze + .045, ze - .010, ze - .018]); _p = np.array([.070, .072, .074, .074]); _v = ve + (ze - _z) / s_; SIDEGAIN = np.median(samp(IFb, ue - _p * .80 / s_, _v) / samp(ISb, UN - (np.array([-.085, -.083, -.082, -.082]) - nose) * bs, _v), 0); SIDEGAIN = np.clip(SIDEGAIN, .8, 1.35); print("side tone", SIDEGAIN.round(2))
# ---- hair masks on the head
SCAN = 1
hv = HEAD & (Vp2[:, 2] > 1.47); LUM = np.ones(n); LUM[hv] = lum(albedo(Vp2[hv], Np[hv])); E = np.unique(np.sort(np.concatenate([T[:, [0, 1]], T[:, [1, 2]], T[:, [2, 0]]]), 1), axis=0)
def spread(x, k):
    for _ in range(k): s = np.zeros(n); c_ = np.zeros(n); np.add.at(s, E[:, 0], x[E[:, 1]]); np.add.at(s, E[:, 1], x[E[:, 0]]); np.add.at(c_, E[:, 0], 1); np.add.at(c_, E[:, 1], 1); x = (x + s / np.maximum(c_, 1)) / 2
    return x
LS = spread(LUM, 3); beard = np.where(hv & (Vp2[:, 2] < ze - .035) & (Vp2[:, 1] < -.040) & (lip < .3) & (ear < .1), np.clip((.40 - LS) / .16, 0, 1), 0); scalp = np.where(hv & (ear < .15) & (LS < .31) & ((Vp2[:, 2] > ze + .034) | ((Vp2[:, 1] > -.025) & (Vp2[:, 2] > 1.572))), np.clip((.33 - LS) / .10, 0, 1), 0); scalp[hv & (Vp2[:, 2] > ze + .075) & (Np[:, 1] > -.35)] = 1; brow = np.where(hv & (Vp2[:, 2] > ze + .008) & (Vp2[:, 2] < ze + .036) & (np.abs(Vp2[:, 0]) > .008) & (np.abs(Vp2[:, 0]) < .062) & (Np[:, 1] < -.2), np.clip((.36 - LUM) / .14, 0, 1), 0)
# surfaces that cannot be seen from outside (mouth, nostrils, eye sockets, behind the ears) get their own small colour fields
bvh = BVHTree.FromPolygons(V.tolist(), T.tolist()); inner = np.zeros(len(T), int)
for i in np.nonzero(HF)[0]:
    c_ = V[T[i]].mean(0); d_ = np.array([c_[0], c_[1] + .012, 0]); L_ = np.linalg.norm(d_)
    if L_ < .02 or c_[2] > 1.78: continue
    d_ /= L_; h = bvh.ray_cast(V3(c_ + d_ * .4), V3(-d_), .6)[0]
    if h is not None and np.linalg.norm(np.array(h) - c_) > .0035: inner[i] = 2 if (ear[T[i]].max() > .02 or abs(np.arctan2(c_[0], -(c_[1] + .012))) > 1.05) else 1
inner[V[T].mean(1)[:, 2] > 1.68] = 0  # the crown is never the inside of the mouth
for k_, (u0, v0) in ((1, (.13, .018)), (2, (.87, .018))): m = inner == k_; q = UT[m]; UT[m] = np.array([u0, v0]) + (q - q.mean((0, 1))) * .02
print("hidden faces", (inner == 1).sum(), (inner == 2).sum())
HZ = 2048; HV = HF & (inner == 0); tri = T[HV]; q = UT[HV]; A_ = np.concatenate([Vp2[tri], Np[tri], ear[tri][..., None], lip[tri][..., None], V[tri], scalp[tri][..., None]], 2); wrapd = q[..., 0].max(1) > 1; pix, cov = raster(np.concatenate([q, q[wrapd] - [1, 0]]), np.concatenate([A_, A_[wrapd]]), HZ); c = pix[cov]; al = np.zeros((HZ, HZ, 3), np.float32); al[cov] = albedo(c[:, :3], unit(c[:, 3:6]), np.clip(c[:, 6], 0, 1)); al *= GAIN
def heal(I, x0, x1, y0, y1, bad=None, k=9.):
    """Repairs a small place with the colour around it."""
    from scipy.ndimage import binary_dilation, median_filter
    q = I[y0:y1, x0:x1]
    if bad is None: m_ = np.stack([median_filter(q[..., c], 9) for c in range(3)], -1); I[y0:y1, x0:x1] = m_; return
    m = binary_dilation(bad(q), iterations=3); w = gaussian_filter((~m).astype(np.float32), k) + 1e-5; f = np.stack([gaussian_filter(np.where(m, 0, q[..., c]), k) for c in range(3)], -1) / w[..., None]; a = gaussian_filter(m.astype(np.float32), 1.2)[..., None]; I[y0:y1, x0:x1] = q * (1 - a) + f * a
_odd = lambda q: (q.max(-1) < .16) | (q.min(-1) > .40) | (np.ptp(q, -1) < .045)
heal(al, 800, 866, 600, 690, _odd)
# the photo has a hard shadow on the outer right side of the face: take this part from the other side
_yy, _xx = np.mgrid[0:HZ, 0:HZ].astype(np.float32); _st = lambda v, a, b: np.clip((v - a) / (b - a), 0, 1) ** 2 * (3 - 2 * np.clip((v - a) / (b - a), 0, 1)); _mk = _st(_xx, 1085, 1165) * (1 - _st(_xx, 1330, 1420)) * _st(_yy, 330, 470) * (1 - _st(_yy, 760, 900)); al = al * (1 - _mk[..., None]) + al[:, ::-1] * _mk[..., None]
sc = np.zeros((HZ, HZ), np.float32); sc[cov] = sm(np.clip(c[:, 11], 0, 1)); al = al * (1 - sc[..., None] * .93) + np.array([.062, .050, .046], np.float32) * sc[..., None] * .93
P3 = np.zeros((HZ, HZ, 3), np.float32); P3[cov] = c[:, 8:11]; L0 = np.zeros((HZ, HZ), np.float32); L0[cov] = lum(al[cov])
neck = np.zeros((HZ, HZ), np.float32); neck[cov] = np.clip((1.515 - c[:, 2]) / .03, 0, 1)
def tone(P): return 1 + .055 * fbm(P, 28, 4, 3) + .035 * fbm(P, 160, 3, 9)
t_ = tone(P3[cov]); al[cov] *= (1 + (t_ - 1) * np.clip(neck[cov] + .25, 0, 1))[:, None]; red = fbm(P3[cov], 45, 3, 21); al[cov] *= 1 + neck[cov][:, None] * red[:, None] * np.array([.02, -.012, -.018])
al = grow_edges(np.clip(al, 0, 1), cov, 40); al[-72:, int(HZ * .06):int(HZ * .20)] = (.16, .055, .045); al[-72:, int(HZ * .80):int(HZ * .94)] = SKT * .82
wt = gaussian_filter(cov.astype(np.float32), 7); hp = L0 - gaussian_filter(L0, 7) / np.maximum(wt, .05); hp[~cov] = 0
np.savez_compressed(S + "/stage/head_tex.npz", al=al.astype(np.float16), hp=hp.astype(np.float16), cov=cov, neck=neck.astype(np.float16), ear=(pix[..., 6]).astype(np.float16), lip=(pix[..., 7]).astype(np.float16), P=P3.astype(np.float32)); Image.fromarray((al * 255).astype(np.uint8)).save(S + "/img/headtex.png")
# ---- limbs from the skin photos, matched to the face tone
MH = srgb(np.asarray(Image.open(S + "/bl/extensions/.user/user_default/mpfb/data/skins/middleage_african_male/middleage_darkskinned_male_diffuse.png").convert("RGB")).astype(np.float32) / 255)[::-1]
def mh(uv): h, w = MH.shape[:2]; x = np.clip(uv[:, 0] * w - .5, 0, w - 1.001); y = np.clip(uv[:, 1] * h - .5, 0, h - 1.001); xi, yi = x.astype(int), y.astype(int); fx, fy = (x - xi)[:, None], (y - yi)[:, None]; return (MH[yi, xi] * (1 - fx) + MH[yi, xi + 1] * fx) * (1 - fy) + (MH[yi + 1, xi] * (1 - fx) + MH[yi + 1, xi + 1] * fx) * fy
LF = ~HF; tri = T[LF]; q = UT[LF]; kd = kind[LF]; rcode = np.array([{"leg_l": 1, "leg_r": 1, "arm_l": 2, "arm_r": 2, "hand_l": 3, "hand_r": 3}.get(x, 0) for x in reg]); A_ = np.concatenate([V[tri], N[tri], UM[LF], np.repeat(np.where(kd >= 2, 3, rcode[tri].max(1))[:, None, None], 3, 1)], 2); ex, ea = [q], [A_]
for s in ("leg_l", "leg_r", "arm_l", "arm_r"):
    x0, y0, w0, h0 = RECT[s]; m = (kd == 1) & (np.abs(q[..., 0].mean(1) * Lsz - (x0 + w0 / 2)) < w0 * .75) & (np.abs((1 - q[..., 1].mean(1)) * Lsz - (y0 + h0 / 2)) < h0 * .7)
    for d in (-1, 1): k = m & (((q[..., 0].max(1) * Lsz + d * w0) > x0 - 30) & ((q[..., 0].min(1) * Lsz + d * w0) < x0 + w0 + 30)); ex.append(q[k] + [d * w0 / Lsz, 0]); ea.append(A_[k])
pix, cov = raster(np.concatenate(ex[::-1]), np.concatenate(ea[::-1]), Lsz); c = pix[cov]; m_ = mh(c[:, 6:8]); isl = np.round(c[:, 8]); flat = isl <= 2; ref = np.median(m_[flat], 0); SK = srgb(SKT)
col = SK * (m_ / ref) ** .82; palm = isl == 3; pl = lum(m_) / lum(ref); col[palm] = SK * (m_[palm] / ref) ** .62 * np.where((pl[palm] > 1.6)[:, None], .92, 1.); t_ = tone(c[:, :3]); r_ = fbm(c[:, :3], 40, 4, 33); col *= t_[:, None] * (1 + r_[:, None] * np.array([.03, -.015, -.025]))
sun = np.where(isl == 2, sm((c[:, 5] + .2) / 1.0), 0); col *= (1 - .10 * sun)[:, None]    # the top of the arms sees more sun
lim = np.zeros((Lsz, Lsz, 3), np.float32); lim[cov] = gamma(np.clip(col, 0, 1)); hgt = np.zeros((Lsz, Lsz), np.float32); lm = lum(m_); hgt[cov] = lm / lum(ref)
P3 = np.zeros((Lsz, Lsz, 3), np.float32); P3[cov] = c[:, :3]; lim = grow_edges(lim, cov, 30)
# painted body hair, under the real strands
hair = Image.new("L", (Lsz, Lsz), 0); d = ImageDraw.Draw(hair)
for s, cnt, lo_, hi_, ln in (("leg_l", 5200, .16, .97, 30), ("leg_r", 5200, .16, .97, 30), ("arm_l", 3400, .40, .97, 26), ("arm_r", 3400, .40, .97, 26)):
    x0, y0, w0, h0 = RECT[s]
    for _ in range(cnt):
        x, y = rng.uniform(-.03, 1.03), rng.uniform(lo_, hi_); front = .5 + .5 * math.cos((x - (.5 if s[0] == "l" else .25)) * 2 * math.pi)
        if s[0] == "a" and rng.uniform() > .25 + .75 * front: continue
        l = ln * rng.uniform(.5, 1.3); an = rng.normal(0, .45) + math.pi / 2; X, Y = x0 + x * w0, y0 + y * h0; bend = rng.normal(0, .25); pts = [(X, Y)]
        for j in range(4): pts.append((pts[-1][0] + math.cos(an + bend * j) * l / 4, pts[-1][1] + math.sin(an + bend * j) * l / 4))
        d.line(pts, fill=int(rng.uniform(70, 170)), width=1)
ha = np.asarray(hair.filter(ImageFilter.GaussianBlur(.55))).astype(np.float32)[..., None] / 255; ha *= cov[..., None]; lim = lim * (1 - ha * .75) + np.array([.10, .065, .05]) * ha * .75
np.savez_compressed(S + "/stage/limb_tex.npz", al=lim.astype(np.float16), h=hgt, cov=cov, hair=ha[..., 0].astype(np.float16), P=P3, reg=np.where(cov, pix[..., 8], 0).round().astype(np.uint8), N=pix[..., 3:6].astype(np.float16)); Image.fromarray((np.clip(lim, 0, 1) * 255).astype(np.uint8)).save(S + "/img/limbtex.png")
pickle.dump(dict(V=V, N=N, T=T, UT=UT, HF=HF, W=W, BN=BN, M=M2, inner=inner, ear=ear, lip=lip, aw=aw, hw=hw, beard=beard, scalp=scalp, brow=brow, Vp=Vp2, ze=ze, s_=s_, ue=ue, ve=ve, HS=HS, piv=piv, J=J, eyeC=[((lr[i, 0] - ue) * s_, 0, ze - (lr[i, 1] - ve) * s_) for i in (468, 473)], LUM=LUM), open(S + "/stage/body.pkl", "wb")); print("beard", int((beard > .5).sum()), "scalp", int((scalp > .5).sum()), "brow", int((brow > .4).sum()))
