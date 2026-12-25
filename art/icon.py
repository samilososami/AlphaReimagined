"""El icono: la marca sola, con su forma y su naranja, y la luz justa para que tenga cuerpo.
uso: icon.py salida.webp"""
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
N=1296; K=2; W=N*K; U=W/108*6.15; C=np.array([W*.5+.05*U,W*.5])     # unidades de la marca -> píxeles
P=[(3.25,-2.55),(2.75,-1.5),(1.05,2.25),(-1,2.25),(-2.35,2.25),(-3.35,1.3),(-3.35,0),(-3.35,-1.3),(-2.35,-2.25),(-1,-2.25),(1.05,-2.25),(2.75,1.5),(3.25,2.55)]
def curve(i):
    a,b,c,d=map(np.array,P[i*3:i*3+4]); t=np.linspace(0,1,700)[:,None]; return a*(1-t)**3+3*b*t*(1-t)**2+3*c*t*t*(1-t)+d*t**3
Q=np.concatenate([curve(i) for i in range(4)]); half=len(Q)//2
def stroke(q,w):
    m=Image.new('L',(W,W),0); d=ImageDraw.Draw(m); r=w*U/2
    for x,y in q*U+C: d.ellipse((x-r,y-r,x+r,y+r),fill=255)
    return m
BOLD=1.08; low,top=stroke(Q[:half+40],BOLD),stroke(Q[half-40:],BOLD)
y,x=np.mgrid[0:W,0:W]/W; k=np.clip(((x-.24)*.45+(y-.26)*.9)/.62,0,1)[...,None]
A,B,D=(np.array(v,float) for v in ((255,112,52),(240,83,28),(226,66,14)))       # arriba, la marca, abajo
paint=np.where(k<.45,A+(B-A)*(k/.45),B+(D-B)*((k-.45)/.55)).astype(np.uint8)
def fill(mask,dark=None):
    im=Image.fromarray(paint).convert('RGBA')
    if dark is not None: im=Image.composite(Image.new('RGBA',(W,W),(150,36,4,255)),im,dark)
    im.putalpha(mask); return im
blur=lambda m,r: m.filter(ImageFilter.GaussianBlur(r*U)); shift=lambda m,dx,dy: Image.fromarray(np.roll(np.asarray(m),(int(dy*U),int(dx*U)),(0,1)))
scale=lambda m,f: m.point(lambda v: int(v*f))
out=Image.new('RGBA',(W,W),(0,0,0,0)); both=Image.fromarray(np.maximum(np.asarray(low),np.asarray(top)))
for dy,r,f in ((.62,.55,.16),(.16,.14,.13)):                                      # sombra en la pared
    s=Image.new('RGBA',(W,W),(92,40,20,255)); s.putalpha(scale(blur(shift(both,0,dy),r),f)); out.alpha_composite(s)
edge=np.asarray(blur(shift(top,-.10,.10),.20),float); near=np.exp(-(((x*W-C[0])/U-1.62)**2+((y*W-C[1])/U)**2)/1.5)     # y la del cruce, solo ahí
out.alpha_composite(fill(low,Image.fromarray((edge*near*.80).astype(np.uint8)))); out.alpha_composite(fill(top))
# Filo de luz por arriba, finísimo.
rim=np.clip(np.asarray(both,float)-np.asarray(shift(both,.0,.055),float),0,255); g=Image.new('RGBA',(W,W),(255,206,176,255)); g.putalpha(scale(blur(Image.fromarray(rim.astype(np.uint8)),.012),.55)); g.putalpha(Image.fromarray(np.minimum(np.asarray(g.getchannel('A')),np.asarray(both)))); out.alpha_composite(g)
out.resize((648,648),Image.LANCZOS).save(sys.argv[1],'WEBP',quality=94,alpha_quality=96,method=6)
