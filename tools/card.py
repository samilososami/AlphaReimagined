#!/usr/bin/env python3
"""Una tarjeta de prueba con fotos que parecen de una ZV-E10 (fecha, objetivo y exposición), hechas con las imágenes de la propia app.
uso: card.py carpeta"""
import os,sys,time,random
from PIL import Image,ImageEnhance,ImageOps
from PIL.TiffImagePlugin import IFDRational as Q
here=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../app/src/main'); d=sys.argv[1]; os.makedirs(d,exist_ok=True); r=random.Random(4)
def load(p): im=Image.open(os.path.join(here,p)).convert('RGBA'); o=Image.new('RGBA',im.size,(214,215,217,255)); o.alpha_composite(im); return o.convert('RGB')
src=[load(p) for p in ('assets/twice/a.webp','assets/twice/b.webp','res/drawable-nodpi/tile_wifi.webp','res/drawable-nodpi/tile_usb.webp','assets/scene/c00.webp')]
lens=['E 30mm F1.4','E PZ 16-50mm F3.5-5.6 OSS','E 55-210mm F4.5-6.3 OSS']; now=time.time()
for i in range(36):
    im=src[i%5] if i%7 else src[1]; w,h=im.size; z=r.uniform(.55,1); cw=int(w*z); ch=min(h,int(cw/1.5)); cw=int(ch*1.5); x=r.randrange(w-cw+1); y=r.randrange(h-ch+1)
    im=im.crop((x,y,x+cw,y+ch)).resize((3000,2000),Image.LANCZOS); im=ImageEnhance.Color(im).enhance(r.uniform(.5,1.6)); im=ImageEnhance.Brightness(im).enhance(r.uniform(.7,1.3)); im=ImageOps.mirror(im) if r.random()<.5 else im
    t=now-86400*[0,0,1,3,3,8,20,21,45][i//4]-i*340; e=im.getexif(); s=time.strftime('%Y:%m:%d %H:%M:%S',time.localtime(t)); e[271]='SONY'; e[272]='ZV-E10'; e[306]=s; e[274]=1
    x=e.get_ifd(0x8769); x[36867]=s; x[36868]=s; x[33434]=Q(1,r.choice([60,125,250,800])); x[33437]=Q(r.choice([14,28,56]),10); x[34855]=r.choice([100,200,800,3200]); x[37386]=Q(r.choice([30,50,210]),1); x[42036]=r.choice(lens)
    f=os.path.join(d,f'DSC{4100+i:05d}.JPG'); im.save(f,quality=88,exif=e); os.utime(f,(t,t))
print(len(os.listdir(d)),'fotos')
