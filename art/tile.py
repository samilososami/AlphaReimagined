"""Rotula la pantalla de tile_wifi.webp sin volver a renderizar. Sin idioma: solo el nombre de la red.
uso: tile.py imagen fuente"""
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
path,font=sys.argv[1:3]; im=Image.open(path).convert('RGBA'); K=3
Q=[(84,182),(503,231),(503,567),(84,482)]; W,H=766,508           # esquinas de la pantalla en la imagen y su tamaño real
ImageDraw.Draw(im).polygon([(296,300),(499,322),(499,470),(296,432)],fill=(6,6,6,255))
t=Image.new('RGBA',(W,H),(0,0,0,0)); d=ImageDraw.Draw(t); f=lambda s: ImageFont.truetype(font,s)
d.text((440,172),'DIRECT',font=f(70),fill=(240,240,240,255)); d.text((440,250),'AR16',font=f(70),fill=(150,153,157,255)); d.rounded_rectangle((443,352,640,361),4,fill=(240,83,28,255))
A=[];B=[]
for (x,y),(u,v) in zip([(a*K,b*K) for a,b in Q],[(0,0),(W,0),(W,H),(0,H)]): A+=[[x,y,1,0,0,0,-u*x,-u*y],[0,0,0,x,y,1,-v*x,-v*y]]; B+=[u,v]
t=t.transform((im.width*K,im.height*K),Image.PERSPECTIVE,np.linalg.solve(np.array(A,float),np.array(B,float)),Image.BICUBIC).resize(im.size,Image.LANCZOS)
im.alpha_composite(t); im.save(path,'WEBP',quality=90,alpha_quality=92,method=6)
