import os
import sys,json,base64,subprocess,mimetypes,tempfile,os,io
from PIL import Image
# usage: nb.py out.png aspect prompt_file img...
out,aspect,pf,*imgs=sys.argv[1:]
parts=[{"text":open(pf).read()}]
for p in imgs:
    im=Image.open(p).convert("RGB"); im.thumbnail((1536,1536)); b=io.BytesIO(); im.save(b,"JPEG",quality=92)
    parts.append({"inline_data":{"mime_type":"image/jpeg","data":base64.b64encode(b.getvalue()).decode()}})
model=os.environ.get("NB_MODEL","gemini-3-pro-image")
body={"contents":[{"role":"user","parts":parts}],"generationConfig":{"responseModalities":["TEXT","IMAGE"],"imageConfig":{"aspectRatio":aspect,"imageSize":os.environ.get("NB_SIZE","2K")}}}
f=tempfile.NamedTemporaryFile("w",suffix=".json",delete=False); json.dump(body,f); f.close()
r=subprocess.run(["curl","-s","-m","280",f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent","-H","x-goog-api-key: dummy","-H","Content-Type: application/json","-d","@"+f.name],capture_output=True,text=True)
d=json.loads(r.stdout or "{}"); os.unlink(f.name)
if "error" in d: print("ERR",d["error"].get("code"),d["error"].get("message")[:400]); sys.exit(1)
ok=False
for c in d.get("candidates",[]):
    for p in c.get("content",{}).get("parts",[]):
        i=p.get("inlineData")
        if i and not p.get("thought"): open(out,"wb").write(base64.b64decode(i["data"])); ok=True
        elif "text" in p: print(p["text"][:300])
print("saved" if ok else json.dumps(d)[:500],out,d.get("usageMetadata",{}).get("totalTokenCount"))
