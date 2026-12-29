import sys,glob,os; from PIL import Image,ImageDraw
d,out,*ids=sys.argv[1:]; S=260; per=3; n=len(ids); rows=(n+per-1)//per; c=Image.new('RGB',(per*4*S//1+per*8,rows*(S+16)),'white'); g=ImageDraw.Draw(c)
for i,e in enumerate(ids):
    for k in range(4):
        f=f"{d}/{e}_{k}.jpg"
        if os.path.exists(f): c.paste(Image.open(f).resize((S,S)),(i%per*(4*S+8)+k*S,i//per*(S+16)+14))
    g.text((i%per*(4*S+8)+3,i//per*(S+16)+1),e,fill='black')
c.save(out,quality=88)
