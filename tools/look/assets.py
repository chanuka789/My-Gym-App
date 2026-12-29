"""Last step: puts everything the app needs into app/src/main/assets.
assets.py <work folder> <folder with node module meshoptimizer>"""
import sys, os, json, struct, shutil, subprocess, glob
import numpy as np
W, NM = sys.argv[1:3]; HERE = os.path.dirname(os.path.abspath(__file__)); OUT = HERE + "/../../app/src/main/assets"; ST = OUT + "/stage"
shutil.rmtree(ST, ignore_errors=True); [os.makedirs(ST + "/" + d) for d in ("tex", "mat", "ibl")]; os.makedirs(OUT + "/machines", exist_ok=True); L = json.load(open(HERE + "/look.json"))
json.dump(L, open(ST + "/look.json", "w"), separators=(",", ":"))
need = {"pore_n", "light_night", "light_day"}
for g in ("surface", "room", "person"):
    for d in L[g].values():
        t = d.get("tex"); w = d.get("weave")
        if t: need |= {t + s + "_c" for s in (("_night", "_day") if d.get("themed") else ("",))}; need |= set() if d.get("kind") == "eye" else {d.get("normal", t) + "_n"}
        if w: need |= {w + "_n", w + "_c"}
for n in sorted(need): shutil.copy(f"{W}/stage/tex/{n}.ktx", f"{ST}/tex/{n}.ktx")
for m in glob.glob(W + "/stage/mat/*.filamat"): shutil.copy(m, ST + "/mat/")
for t in ("night", "day"): shutil.copy(f"{W}/stage/ibl/{t}/{t}_ibl.ktx", f"{ST}/ibl/{t}_ibl.ktx")
if os.path.exists(W + "/stage/cloth.bin"): shutil.copy(W + "/stage/cloth.bin", ST + "/cloth.bin")
# filled places in the room, for the camera
b = open(W + "/stage/room.glb", "rb").read(); n = struct.unpack("<I", b[12:16])[0]; g = json.loads(b[20:20 + n]); B = b[28 + n:]
def acc(i): a = g["accessors"][i]; v = g["bufferViews"][a["bufferView"]]; k = {"SCALAR": 1, "VEC3": 3}[a["type"]]; dt = {5126: "<f4", 5123: "<u2", 5125: "<u4"}[a["componentType"]]; return np.frombuffer(B, dt, a["count"] * k, v.get("byteOffset", 0) + a.get("byteOffset", 0)).reshape(a["count"], k) if v.get("byteStride", 0) in (0, 12, 4 * k) else None
st = .15; lo = np.array([-7., 0., -6.2]); dim = np.array([94, 26, 96]); G = np.zeros(dim, bool)
for m in g["meshes"]:
    for p in m["primitives"]:
        if g["materials"][p["material"]]["name"] in ("floor",): continue
        P = acc(p["attributes"]["POSITION"]); T = acc(p["indices"])[:, 0].reshape(-1, 3); a, c, d = P[T[:, 0]], P[T[:, 1]], P[T[:, 2]]; k = np.ceil(np.maximum(np.linalg.norm(c - a, axis=1), np.linalg.norm(d - a, axis=1)) / (st * .6)).astype(int).clip(1, 200)
        for q in np.unique(k):
            s = k == q; u, v = [x.ravel() for x in np.meshgrid(np.arange(q + 1) / q, np.arange(q + 1) / q)]; o = u + v <= 1.0001; X = (a[s][:, None] + (c - a)[s][:, None] * u[o][None, :, None] + (d - a)[s][:, None] * v[o][None, :, None]).reshape(-1, 3); I = np.floor((X - lo) / st).astype(int); I = I[((I >= 0) & (I < dim)).all(1)]; G[I[:, 0], I[:, 1], I[:, 2]] = True
D = G.copy()
for ax in range(3): D |= np.roll(G, 1, ax) | np.roll(G, -1, ax)
D[:, 0] = G[:, 0]; open(ST + "/rooms.bin", "wb").write(struct.pack("<3h4f", *dim, *lo, st) + np.packbits(D.ravel(), bitorder="little").tobytes()); print("room", round(100 * D.mean(), 1), "% filled")
pairs = [W + "/stage/avatar.glb", ST + "/avatar.glb", W + "/stage/room.glb", ST + "/room.glb"]
for f in glob.glob(OUT + "/machines/*.glb") + glob.glob(OUT + "/clips/*.bin"): os.remove(f)
for f in sorted(glob.glob(W + "/kitout/machines/*.glb")): pairs += [f, OUT + "/machines/" + os.path.basename(f)]
subprocess.check_call(["node", HERE + "/pack.mjs", NM] + pairs)
for f in glob.glob(W + "/kitout/clips/*.bin"): shutil.copy(f, OUT + "/clips/")
shutil.copy(W + "/kitout/catalog.json", OUT + "/catalog.json"); [os.remove(OUT + "/" + f) for f in ("avatar.glb", "floor.glb") if os.path.exists(OUT + "/" + f)]
print("assets", round(sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(OUT) for f in fs) / 1e6, 1), "MB")
