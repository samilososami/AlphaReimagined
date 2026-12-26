#!/usr/bin/env python3
"""ZV-E10 simulada por Wi-Fi, con su máquina de estados real (documentada en zv-e10-creators-app-patcher):
la tarjeta solo existe si se abre con SDIO_OpenSession en modo 1 y se pide «elige el smartphone».
uso: fakecam.py carpeta [--mode card|picked|pcremote|plain] [--late s] [--kbps N] [--drop N] [--nopartial] [--short N] [--limit N [--span] [--mute]] [--port N] [--dport N]"""
import os,sys,socket,struct,threading,time,io,argparse
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from PIL import Image
a=argparse.ArgumentParser(); a.add_argument('dir'); a.add_argument('--mode',default='card'); a.add_argument('--late',type=float,default=0); a.add_argument('--kbps',type=int,default=0); a.add_argument('--drop',type=int,default=0); a.add_argument('--nopartial',action='store_true'); a.add_argument('--short',type=int,default=0); a.add_argument('--limit',type=int,default=0); a.add_argument('--span',action='store_true'); a.add_argument('--mute',action='store_true'); a.add_argument('--port',type=int,default=15740); a.add_argument('--dport',type=int,default=64321); A=a.parse_args()
files=sorted((f for f in os.listdir(A.dir) if f.split('.')[-1] in('JPG','ARW','MP4')),key=lambda f:os.path.getmtime(os.path.join(A.dir,f)))
CARD,PICK=0x00010001,0x00F10001; day=lambda f: time.strftime('%Y-%m-%d',time.localtime(os.path.getmtime(os.path.join(A.dir,f))))
days=sorted({day(f) for f in files}); D={0x40000010+i*16:d for i,d in enumerate(days)}; H={0x10000+i:f for i,f in enumerate(files)}; picked=list(H)[-3:]
drop={'n':A.drop}; s8=lambda t: b'\0' if not t else bytes([len(t)+1])+(t+'\0').encode('utf-16le'); arr=lambda v,f: struct.pack('<I',len(v))+b''.join(struct.pack(f,x) for x in v)
fmt={'JPG':0x3801,'ARW':0xB101,'MP4':0x300D}; thumbs={}; path=lambda f: os.path.join(A.dir,f)
def cover(f): return path(f) if f.endswith('JPG') else path('.'+f+'.jpg')
def thumb(f):
    if f not in thumbs:
        im=Image.open(cover(f)); im.draft('RGB',(400,400)); im=im.convert('RGB'); im.thumbnail((160,120)) if im.width>=im.height else im.thumbnail((120,160))
        c=Image.new('RGB',(160,120) if im.width>=im.height else (120,160)); c.paste(im,((c.width-im.width)//2,(c.height-im.height)//2)); b=io.BytesIO(); c.save(b,'JPEG',quality=85); thumbs[f]=b.getvalue()
    return thumbs[f]
def info(h):
    if h in D: return struct.pack('<IHHIHIIIIIIIHII',CARD,0x3001,0,0,0,0,0,0,0,0,0,0,1,0,0)+s8(D[h])+s8('')+s8('')+s8('')
    f=H[h]; w,hh=Image.open(cover(f)).size; d=time.strftime('%Y%m%dT%H%M%S',time.localtime(os.path.getmtime(path(f))))
    return struct.pack('<IHHIHIIIIIIIHII',CARD,fmt[f[-3:]],0,min(os.path.getsize(path(f)),0xFFFFFFFF),0x3801,9000,160,120,w,hh,24,0,0,0,0)+s8(f)+s8(d)+s8(d)+s8('')
def recvn(c,n):
    b=b''
    while len(b)<n:
        x=c.recv(n-len(b))
        if not x: raise EOFError
        b+=x
    return b
def pkt(c): n,t=struct.unpack('<II',recvn(c,8)); return t,recvn(c,n-8)
send=lambda c,t,b: c.sendall(struct.pack('<II',8+len(b),t)+b)
def data(c,tid,b):
    send(c,9,struct.pack('<IQ',tid,len(b))); f=io.BytesIO(b)
    while True:
        x=f.read(65536)
        if len(x)<65536: send(c,12,struct.pack('<I',tid)+x); return
        send(c,10,struct.pack('<I',tid)+x); A.kbps and time.sleep(len(x)/1000/A.kbps)
class Steer:
    """El lado remoto: ajustes con los códigos y tipos de la ZV-E10, vista en directo y disparador."""
    def __init__(s):
        s.p={0x5004:[2,0x10,0,[]],0x5005:[4,2,1,[2,4,0x8011,0x8010,6,0x8001,0x8002,0x8003,0x8004,7,0x8012]],0x5007:[4,280,1,[280,320,350,400,450,500,560,630,710,800,900,1000,1100]],0x500A:[4,2,1,[1,2,0x8004,0x8005,0x8006]],
             0x500B:[4,0x8001,1,[0x8001,0x8002,0x8004]],0x500E:[6,1,1,[1,2,3,4,0x8000,0x8053]],0x5010:[3,0,1,[x*1000//3 if x%3==0 else [0,300,700][x%3]+x//3*1000 for x in range(-9,10)]],0x5013:[6,1,1,[1,0x10002,0x18012,0x38005,0x38004,0x48337,0x48311]],
             0xD20D:[6,0x100FA,1,[0x12C000A,0xA000A,0x5000A,0x10002,0x10004,0x10008,0x1000F,0x1001E,0x1003C,0x1007D,0x100FA,0x101F4,0x103E8,0x107D0,0x10FA0]],0xD20F:[4,5500,0,[2500,3200,4500,5500,6500,9900]],0xD21E:[6,400,1,[0xFFFFFF,100,125,160,200,250,320,400,500,640,800,1600,3200,6400,12800]],
             0xD213:[2,1,2,[]],0xD215:[4,0,2,[]],0xD218:[1,68,2,[]],0xD21D:[2,0,2,[]],0xD221:[2,1,2,[]],0xD222:[4,0x11,1,[1,0x10,0x11]],0xD22C:[4,1,1,[1,2,3,0x101,0x102,0x103,0x104]],0xD249:[6,1893,2,[]],0xD252:[2,2,1,[1,2,3]],0xD253:[2,3,1,[1,2,3]],0xD203:[2,1,1,[1,2,3]],0xD211:[2,1,1,[1,2,3,4]],
             0xD25A:[1,0,1,[0,1]],0xD25B:[2,1,2,[]],0xD25C:[6,1000,2,[]],0xD261:[6,0,2,[]],0xD268:[2,1,1,[1,2]]}
        s.n=0; s.shots=[]; s.taken=0; s.half=s.full=False; s.zoom=0; s.log=[]; s.since=time.time(); s.t=time.time()
        j=[f for f in files if f.endswith('JPG')][:6]; s.reel=[Image.open(path(f)).convert('RGB').resize((1100,733)) for f in j]; s.names=j
    fmt={1:'<b',2:'<B',3:'<h',4:'<H',5:'<i',6:'<I'}
    def props(s):
        s.p[0xD215][1]=0x8000|len(s.shots) if s.shots else 0; s.p[0xD213][1]=(2 if time.time()-s.t>.25 else 5) if s.half else 1
        if s.p[0xD21D][1]: s.p[0xD261][1]=int(time.time()-s.since)
        if s.zoom: s.p[0xD25C][1]=max(1000,min(3000,s.p[0xD25C][1]+s.zoom*120))
        o=struct.pack('<Q',len(s.p))
        for k,(t,v,e,l) in s.p.items(): f=s.fmt[t]; o+=struct.pack('<HHBB',k,t,1 if e==1 else 0,e)+struct.pack(f,l[0] if l else 0)+struct.pack(f,v)+(b'\2'+struct.pack('<H',len(l))+b''.join(struct.pack(f,x) for x in l)+struct.pack('<H',len(l))+b''.join(struct.pack(f,x) for x in l) if l else b'\0')
        return o
    def live(s):
        from PIL import ImageEnhance
        s.n+=1; im=s.reel[int(time.time()/8)%len(s.reel)]; k=(s.n%120)/120; d=int(38*(1-abs(2*k-1))); z=s.p[0xD25C][1]/1000; w,h=int(1024/z),int(682/z)
        im=im.crop((d+(1024-w)//2,24+(682-h)//2,d+(1024+w)//2,24+(682+h)//2)).resize((1024,682)); im=ImageEnhance.Brightness(im).enhance(max(.25,min(2,1+s.p[0x5010][1]/4000))); b=io.BytesIO(); im.save(b,'JPEG',quality=70); j=b.getvalue()
        # Los recuadros de enfoque van detrás de la imagen: escala, cuántos son y 24 bytes por cada uno.
        area=s.p[0xD22C][1]; lit=2 if s.p[0xD213][1]==2 or (s.half and time.time()-s.t>.25) else 1; W,H=640,480
        at=[(3,320,240,540,380)] if area==1 and lit==1 else [(2,210+k*58,200,44,48) for k in range(3)] if area==1 else [(4,320,240,270,220)] if area==2 else [(6,400,180,54,60)]
        f=struct.pack('<H6x40xH6xIIH6x',300,0,W,H,len(at))+b''.join(struct.pack('<HHB3xIIII',k,lit,1,x,y,hh,ww) for k,x,y,ww,hh in at)
        return struct.pack('<IIII',136,len(j),136+len(j),len(f))+bytes(120)+j+f
    def set(s,code,d):
        if code not in s.p or s.p[code][2]!=1: return 0x200A
        v=struct.unpack(s.fmt[s.p[code][0]],d)[0]
        if v not in s.p[code][3]: return 0x201C
        s.p[code][1]=v; print('AJUSTE',hex(code),hex(v),flush=True); return 0x2001
    def press(s,code,d):
        v=struct.unpack({1:'<b',2:'<h',4:'<I'}[len(d)],d)[0]; s.log.append((code,v)); print('BOTON',hex(code),v,flush=True)
        if code==0xD2C1: s.half=v==2; s.t=time.time()
        elif code==0xD2C2:
            if v==2 and not s.half: return 0x2002
            if v==2: f=s.names[s.taken%len(s.names)]; s.taken+=1; s.shots.append(('DSC%05d.JPG'%(5000+s.taken),f)); s.p[0xD249][1]-=1
        elif code==0xD2C8 and (s.p[0x500E][1]&0xFFFF)>0x8000: s.p[0xD21D][1]=1 if v==2 else 0; s.since=time.time()
        elif code==0xD2DD: s.zoom=v
        return 0x2001
    def ready(s):
        n,f=s.shots[0]; w,h=Image.open(path(f)).size; d=time.strftime('%Y%m%dT%H%M%S'); return struct.pack('<IHHIHIIIIIIIHII',CARD,0x3801,0,os.path.getsize(path(f)),0x3801,9000,160,120,w,h,24,0,0,0,0)+s8(n)+s8(d)+s8(d)+s8('')
steer=None
def serve(c):
    global steer
    t,b=pkt(c)
    if t==3:
        send(c,4,b''); time.sleep(1); send(c,13,b''); print('probe ->',pkt(c)[0],flush=True); recvn(c,1); return
    send(c,2,struct.pack('<I',1)+bytes(16)+'ZV-E10\0'.encode('utf-16le')+struct.pack('<I',0x10000)); done=0; sess=None; ready=0; sel=0; auth=0
    while True:
        t,b=pkt(c)
        if t!=6: continue
        ph,op,tid=struct.unpack('<IHI',b[:10]); p=struct.unpack(f'<{(len(b)-10)//4}I',b[10:]); rc=0x2001; out=None; extra=(); h=p[0] if p else 0; into=b''
        while ph==2:
            t,x=pkt(c)
            if t in(10,12): into+=x[4:]
            if t==12: break
        rem=sess==0 and auth==3 and op in(0x9209,0x9205,0x9207,0x1008,0x1009)
        if rem and not steer: steer=Steer()
        store=None
        if A.mode=='plain': store=CARD if sess==0 else None     # hay cuerpos que solo enseñan la tarjeta en una sesión corriente
        elif sess==1 and auth==3 and A.mode!='pcremote':
            if sel==2 and time.time()>ready: store=CARD
            elif A.mode=='picked' and sel in(0,1): store=PICK
        ops=[0x1001,0x1002,0x1003,0x1004,0x1005,0x1007,0x1008,0x1009,0x100A,0x101B,0x9201,0x9202,0x9205,0x9207,0x9209,0x9210,0x9212,0x9803,0x9805]+([] if A.nopartial else [0x9211])
        vis=picked if store==PICK else H
        if op==0x1001: out=struct.pack('<HIH',100,17,100)+s8('Sony PTP Extensions')+struct.pack('<H',0)+arr(ops,'<H')+arr([],'<H')*4+s8('Sony Corporation')+s8('ZV-E10')+s8('2.03')+s8('1')
        elif op==0x1002: sess,auth,sel=(0,0,0) if sess is None else (sess,auth,sel); rc=0x2001
        elif op==0x9210: rc=0x201E if sess is not None else 0x2001; sess,auth,sel=(p[1],0,0) if sess is None else (sess,auth,sel)
        elif op==0x1003: sess=None
        elif sess is None: rc=0x2003
        elif op==0x9201: out=bytes(8); auth=p[0] if p[0]==auth+1 else auth; rc=0x2001 if auth==p[0] else 0x2002
        elif rem and op==0x9209: out=steer.props()
        elif rem and op==0x9205: rc=steer.set(h,into)
        elif rem and op==0x9207: rc=steer.press(h,into)
        elif rem and h==0xFFFFC002: out=steer.live()
        elif rem and h==0xFFFFC001:
            if not steer.shots: rc=0x2009
            elif op==0x1008: out=steer.ready()
            else: out=open(path(steer.shots.pop(0)[1]),'rb').read()
        elif op==0x9202: out=struct.pack('<H',300)+arr([0x5005,0xD200],'<H')+arr([0xD2C1],'<H')
        elif op==0x9212:
            if sess!=1 or auth!=3: rc=0x2002
            elif p[1]==1: sel=p[0]; ready=time.time()+1.2
            else: sel=0
        elif op==0x1004: rc,out=(0x2001,arr([store],'<I')) if store else (0x2013,None)
        elif store is None: rc=0x2013
        elif op==0x1007:
            if h!=store: rc=0x2008
            elif p[2]==0: rc=0x2009 if store==CARD else 0x2001; out=None if store==CARD else arr(picked,'<I')
            elif p[2]==0xFFFFFFFF: out=arr(list(D) if store==CARD else picked,'<I')
            elif p[2] in D: out=arr([k for k,f in H.items() if day(f)==D[p[2]]],'<I')
            else: rc=0x2009
        elif op==0x1008: out=info(h)
        elif h not in vis: rc=0x2009
        elif op==0x100A: out=thumb(H[h])
        elif op==0x9803: rc,out=(0x2009,None) if H[h].endswith('MP4') or p[1]!=0xD8B1 else (0x2001,struct.pack('<I',len(thumb(H[h])))+thumb(H[h]))
        elif op==0x101B: rc=0x2009
        elif op in(0x1009,0x9211):
            off=0 if op==0x1009 else p[1]|p[2]<<32
            if off==0: done+=1; print('GET' if op==0x1009 else 'TROZO',H[h],flush=True)
            if drop['n'] and done>drop['n']: drop['n']=0; print('CORTE',flush=True); c.shutdown(2); return
            with open(path(H[h]),'rb') as f: f.seek(off); out=f.read() if op==0x1009 else f.read(min(p[3],A.short or p[3]))
            # Rellena lo que no ha leído: solo valen los primeros --limit bytes, o hasta el siguiente múltiplo con --span
            if op==0x9211:
                good=len(out)
                if A.limit and not (A.span and off%3145728==0 and (p[3]==3145728 or off)): good=min(good,A.limit-off%A.limit if A.span else A.limit)
                out=out[:good]+b'\xff'*(len(out)-good); extra=() if A.mute else (good,)
        else: rc=0x2005
        if out is not None and rc==0x2001: data(c,tid,out)
        if rc!=0x2001 or op in(0x9210,0x9212): print(hex(op),[hex(x) for x in p],'->',hex(rc),flush=True)
        send(c,7,struct.pack('<HI',rc,tid)+b''.join(struct.pack('<I',v) for v in extra))
def run(c):
    try: serve(c)
    except Exception as e: print('fin',type(e).__name__,e,flush=True)
    finally: c.close()
class Web(BaseHTTPRequestHandler):
    """Como la de verdad: publica sus fichas en el 64321, pero ahí no hay ninguna foto."""
    def do_GET(s):
        b={'/dd.xml':b'<root xmlns="urn:schemas-upnp-org:device-1-0"><device><friendlyName>ZV-E10</friendlyName></device></root>',
           '/DigitalImagingDesc.xml':b'<X_DigitalImagingDeviceInfo><X_ServerVersion>3.00</X_ServerVersion><X_PTP_Versions>3.00</X_PTP_Versions><X_PTP_PairingNecessity>Unnecessary</X_PTP_PairingNecessity></X_DigitalImagingDeviceInfo>'}.get(s.path)
        s.send_response(200 if b else 404); s.send_header('Content-Length',str(len(b or b''))); s.end_headers(); s.wfile.write(b or b'')
    def do_POST(s): s.send_response(404); s.send_header('Content-Length','0'); s.end_headers()
    def log_message(s,*x): print('http',s.path,flush=True)
threading.Thread(target=ThreadingHTTPServer(('0.0.0.0',A.dport),Web).serve_forever,daemon=True).start()
time.sleep(A.late)
s=socket.socket(); s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1); s.bind(('0.0.0.0',A.port)); s.listen(8); print(len(files),'archivos',flush=True)
while True: c,_=s.accept(); threading.Thread(target=run,args=(c,),daemon=True).start()
