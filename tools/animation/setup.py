import os
import bpy,sys,os,shutil
S=os.environ["SPOTTER_WORK"]
print(bpy.ops.extensions.package_install_files(filepath=S+"/dl/mpfb.zip",repo="user_default",enable_on_install=True))
print([a.module for a in bpy.context.preferences.addons if 'mpfb' in a.module])
bpy.ops.wm.save_userpref()
from bl_ext.user_default.mpfb.services import LocationService
d=LocationService.get_user_data(); print("data",d)
os.makedirs(d,exist_ok=True)
for n in os.listdir(S+"/dl/assets"):
    t=os.path.join(d,n)
    if not os.path.exists(t): shutil.copytree(S+"/dl/assets/"+n,t)
