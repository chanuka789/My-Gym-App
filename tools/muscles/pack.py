"""Puts the muscle pictures into the app: pack.py <work folder> <assets/muscles>"""
import sys, glob, os; from PIL import Image
S, D = sys.argv[1] + "/anat/out/", sys.argv[2]
for f in glob.glob(D + "/*.webp"): os.remove(f)
for f in sorted(glob.glob(S + "*.png")):
    n = os.path.basename(f)[:-4]; i = Image.open(f).convert("RGBA")
    if not n.endswith("_base"):
        a = i.split()[3]
        if a.point(lambda v: 255 if v > 90 else 0).histogram()[255] < 500: continue   # this muscle cannot be seen from this side
        i = Image.new("RGBA", i.size, (255, 255, 255, 0)); i.putalpha(a)
    i.save(f"{D}/{n}.webp", quality=88, method=6)
l = os.listdir(D); print(len(l), "pictures", sum(os.path.getsize(f"{D}/{x}") for x in l) // 1000, "KB", sorted(x[:-5] for x in l))
