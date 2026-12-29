"""Skin helpers: rasteriser from mesh to texture, noise in space, skin pores."""
import numpy as np

srgb = lambda a: np.where(a <= .04045, a / 12.92, ((np.maximum(a, 0) + .055) / 1.055) ** 2.4)
gamma = lambda a: np.where(a <= .0031308, a * 12.92, 1.055 * np.maximum(a, 0) ** (1 / 2.4) - .055)
def sm(x): x = np.clip(x, 0, 1); return x * x * (3 - 2 * x)

def raster(uv, attr, size, grow=.10):
    """uv: (n,3,2) in 0..1 with v up, attr: (n,3,k). Returns the picture (row 0 = top) and a coverage mask."""
    out = np.zeros((size, size, attr.shape[2]), np.float32); cov = np.zeros((size, size), bool); P = uv.copy(); P[..., 1] = 1 - P[..., 1]; P = P * size
    for q, a in zip(P, attr):
        x0, y0 = np.maximum(np.floor(q.min(0)).astype(int) - 1, 0); x1, y1 = np.minimum(np.ceil(q.max(0)).astype(int) + 2, size)
        if x1 <= x0 or y1 <= y0: continue
        e0, e1 = q[1] - q[0], q[2] - q[0]; det = e0[0] * e1[1] - e0[1] * e1[0]
        if abs(det) < 1e-9: continue
        gx, gy = np.meshgrid(np.arange(x0, x1) + .5 - q[0, 0], np.arange(y0, y1) + .5 - q[0, 1]); s = (gx * e1[1] - gy * e1[0]) / det; t = (gy * e0[0] - gx * e0[1]) / det; g = grow + 1.2 / max(2., np.sqrt(abs(det))); inside = (s >= -1e-4) & (t >= -1e-4) & (s + t <= 1.0001); near = (s > -g) & (t > -g) & (s + t < 1 + g); C = cov[y0:y1, x0:x1]; m = inside | (near & ~C)
        if not m.any(): continue
        w = np.stack([1 - s - t, s, t], -1)[m]; out[y0:y1, x0:x1][m] = w @ a; C |= inside
        F = FILL.setdefault(id(cov), np.zeros((size, size), bool)); F[y0:y1, x0:x1] |= m
    return out, FILL.pop(id(cov), cov)
FILL = {}

def _hash(i): x = i.astype(np.uint64); x = (x ^ (x >> np.uint64(15))) * np.uint64(0x2C1B3C6D); x &= np.uint64(0xFFFFFFFF); x = (x ^ (x >> np.uint64(12))) * np.uint64(0x297A2D39); x &= np.uint64(0xFFFFFFFF); x ^= x >> np.uint64(15); return x.astype(np.float64) / 4294967296.
def noise(P, f, seed=0):
    """Smooth value noise -1..1 at points P with f waves per metre."""
    Q = P.astype(np.float64) * f + 1000.5 + seed * 17.13; I = np.floor(Q); F = Q - I; F = F * F * (3 - 2 * F); I = I.astype(np.int64); r = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1): h = _hash((I[..., 0] + dx) * 73856093 ^ (I[..., 1] + dy) * 19349663 ^ (I[..., 2] + dz) * 83492791); r = r + h * (F[..., 0] if dx else 1 - F[..., 0]) * (F[..., 1] if dy else 1 - F[..., 1]) * (F[..., 2] if dz else 1 - F[..., 2])
    return r * 2 - 1
def fbm(P, f, n=4, seed=0): return sum(noise(P, f * 2 ** i, seed + i) / 2 ** i for i in range(n)) / (2 - 2 ** (1 - n))

def grow_edges(img, cov, n=24):
    """Fills empty texels next to the islands, so no seam shows."""
    img = img.copy(); cov = cov.copy()
    for _ in range(n):
        if cov.all(): break
        s = np.zeros_like(img); c = np.zeros(cov.shape, np.float32)
        for d, ax in ((1, 0), (-1, 0), (1, 1), (-1, 1)): k = np.roll(cov, d, ax); s += np.roll(img, d, ax) * k[..., None]; c += k
        m = ~cov & (c > 0); img[m] = s[m] / c[m][:, None]; cov |= m
    return img

def pores(n=512, seed=2):
    """Tiling skin structure: small cells with soft lines between them, and fine pores. Returns height 0..1."""
    rng = np.random.default_rng(seed); k = 26; P = (np.stack(np.meshgrid(np.arange(k), np.arange(k), indexing="ij"), -1) + rng.uniform(.08, .92, (k, k, 2))) / k; y, x = np.mgrid[0:n, 0:n] / n; d1 = np.full((n, n), 9.); d2 = d1.copy()
    ci, cj = (y * k).astype(int), (x * k).astype(int)
    for a in range(-1, 2):
        for b in range(-1, 2): q = P[(ci + a) % k, (cj + b) % k]; dy = (q[..., 0] - y + .5) % 1 - .5; dx = (q[..., 1] - x + .5) % 1 - .5; d = np.hypot(dy, dx * 1.25); d2 = np.where(d < d1, d1, np.minimum(d2, d)); d1 = np.minimum(d1, d)
    line = np.clip((d2 - d1) * k * 1.6, 0, 1); h = line ** .5 * .75 + .25 * np.clip(1 - d1 * k, 0, 1)
    for _ in range(420): cy, cx = rng.uniform(0, 1, 2); r = rng.uniform(.004, .009); dy = (y - cy + .5) % 1 - .5; dx = (x - cx + .5) % 1 - .5; h -= .5 * np.exp(-(dx ** 2 + dy ** 2) / r ** 2)
    return (h - h.min()) / (h.max() - h.min())
