"""Pasa los renders PNG a los recursos de la app. uso: pack.py piezas app/src/main [escena|-] [recorridos]"""
import sys,os,glob
from PIL import Image, ImageChops
src,app=sys.argv[1],sys.argv[2]; d=f'{app}/res/drawable-nodpi'; os.makedirs(d,exist_ok=True)
def soften(im):
    # La sombra recogida del suelo llega hasta arriba y hasta abajo del cuadro: la deshacemos antes.
    w,h=im.size; f=[min(1,y/(h*.06))*min(1,(h-1-y)/(h*.10)) for y in range(h)]; m=Image.new('L',(1,h)); m.putdata([int(255*v*v*(3-2*v)) for v in f]); im.putalpha(ImageChops.multiply(im.getchannel('A'),m.resize((w,h)))); return im
def save(n,out,size=None,q=88):
    p=f'{src}/{n}.png'
    if not os.path.exists(p): print('falta',n); return
    im=Image.open(p); im=im.resize(size,Image.LANCZOS) if size else im; im.save(out,'WEBP',quality=q,alpha_quality=92,method=6)
save('cam_front',f'{d}/cam_front.webp'); save('phone',f'{d}/phone.webp',(720,1440))
save('tile_usb',f'{d}/tile_usb.webp',(800,720)); save('tile_wifi',f'{d}/tile_wifi.webp',(800,720)); save('icon',f'{d}/ic_fg.webp',(648,648),92)
def scene(sc):
    # Escena del cable: extremos a tamaño completo, los de en medio más pequeños porque van en movimiento.
    import json; o=f'{app}/assets/scene'; os.makedirs(o,exist_ok=True); names=sorted(os.path.basename(p)[:-4] for p in glob.glob(f'{sc}/c*.png')); last=max(n for n in names if n[1:].isdigit())
    for n in names:
        im=Image.open(f'{sc}/{n}.png'); w,h=im.size
        if n not in('c00',last,'c_none'): im=im.resize((760,760*h//w),Image.LANCZOS)
        soften(im).save(f'{o}/{n}.webp','WEBP',quality=84,alpha_quality=88,method=6)
    d=json.load(open(f'{sc}/{last}.json')); json.dump(dict(aspect=d['aspect'],frames=int(last[1:])+1,path=d['path'],screen=d['screen'][::-1]),open(f'{o}/plan.json','w'))
def moves(mv):
    # Recorridos entre pantallas: wNN hacia la trasera y uNN (cNN en el render) hacia la mesa.
    import shutil; o=f'{app}/assets/move'; os.makedirs(o,exist_ok=True); shutil.copyfile(f'{mv}/lcd.json',f'{o}/lcd.json')
    for p in glob.glob(f'{mv}/[wc][0-9][0-9].png'):
        n=os.path.basename(p)[:-4].replace('c','u'); soften(Image.open(p)).save(f'{o}/{n}.webp','WEBP',quality=88 if n in('w00','w31') else 80,alpha_quality=88,method=6)
if len(sys.argv)>3 and os.path.isdir(sys.argv[3]): scene(sys.argv[3])
if len(sys.argv)>4: moves(sys.argv[4])
