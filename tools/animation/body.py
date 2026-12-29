import os
import bpy,sys
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
S=os.environ["SPOTTER_WORK"]
if not any('mpfb' in a.module for a in bpy.context.preferences.addons): bpy.ops.preferences.addon_enable(module="bl_ext.user_default.mpfb")
for o in list(bpy.data.objects): bpy.data.objects.remove(o)
from bl_ext.user_default.mpfb.services import HumanService, TargetService
m=TargetService.get_default_macro_info_dict(); print(m)
m["gender"]=1.0;m["age"]=0.5;m["muscle"]=0.62;m["weight"]=0.98;m["height"]=0.5;m["proportions"]=0.5
b=HumanService.create_human(macro_detail_dict=m)
# BUILD: sturdy torso and limbs, matched to the photos
import os; T=S+"/dl/mpfb/data/targets/"
for f,w in {"torso/torso-scale-horiz-incr":.55,"torso/torso-scale-depth-incr":.45,"torso/measure-waist-circ-incr":.55,"stomach/stomach-pregnant-incr":.12,"arms/l-upperarm-fat-incr":.5,"arms/r-upperarm-fat-incr":.5,"arms/l-lowerarm-fat-incr":.4,"arms/r-lowerarm-fat-incr":.4,"legs/l-upperleg-fat-incr":.35,"legs/r-upperleg-fat-incr":.35,"legs/l-lowerleg-fat-incr":.35,"legs/r-lowerleg-fat-incr":.35}.items():
    q=T+f+".target.gz"
    if os.path.exists(q): TargetService.load_target(b,q,weight=w,name=os.path.basename(f))
    else: print("missing",f)
r=HumanService.add_builtin_rig(b,"game_engine")
print(b.name,len(b.data.vertices),b.dimensions[:],[x.name for x in b.modifiers])
print([x.name for x in r.data.bones])
print([g.name for g in b.vertex_groups if g.name not in r.data.bones][:60])
for n in ("Hips","pelvis","upperarm_l","lowerarm_l","hand_l","thigh_l","calf_l","foot_l","head","neck_01"):
    if n in r.data.bones: x=r.data.bones[n]; print(n,[round(v,3) for v in x.head_local],[round(v,3) for v in x.tail_local])
bpy.ops.wm.save_as_mainfile(filepath=S+"/human0.blend")
