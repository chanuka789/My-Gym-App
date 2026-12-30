# Part of dress.py: corner shade, joints and the file for the app.
import importlib.util
def load_glb(p): b2 = open(p, "rb").read(); n = struct.unpack("<I", b2[12:16])[0]; return json.loads(b2[20:20 + n]), b2[28 + n:]
g0, bin0 = load_glb(S + "/avatar_base.glb"); toY = lambda P: np.stack([P[:, 0], P[:, 2], -P[:, 1]], 1)
# ---- shade
sp = importlib.util.spec_from_file_location("shade", HERE + "/../animation/kit/shade.py"); shade = importlib.util.module_from_spec(sp); sp.loader.exec_module(shade)
sel = [o for o in OUT if o["mat"] not in ("lens", "lash", "beard", "bodyhair")]; P = np.concatenate([toY(o["P"]) for o in sel]); off = np.cumsum([0] + [len(o["P"]) for o in sel]); I = np.concatenate([o["F"] + k for o, k in zip(sel, off)]).ravel(); shade._ready = False; ao = shade.bake(P, I, 64, .16, False)
# skin is shaded without the clothes: a sleeve moves, and the skin under it must not stay dark
SK_ = ("face", "limbs"); s2 = [o for o in OUT if o["mat"] in SK_]; P2 = np.concatenate([toY(o["P"]) for o in s2]); of2 = np.cumsum([0] + [len(o["P"]) for o in s2]); shade._ready = False; ao2 = shade.bake(P2, np.concatenate([o["F"] + k for o, k in zip(s2, of2)]).ravel(), 64, .16, False); AO2 = {id(o): ao2[k:k + len(o["P"])] for o, k in zip(s2, of2)}
for o, k in zip(sel, off):
    a = AO2.get(id(o), ao[k:k + len(o["P"])])
    if o["C"] is None: o["C"] = np.c_[a, np.zeros(len(a)), np.zeros(len(a)), np.ones(len(a))]
    else: o["C"][:, 0] *= np.clip(a * 1.6, .25, 1)
for o in OUT:
    if o["C"] is None: o["C"] = np.tile([1., 0, 0, 1], (len(o["P"]), 1))
    if o["mat"] == "eye": o["C"][:, 0] = np.clip(o["C"][:, 0] * 1.1, .35, 1)
# ---- folds of the clothes that were learned from the simulation (drape.py learn), and the chest that rises with the breath
if os.path.exists(S + "/stage/folds.pkl"):
    from scipy.spatial import cKDTree
    FO = pickle.load(open(S + "/stage/folds.pkl", "rb")); toB_ = lambda P: np.stack([P[:, 0], -P[:, 2], P[:, 1]], 1)
    for o in OUT:
        if o["mat"] not in FO: continue
        fo = FO[o["mat"]]; Y_ = toY(o["P"]); dist, ix = cKDTree(fo["V"]).query(Y_, 4); w_ = 1 / (dist + 1e-4) ** 2; w_ /= w_.sum(1, keepdims=True); pull = lambda A_: np.einsum("vk,vkc->vc", w_, A_[ix]); n0_ = nrm(o["P"], o["F"]); o["P"] = o["P"] + toB_(pull(fo["mean"])); n1_ = nrm(o["P"], o["F"]); nn = o["N"] + (n1_ - n0_); o["N"] = nn / (np.linalg.norm(nn, axis=1, keepdims=True) + 1e-9)
        o["M"] = {f"c{k}": toB_(pull(b)) for k, b in enumerate(fo["B"])}
        if o["mat"] == "tee":
            Y_ = toY(o["P"]); up = np.clip((Y_[:, 1] - .98) / .12, 0, 1) * np.clip((1.47 - Y_[:, 1]) / .14, 0, 1); side = np.clip(1.15 - np.abs(Y_[:, 0]) / .20, 0, 1); front = np.clip((Y_[:, 2] + .06) / .08, 0, 1); o["M"]["breath"] = o["N"] * (.0085 * up * side * (.35 + .65 * front))[:, None] + np.array([[0, 0, .0035]]) * (up * side)[:, None]
# ---- parts that are hidden by clothes become a little thinner, so they never come through the fabric when it moves
st_ = lambda v, a, b: (lambda t: t * t * (3 - 2 * t))(np.clip((v - a) / (b - a), 0, 1))
def hidden(o):
    P_ = o["P"]; z = P_[:, 2]; arm = np.abs(P_[:, 0]) > np.abs(ua["l"][0][0]) * .92; reach = np.linalg.norm(np.array(ua["l"][1]) - np.array(ua["l"][0]))
    if o["mat"] == "limbs": return .0105 * np.maximum.reduce([st_((.80 - armt(P_)) * reach, -.012, .030) * arm * (z > 1.0), st_(-((P_ - [0, 0, NB]) @ unit(np.array([0, -.42, 1.]))), .004, .045) * (z > 1.2) * ~arm, st_(z - .510, -.012, .045) * (z < 1.2) * ~arm, st_(.190 - z, -.008, .016) * .45])
    if o["mat"] == "under": return np.full(len(P_), .0095)
    if o["mat"] == "shorts": return .0095 * st_(z, .835, .875)
