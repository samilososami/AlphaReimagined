#!/usr/bin/env python3
"""Cámara falsa para pruebas: PTP/IP en el 15740 imitando a una Sony (GetPartialObject anunciado pero roto).
uso: fakecam.py carpeta [--kbps N] [--drop N]   (--drop corta la conexión una vez tras N objetos)"""
import os,sys,socket,struct,threading,time,io,argparse
from PIL import Image
a=argparse.ArgumentParser(); a.add_argument('dir'); a.add_argument('--kbps',type=int,default=0); a.add_argument('--drop',type=int,default=0); a.add_argument('--port',type=int,default=15740); A=a.parse_args()
files=sorted(f for f in os.listdir(A.dir) if f.split('.')[-1] in('JPG','ARW','MP4')); H={0x10000+i:f for i,f in enumerate(files)}
drop={'n':A.drop}
s8=lambda t: b'\0' if not t else bytes([len(t)+1])+(t+'\0').encode('utf-16le')
arr=lambda v,f: struct.pack('<I',len(v))+b''.join(struct.pack(f,x) for x in v)
fmt={'JPG':0x3801,'ARW':0xB101,'MP4':0x300D}; thumbs={}
def thumb(f):
    if f not in thumbs:
        p=os.path.join(A.dir,f); src=p if f.endswith('JPG') else os.path.join(A.dir,'.'+f+'.jpg')
        im=Image.open(src); im.draft('RGB',(400,400)); im=im.convert('RGB'); im.thumbnail((160,120)) if im.width>=im.height else im.thumbnail((120,160))
        c=Image.new('RGB',(160,120) if im.width>=im.height else (120,160)); c.paste(im,((c.width-im.width)//2,(c.height-im.height)//2)); b=io.BytesIO(); c.save(b,'JPEG',quality=85); thumbs[f]=b.getvalue()
    return thumbs[f]
def info(h):
    f=H[h]; p=os.path.join(A.dir,f); n=os.path.getsize(p); src=p if f.endswith('JPG') else os.path.join(A.dir,'.'+f+'.jpg'); w,hh=Image.open(src).size
    d=time.strftime('%Y%m%dT%H%M%S',time.localtime(os.path.getmtime(p)))
    return struct.pack('<IHHIHIIIIIIIHII',0x10001,fmt[f[-3:]],0,min(n,0xFFFFFFFF),0x3801,9000,160,120,w,hh,24,0,0,0,0)+s8(f)+s8(d)+s8(d)+s8('')
def recvn(c,n):
    b=b''
    while len(b)<n:
        x=c.recv(n-len(b))
        if not x: raise EOFError
        b+=x
    return b
def pkt(c): n,t=struct.unpack('<II',recvn(c,8)); return t,recvn(c,n-8)
send=lambda c,t,b: c.sendall(struct.pack('<II',8+len(b),t)+b)
def data(c,tid,b=None,path=None):
    n=os.path.getsize(path) if path else len(b); send(c,9,struct.pack('<IQ',tid,n)); f=open(path,'rb') if path else io.BytesIO(b)
    while True:
        x=f.read(65536)
        if len(x)<65536: send(c,12,struct.pack('<I',tid)+x); return
        send(c,10,struct.pack('<I',tid)+x)
        if A.kbps: time.sleep(len(x)/1000/A.kbps)
def serve(c):
    t,b=pkt(c)
    if t==3:
        send(c,4,b''); time.sleep(1); send(c,13,b''); print('probe ->',pkt(c)[0],flush=True)
        try: recvn(c,1)
        except Exception: pass
        return
    send(c,2,struct.pack('<I',1)+bytes(16)+'ZV-E10\0'.encode('utf-16le')+struct.pack('<I',0x10000)); done=0
    while True:
        t,b=pkt(c)
        if t!=6: continue
        _,op,tid=struct.unpack('<IHI',b[:10]); p=struct.unpack(f'<{(len(b)-10)//4}I',b[10:]); rc=0x2001
        if op==0x1001: data(c,tid,struct.pack('<HIH',100,17,100)+s8('Sony PTP Extensions')+struct.pack('<H',0)+arr([0x1001,0x1002,0x1003,0x1004,0x1007,0x1008,0x1009,0x100A,0x101B,0x9803],'<H')+arr([],'<H')*4+s8('Sony Corporation')+s8('ZV-E10')+s8('2.02')+s8('1'))
        elif op in(0x1002,0x1003): pass
        elif op==0x1004: data(c,tid,arr([0x10001],'<I'))
        elif op==0x1007: data(c,tid,arr(list(H),'<I'))
        elif op==0x1008: data(c,tid,info(p[0]))
        elif op==0x100A: data(c,tid,thumb(H[p[0]]))
        elif op==0x9803 and p[1]==0xD8B1: rc=0x2009 if H[p[0]].endswith('MP4') else 0x2001; rc==0x2001 and data(c,tid,struct.pack('<I',len(thumb(H[p[0]])))+thumb(H[p[0]]))
        elif op==0x101B: rc=0x2009
        elif op==0x1009:
            done+=1
            if drop['n'] and done>drop['n']: drop['n']=0; print('CORTE',flush=True); c.shutdown(2); return
            print('GetObject',H[p[0]],flush=True); data(c,tid,path=os.path.join(A.dir,H[p[0]]))
        else: rc=0x2005; print('op?',hex(op),flush=True)
        send(c,7,struct.pack('<HI',rc,tid))
def run(c):
    try: serve(c)
    except Exception as e: print('fin',type(e).__name__,e,flush=True)
    finally: c.close()
s=socket.socket(); s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1); s.bind(('0.0.0.0',A.port)); s.listen(8); print(len(files),'archivos',flush=True)
while True: c,_=s.accept(); threading.Thread(target=run,args=(c,),daemon=True).start()
