"""Packs scanned materials into textures for phone GPUs.
Each material becomes two files: <name>_c (colour) and <name>_n (normal x, normal y, roughness, occlusion).
Files are ASTC in a KTX1 container with a full, filtered mip chain. Roughness grows in small mips where the bumps disappear, so nothing sparkles."""
import os, struct, subprocess, sys, tempfile
import numpy as np
from concurrent.futures import ThreadPoolExecutor
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
ASTC = os.environ.get("ASTCENC", "/opt/filament/astc/bin/astcenc-avx2")
GL = {"4x4": 0x93B0, "5x5": 0x93B2, "6x6": 0x93B4, "8x8": 0x93B7}
srgb = lambda a: np.where(a <= .04045, a / 12.92, ((np.maximum(a, 0) + .055) / 1.055) ** 2.4)
gamma = lambda a: np.where(a <= .0031308, a * 12.92, 1.055 * np.maximum(a, 0) ** (1 / 2.4) - .055)

def read(p, size=None, mode="RGB"):
    im = Image.open(p)
    if im.mode in ("I;16", "I"): im = Image.fromarray((np.asarray(im).astype(np.float32) / 257).clip(0, 255).astype(np.uint8))
    im = im.convert(mode)
    if size and im.size != (size, size): im = im.resize((size, size), Image.LANCZOS)
    a = np.asarray(im).astype(np.float32) / 255; return a if a.ndim == 3 else a[..., None]

def half(a): return (a[0::2, 0::2] + a[1::2, 0::2] + a[0::2, 1::2] + a[1::2, 1::2]) / 4

def write(path, levels, block, srgb_=False, quality="-medium", cw=None):
    """levels: list of float arrays (values 0..1 as they are stored)."""
    out = []
    with tempfile.TemporaryDirectory() as d:
        for i, a in enumerate(levels):
            a = np.clip(a, 0, 1); a = np.concatenate([a, np.ones_like(a[..., :1])], -1) if a.shape[2] == 3 else a
            Image.fromarray(np.round(a * 255).astype(np.uint8), "RGBA").save(f"{d}/{i}.png", compress_level=1)
            subprocess.run([ASTC, "-cs" if srgb_ else "-cl", f"{d}/{i}.png", f"{d}/{i}.astc", block, quality, "-silent"] + (["-cw", *map(str, cw)] if cw else []), check=True)
            out.append(open(f"{d}/{i}.astc", "rb").read()[16:])
    h, w = levels[0].shape[:2]
    with open(path, "wb") as f:
        f.write(bytes([0xAB, 0x4B, 0x54, 0x58, 0x20, 0x31, 0x31, 0xBB, 0x0D, 0x0A, 0x1A, 0x0A])); f.write(struct.pack("<13I", 0x04030201, 0, 1, 0, GL[block], 0x1908, w, h, 0, 0, 1, len(out), 0))
        for b in out: f.write(struct.pack("<I", len(b)) + b + b"\0" * (-len(b) % 4))
    return os.path.getsize(path)

def colour(path, lin, block="6x6", quality="-medium"):
    L = [lin]
    while min(L[-1].shape[:2]) > 4: L.append(half(L[-1]))
    return write(path, [np.concatenate([gamma(l[..., :3]), l[..., 3:]], -1) for l in L], block, True, quality)

def surface(path, nor, rough, ao, block="5x5", quality="-medium"):
    """nor: tangent normals -1..1 (y up), rough and ao 0..1."""
    n = nor / (np.linalg.norm(nor, axis=2, keepdims=True) + 1e-9); L = []; r = rough; o = ao
    while True:
        ln = np.linalg.norm(n, axis=2, keepdims=True); u = n / (ln + 1e-9); v = np.clip((1 - ln) / np.maximum(ln, .2), 0, .25)   # lost bumps -> rougher
        L.append(np.concatenate([u[..., :2] * .5 + .5, np.sqrt(np.sqrt(np.clip(r ** 4 + v, 0, 1))), o], -1))
        if min(n.shape[:2]) <= 4: break
        n, r, o = half(n), half(r), half(o)
    return write(path, L, block, False, quality, (1, 1, .6, .5))

def nor(p, size, k=1.):
    a = read(p, size) * 2 - 1; a[..., :2] *= k; a[..., 2] = np.sqrt(np.clip(1 - a[..., 0] ** 2 - a[..., 1] ** 2, .04, 1)); return a