for o in OUT:
    h_ = hidden(o)
    if h_ is not None: print("hidden", o["name"] if "name" in o else o["mat"], (h_ > .001).sum(), "of", len(h_)); o["P"] = o["P"] - o["N"] * h_[:, None]
# ---- write
N0 = g0["nodes"]; sk = g0["skins"][0]; par = {c: i for i, d in enumerate(N0) for c in d.get("children", [])}; keep = [i for i, d in enumerate(N0) if "mesh" not in d]; re_ = {o: k for k, o in enumerate(keep)}; nodes = []
for i in keep:
    d = {k: v for k, v in N0[i].items() if k in ("name", "translation", "rotation", "scale")}; ch_ = [re_[c] for c in N0[i].get("children", []) if c in re_]
    if ch_: d["children"] = ch_
    nodes.append(d)
buf = bytearray(); views, accs, meshes, mats = [], [], [], []
def push(a, target=None, stride=None):
    while len(buf) % 4: buf.append(0)
    d = dict(buffer=0, byteOffset=len(buf), byteLength=a.nbytes)
    if target: d["target"] = target
    if stride: d["byteStride"] = stride
    views.append(d); buf.extend(a.tobytes()); return len(views) - 1
def acc(a, ct, ty, norm=False, target=34962, stride=None, mm=False):
    d = dict(bufferView=push(a, target, stride), componentType=ct, count=len(a), type=ty)
    if norm: d["normalized"] = True
    if mm: d["min"], d["max"] = a.min(0).tolist(), a.max(0).tolist()
    accs.append(d); return len(accs) - 1
JN = [N0[j]["name"] for j in sk["joints"]]; col = np.array([BN.index(n) if n in BN else -1 for n in JN]); a0 = g0["accessors"][sk["inverseBindMatrices"]]; v0 = g0["bufferViews"][a0["bufferView"]]; ibm = np.frombuffer(bin0, "<f4", a0["count"] * 16, v0.get("byteOffset", 0) + a0.get("byteOffset", 0)).reshape(-1, 16); hi = JN.index("head"); hw_ = np.linalg.inv(ibm[hi].reshape(4, 4).T)
# two extra joints, so the eyes can move
ex = []
for nm, (c, r) in zip(("eye_r", "eye_l"), EYE):
    m = np.eye(4); m[:3, 3] = toY(np.array([c]))[0]; loc = np.linalg.inv(hw_) @ m; R = loc[:3, :3]; R = R / np.linalg.norm(R, axis=0); from_ = Matrix(R.tolist()).to_quaternion(); nodes.append(dict(name=nm, translation=loc[:3, 3].tolist(), rotation=[from_.x, from_.y, from_.z, from_.w])); k_ = len(nodes) - 1; nodes[re_[sk["joints"][hi]]].setdefault("children", []).append(k_); ex.append((k_, np.linalg.inv(m).T.ravel()))
