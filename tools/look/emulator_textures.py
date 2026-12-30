"""Only for tests: the virtual phone cannot read ASTC pictures, so this writes small RGBA copies.
emulator_textures.py <stage/tex folder> <out folder>"""
import sys, os, glob, struct, subprocess, tempfile
import numpy as np
from PIL import Image
SRC, OUT = sys.argv[1:3]; ENC = "/opt/filament/astc/bin/astcenc-avx2"; os.makedirs(OUT, exist_ok=True); BLOCK = {0x93B0 + i: b for i, b in enumerate(((4, 4), (5, 4), (5, 5), (6, 5), (6, 6), (8, 5), (8, 6), (8, 8), (10, 5), (10, 6), (10, 8), (10, 10), (12, 10), (12, 12)))}; BLOCK |= {k + 0x20: v for k, v in list(BLOCK.items())}
for f in sorted(glob.glob(SRC + "/*.ktx")):
    b = open(f, "rb").read(); h = struct.unpack("<13I", b[12:64]); fmt, w, ht, levels, kv = h[4], h[6], h[7], h[11], h[12]; o = 64 + kv; srgb = fmt >= 0x93D0
    if fmt not in BLOCK: print("skip", os.path.basename(f), hex(fmt)); open(OUT + "/" + os.path.basename(f), "wb").write(b); continue
    bx, by = BLOCK[fmt]; n = struct.unpack("<I", b[o:o + 4])[0]; d = b[o + 4:o + 4 + n]
    with tempfile.TemporaryDirectory() as t:
        open(t + "/a.astc", "wb").write(struct.pack("<I", 0x5CA1AB13) + bytes((bx, by, 1)) + w.to_bytes(3, "little") + ht.to_bytes(3, "little") + (1).to_bytes(3, "little") + d); subprocess.run([ENC, "-ds" if srgb else "-dl", t + "/a.astc", t + "/a.png", "-silent"], check=True); im = Image.open(t + "/a.png").convert("RGBA")
    k = max(1, max(w, ht) // 256); im = im.resize((w // k, ht // k), Image.BOX) if k > 1 else im; mips = []
    while True:
        mips.append(np.asarray(im).tobytes())
        if im.size == (1, 1): break
        im = im.resize((max(1, im.width // 2), max(1, im.height // 2)), Image.BOX)
    first = Image.frombytes("RGBA", (w // k, ht // k), mips[0]); out = b"\xabKTX 11\xbb\r\n\x1a\n" + struct.pack("<13I", 0x04030201, 0x1401, 1, 0x1908, 0x8C43 if srgb else 0x8058, 0x1908, first.width, first.height, 0, 0, 1, len(mips), 0) + b"".join(struct.pack("<I", len(m)) + m for m in mips); open(OUT + "/" + os.path.basename(f), "wb").write(out)
print(len(os.listdir(OUT)), "files", sum(os.path.getsize(OUT + "/" + x) for x in os.listdir(OUT)) // 1000000, "MB")
