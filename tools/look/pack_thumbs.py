"""Puts the still pictures of thumbs.js into the app: pack_thumbs.py <folder with png> <assets/thumbs>"""
import sys, os, glob; from PIL import Image
from concurrent.futures import ThreadPoolExecutor
S, D = sys.argv[1:3]
for f in glob.glob(D + "/*.webp") + glob.glob(D + "/*/*.webp"): os.remove(f)
def one(f): t, n = os.path.basename(f)[:-4].split("_", 1); os.makedirs(f"{D}/{t}", exist_ok=True); o = f"{D}/{t}/{n}.webp"; Image.open(f).convert("RGB").resize((478, 520), Image.LANCZOS).save(o, quality=74, method=6); return os.path.getsize(o)
with ThreadPoolExecutor(4) as x: z = list(x.map(one, glob.glob(S + "/*.png")))
print(len(z), "pictures", round(sum(z) / 1e6, 1), "MB")