ibm2 = np.concatenate([ibm, np.array([e[1] for e in ex])]).astype("<f4"); joints = [re_[j] for j in sk["joints"]] + [e[0] for e in ex]; nj = len(JN)
groups = {}; 
for o in OUT: groups.setdefault("cloth_" + o["mat"] if o["mat"] in ("tee", "shorts") else ("face" if o["mat"] == "face" else "faceh") if o["M"] is not None else "eyes" if o["mat"] == "eye" else "hair" if o["mat"] == "hair" else "fuzz" if o["mat"] == "bodyhair" else "cloth_" + o["mat"] if o["mat"] in ("tee", "shorts") else "body", []).append(o)
mi = {}; tot = 0; mesh_nodes = []; stats = {}
for gname, L in groups.items():
    prims = []; by = {}
    for o in L: by.setdefault(o["mat"], []).append(o)
    for mt, Q in by.items():
        k = np.cumsum([0] + [len(o["P"]) for o in Q]); cat_ = lambda key: np.concatenate([o[key] for o in Q]); P, Nn, T4, U0, U1, C4, F, Wt = cat_("P"), cat_("N"), cat_("T"), cat_("U"), cat_("U1"), cat_("C"), np.concatenate([o["F"] + a for o, a in zip(Q, k)]), cat_("W"); n = len(P); JJ = np.zeros((n, nj + 2)); ok = col >= 0; JJ[:, :nj][:, ok] = Wt[:, col[ok]]
        if mt == "eye": JJ[:] = 0; z_ = 0; [JJ.__setitem__((slice(a, b2), nj + (1 if o["name"] == "eye_l" else 0)), 1) for o, a, b2 in zip(Q, k, k[1:])]
        t4 = np.argsort(-JJ, 1)[:, :4]; w4 = np.take_along_axis(JJ, t4, 1); w4 /= w4.sum(1, keepdims=True); w8 = np.floor(w4 * 255 + .5).astype(int); w8[:, 0] += 255 - w8.sum(1)
        if mt not in mi: mi[mt] = len(mats); mats.append(dict(name=mt, pbrMetallicRoughness=dict(baseColorFactor=[.5, .5, .5, 1], metallicFactor=0, roughnessFactor=.6, baseColorTexture=dict(index=0, texCoord=0)), occlusionTexture=dict(index=0, texCoord=1)))
        n8 = lambda a: np.round(np.clip(a, -1, 1) * 127).astype(np.int8); at_ = dict(POSITION=acc(toY(P).astype("<f4"), 5126, "VEC3", mm=True), NORMAL=acc(np.c_[n8(toY(Nn)), np.zeros(n, np.int8)], 5120, "VEC3", True, stride=4), TANGENT=acc(np.c_[n8(toY(T4[:, :3])), n8(T4[:, 3:])], 5120, "VEC4", True, stride=4), TEXCOORD_0=acc(U0.astype("<f4"), 5126, "VEC2"), TEXCOORD_1=acc(U1.astype("<f4"), 5126, "VEC2"), COLOR_0=acc(np.round(np.clip(C4, 0, 1) * 255).astype(np.uint8), 5121, "VEC4", True, stride=4), JOINTS_0=acc(t4.astype(np.uint8), 5121, "VEC4", stride=4), WEIGHTS_0=acc(w8.astype(np.uint8), 5121, "VEC4", True, stride=4))
        pr = dict(attributes=at_, indices=acc(F.ravel().astype("<u4" if n > 65534 else "<u2"), 5125 if n > 65534 else 5123, "SCALAR", target=34963), material=mi[mt]); stats[mt] = len(F)
        NM_ = list(M) if gname.startswith("face") else list(L[0]["M"]) if L[0]["M"] is not None and gname.startswith("cloth_") else []
        if NM_:
            pr["targets"] = []
            for m_ in NM_:
                d = np.concatenate([o["M"][m_] for o in Q]); dn_ = np.zeros_like(P)
                if mt == "face" or gname.startswith("cloth_"): dn_ = nrm(P + d, F) - nrm(P, F)
                pr["targets"].append(dict(POSITION=acc(toY(d).astype("<f4"), 5126, "VEC3", mm=True), NORMAL=acc(toY(dn_).astype("<f4"), 5126, "VEC3")))
        prims.append(pr); tot += len(F)
    d = dict(name=gname, primitives=prims)
    if NM_: d["weights"] = [0.] * len(NM_); d["extras"] = dict(targetNames=NM_)
    meshes.append(d); nodes.append(dict(name="m_" + gname, mesh=len(meshes) - 1, skin=0)); mesh_nodes.append(len(nodes) - 1)
ib = acc(ibm2, 5126, "MAT4", target=None); roots = [re_[r] for r in g0["scenes"][0]["nodes"] if r in re_] + mesh_nodes
import base64
img = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="); views.append(dict(buffer=0, byteOffset=len(buf), byteLength=len(img))); buf.extend(img)
while len(buf) % 4: buf.append(0)
G = dict(asset=dict(version="2.0"), images=[dict(bufferView=len(views) - 1, mimeType="image/png")], textures=[dict(source=0)], extensionsUsed=["KHR_mesh_quantization"], extensionsRequired=["KHR_mesh_quantization"], scene=0, scenes=[dict(nodes=roots)], nodes=nodes, meshes=meshes, materials=mats, skins=[dict(joints=joints, inverseBindMatrices=ib)], accessors=accs, bufferViews=views, buffers=[dict(byteLength=len(buf))]); j = json.dumps(G, separators=(",", ":"), default=float).encode(); j += b" " * (-len(j) % 4)
open(S + "/stage/avatar.glb", "wb").write(struct.pack("<III", 0x46546C67, 2, 28 + len(j) + len(buf)) + struct.pack("<II", len(j), 0x4E4F534A) + j + struct.pack("<II", len(buf), 0x004E4942) + bytes(buf)); print("avatar", tot, "triangles", round((len(j) + len(buf)) / 1e6, 1), "MB", stats)