def height_normal(h, k):
    """Normal map from a tiling height field."""
    gx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * k; gy = (np.roll(h, 1, 0) - np.roll(h, -1, 0)) * k; n = np.stack([-gx, -gy, np.ones_like(h)], -1); return n / np.linalg.norm(n, axis=2, keepdims=True)

class Src:
    def __init__(s, root, name, size): s.r, s.n, s.z = root, name, size; s.d = f"{root}/{name}"; s.f = os.listdir(s.d)
    def _p(s, *keys):
        for k in keys:
            for f in s.f:
                if k.lower() in f.lower() and f.lower().endswith((".jpg", ".png")) and f != s.n + ".png": return f"{s.d}/{f}"
    def col(s): return srgb(read(s._p("_Color", "_diff"), s.z))
    def nor(s, k=1.): return nor(s._p("NormalGL", "nor_gl"), s.z, k)
    def rough(s): return read(s._p("Roughness", "_rough"), s.z, "L")
    def ao(s):
        p = s._p("AmbientOcclusion"); a = s._p("_arm_")
        return read(p, s.z, "L") if p else read(a, s.z)[..., :1] if a else np.ones((s.z, s.z, 1), np.float32)
    def metal(s): p = s._p("Metalness"); return read(p, s.z, "L") if p else None

def neutral(c, keep=0.):
    """Colour scan -> tint map with mean 0.5, so any paint colour can be used. keep = how much of the hue stays."""
    y = (c * np.array([.2126, .7152, .0722])).sum(2, keepdims=True); m = y.mean(); g = y / m * .5; h = c / c.reshape(-1, 3).mean(0) * .5; return np.clip(g * (1 - keep) + h * keep, 0, 1)

SETS = {  # name: (scan, size, colour mode, normal strength, colour block, normal block)
    "rubberfloor": ("Rubber001", 2048, "photo", 1., "6x6", "6x6"), "rubber": ("Rubber004", 512, "tint", 1., "8x8", "6x6"), "vinyl": ("Leather037", 1024, "tint", 1., "8x8", "5x5"),
    "chrome": ("Metal049A", 1024, "tint", 1., "8x8", "6x6"), "brushed": ("Metal009", 1024, "tint", 1., "8x8", "6x6"), "iron": ("Metal046B", 1024, "tint", 1., "8x8", "5x5"), "paint": ("Plastic018A", 512, "tint", 1., "8x8", "5x5"),
    "plastic": ("Plastic013A", 512, "tint", 1., "8x8", "6x6"), "brick": ("PaintedBricks004", 2048, "tint", 1.15, "8x8", "6x6"), "concrete": ("Concrete034", 2048, "photo", 1., "8x8", "8x8"), "plaster": ("PaintedPlaster017", 1024, "tint", 1., "8x8", "6x6"),
    "oak": ("laminate_floor_03", 2048, "photo", 1., "6x6", "8x8"), "ply": ("plywood", 1024, "photo", 1., "6x6", "8x8"), "jersey": ("cotton_jersey", 1024, "tint", 1., "8x8", "5x5"), "stretch": ("bi_stretch", 1024, "tint", 1., "8x8", "5x5"),
    "pique": ("waffle_pique_cotton", 1024, "tint", 1., "8x8", "5x5"), "terry": ("terry_cloth", 1024, "tint", 1., "8x8", "5x5"), "knit": ("Fabric062", 1024, "tint", 1., "8x8", "5x5"), "foam": ("Foam003", 512, "tint", 1., "8x8", "6x6"), "turf": ("Carpet012", 1024, "tint", 1., "8x8", "6x6"),
}
def one(root, out, k):
    scan, size, mode, ns, bc, bn = SETS[k]; s = Src(root, scan, size); c = s.col(); a = colour(f"{out}/{k}_c.ktx", c if mode == "photo" else neutral(c), bc); b = surface(f"{out}/{k}_n.ktx", s.nor(ns), s.rough(), s.ao(), bn)
    return f"{k:12s} {a // 1024:5d} KB {b // 1024:5d} KB  mean colour {np.round(c.reshape(-1, 3).mean(0), 3)} rough {s.rough().mean():.2f}"
if __name__ == "__main__":
    root, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True); ks = sys.argv[3:] or list(SETS)
    with ThreadPoolExecutor(2) as p:
        for r in p.map(lambda k: one(root, out, k), ks): print(r, flush=True)
