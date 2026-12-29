"""PNG renders -> small WebP thumbnails for the app."""
import sys,glob,os; from PIL import Image
import json,shutil
src,dst=sys.argv[1:]; os.makedirs(dst,exist_ok=True)
for f in glob.glob(src+"/*.png"): Image.open(f).convert("RGB").resize((300,300),Image.LANCZOS).save(f"{dst}/{os.path.basename(f)[:-4]}.webp",quality=74,method=6)
# free weights and floor tools show the first exercise instead of an object on the floor
cat=json.load(open(os.environ["SPOTTER_WORK"]+"/kitout/catalog.json"))
for q in cat["equipment"]:
    if not q["solo"]: shutil.copy(f"{dst}/ex_{next(e['id'] for e in cat['exercises'] if e['eq']==q['id'])}.webp",f"{dst}/eq_{q['id']}.webp")
