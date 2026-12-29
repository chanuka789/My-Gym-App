import os
import mediapipe as mp,numpy as np,sys
from mediapipe.tasks.python import vision,BaseOptions
S=os.environ["SPOTTER_WORK"]
d=vision.FaceLandmarker.create_from_options(vision.FaceLandmarkerOptions(base_options=BaseOptions(model_asset_path=S+"/dl/face_landmarker.task"),num_faces=1,min_face_detection_confidence=.2,min_face_presence_confidence=.2))
for n in sys.argv[1:]:
    im=mp.Image.create_from_file(f"{S}/img/{n}.png"); r=d.detect(im)
    if not r.face_landmarks: print(n,"no face"); continue
    a=np.array([(p.x,p.y,p.z) for p in r.face_landmarks[0]]); np.save(f"{S}/img/{n}.npy",a); print(n,len(a),"nose",a[1].round(3),"chin",a[152].round(3),"L/R",a[234].round(3),a[454].round(3))
