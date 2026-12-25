"""Pasa los renders PNG a los recursos de la app."""
import sys,os,glob
from PIL import Image, ImageChops
src,app=sys.argv[1],sys.argv[2]; d=f'{app}/res/drawable-nodpi'; t=f'{app}/assets/turn'; os.makedirs(d,exist_ok=True); os.makedirs(t,exist_ok=True)
def fade(im):
    # La sombra recogida del suelo llega hasta el borde del cuadro: la deshacemos antes.
    w,h=im.size; f=lambda v,a: min(1,max(0,v/a))
    gx=[f(min(x,w-1-x),w*.10) for x in range(w)]; gy=[f(h-1-y,h*.15)*f(y,h*.05) for y in range(h)]
    m=Image.new('L',(w,1)); m.putdata([int(255*v*v*(3-2*v)) for v in gx]); n=Image.new('L',(1,h)); n.putdata([int(255*v*v*(3-2*v)) for v in gy])
    im.putalpha(ImageChops.multiply(im.getchannel('A'),ImageChops.multiply(m.resize((w,h)),n.resize((w,h))))); return im
def save(n,out,size=None,q=88,floor=False):
    p=f'{src}/{n}.png'
    if not os.path.exists(p): print('falta',n); return
    im=Image.open(p); im=im.resize(size,Image.LANCZOS) if size else im; im=fade(im) if floor else im; im.save(out,'WEBP',quality=q,alpha_quality=92,method=6)
save('cam_front',f'{d}/cam_front.webp'); save('cam_back',f'{d}/cam_back.webp'); save('phone',f'{d}/phone.webp',(720,1440)); save('plug',f'{d}/plug.webp')
save('tile_usb',f'{d}/tile_usb.webp',(800,720)); save('tile_wifi',f'{d}/tile_wifi.webp',(800,720)); save('icon',f'{d}/ic_fg.webp',(648,648),92)
for p in sorted(glob.glob(f'{src}/t[0-9][0-9].png')): n=os.path.basename(p)[:-4]; save(n,f'{t}/{n}.webp',q=82,floor=True)
