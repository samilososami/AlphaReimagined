"""Alpha Reimagined - modelado procedural (Blender/bpy). Unidades: 1 = 1 cm.
Frente de la cámara = -Y, arriba = +Z. En vista frontal la empuñadura queda a la izquierda."""
import bpy, bmesh, math, sys, os
from mathutils import Vector, Matrix
FONT=os.environ.get('AR_FONT','')
ORANGE=(0.93,0.16,0.02)

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s=bpy.context.scene; s.render.engine='CYCLES'
    s.cycles.use_denoising=True; s.cycles.denoiser='OPENIMAGEDENOISE'
    s.render.film_transparent=True; s.view_settings.view_transform='AgX'
    s.view_settings.look='AgX - Medium High Contrast'
    s.render.image_settings.file_format='PNG'; s.render.image_settings.color_mode='RGBA'
    s.cycles.max_bounces=8; s.render.use_persistent_data=True
    return s

def mat(name,color,rough=.5,metal=0,**k):
    m=bpy.data.materials.new(name); m.use_nodes=True; b=m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=(*color,1); b.inputs['Roughness'].default_value=rough; b.inputs['Metallic'].default_value=metal
    for a,v in k.items():
        if a in('bump','bscale','btype'): continue
        b.inputs[a.replace('_',' ')].default_value=v
    if 'bump' in k:
        n=m.node_tree.nodes; l=m.node_tree.links
        t=n.new('ShaderNodeTexVoronoi' if k.get('btype')=='v' else 'ShaderNodeTexNoise'); t.inputs['Scale'].default_value=k.get('bscale',40)
        c=n.new('ShaderNodeTexCoord'); l.new(c.outputs['Object'],t.inputs['Vector'])
        bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=k['bump']; bp.inputs['Distance'].default_value=.02
        l.new(t.outputs[0],bp.inputs['Height']); l.new(bp.outputs[0],b.inputs['Normal'])
    return m

def obj(name,me,m,bevel=0,seg=4,parent=None):
    o=bpy.data.objects.new(name,me); bpy.context.collection.objects.link(o); me.materials.append(m)
    for p in me.polygons: p.use_smooth=True
    if bevel:
        b=o.modifiers.new('b','BEVEL'); b.width=bevel; b.segments=seg; b.limit_method='ANGLE'; b.angle_limit=math.radians(40); b.harden_normals=True
    else:
        me.set_sharp_from_angle(angle=math.radians(35))
    if parent: o.parent=parent
    return o

def fillet(pts,seg=10):
    out=[]; n=len(pts)
    for i,(x,y,r) in enumerate(pts):
        p=Vector((x,y)); a=Vector(pts[i-1][:2]); b=Vector(pts[(i+1)%n][:2])
        if r<=0: out.append(p); continue
        u=(a-p).normalized(); v=(b-p).normalized(); ang=u.angle(v); d=min(r/math.tan(ang/2),(a-p).length*.499,(b-p).length*.499); r=d*math.tan(ang/2)
        c=p+(u+v).normalized()*(r/math.sin(ang/2)); s=p+u*d-c; e=p+v*d-c
        t=s.angle_signed(e)
        for k in range(seg+1):
            th=-t*k/seg; out.append(c+Vector((s.x*math.cos(th)-s.y*math.sin(th), s.x*math.sin(th)+s.y*math.cos(th))))
    return out

def prism(name,pts,lo,hi,m,axis='z',bevel=.1,parent=None,seg=4):
    P=fillet(pts); f={'z':lambda a,b,c:(a,b,c),'y':lambda a,b,c:(a,c,b),'x':lambda a,b,c:(c,a,b)}[axis]
    bm=bmesh.new(); A=[bm.verts.new(f(p.x,p.y,lo)) for p in P]; B=[bm.verts.new(f(p.x,p.y,hi)) for p in P]; n=len(P)
    bm.faces.new(A); bm.faces.new(B[::-1])
    for i in range(n): bm.faces.new((A[i],B[i],B[(i+1)%n],A[(i+1)%n]))
    bmesh.ops.remove_doubles(bm,verts=bm.verts,dist=1e-4); bmesh.ops.recalc_face_normals(bm,faces=bm.faces)
    me=bpy.data.meshes.new(name); bm.to_mesh(me); return obj(name,me,m,bevel,seg,parent)

def rrect(cx,cy,w,h,r): return [(cx-w/2,cy-h/2,r),(cx+w/2,cy-h/2,r),(cx+w/2,cy+h/2,r),(cx-w/2,cy+h/2,r)]

def lathe(name,prof,m,center,axis='-y',seg=160,ribs=0,ribamp=0,ribrng=None,parent=None):
    """prof: [(radio, avance)] a lo largo del eje."""
    bm=bmesh.new(); rings=[]
    if ribs: seg=ribs*6
    cx,cy,cz=center
    for i,(r,d) in enumerate(prof):
        ring=[]
        for k in range(seg):
            a=2*math.pi*k/seg; rr=r
            if ribs and ribrng[0]<=i<=ribrng[1] and k%6 in(0,1,2): rr=r+ribamp
            u,v=rr*math.cos(a),rr*math.sin(a)
            ring.append(bm.verts.new({'-y':(cx+u,cy-d,cz+v),'y':(cx+u,cy+d,cz+v),'z':(cx+u,cy+v,cz+d),'x':(cx+d,cy+u,cz+v)}[axis]))
        rings.append(ring)
    for a,b in zip(rings,rings[1:]):
        for k in range(seg): bm.faces.new((a[k],a[(k+1)%seg],b[(k+1)%seg],b[k]))
    for ring in(rings[0],rings[-1]):
        if (ring[0].co-ring[seg//2].co).length>1e-4: bm.faces.new(ring)
    bmesh.ops.remove_doubles(bm,verts=bm.verts,dist=1e-5); bmesh.ops.recalc_face_normals(bm,faces=bm.faces)
    me=bpy.data.meshes.new(name); bm.to_mesh(me); return obj(name,me,m,parent=parent)

def text(body,size,m,loc,rot,parent=None,align='CENTER',ext=.004,spacing=1.05):
    c=bpy.data.curves.new('t','FONT'); c.body=body; c.size=size; c.extrude=ext; c.align_x=align; c.align_y='CENTER'; c.space_character=spacing
    if FONT: c.font=bpy.data.fonts.load(FONT,check_existing=True)
    o=bpy.data.objects.new('t',c); bpy.context.collection.objects.link(o); c.materials.append(m); o.location=loc; o.rotation_euler=rot
    if parent:o.parent=parent
    return o

def ringtext(body,r,size,m,center,start,parent):
    """texto grabado alrededor del frontal del objetivo, mirando a -Y"""
    c=bpy.data.curves.new('m','FONT')
    if FONT: c.font=bpy.data.fonts.load(FONT,check_existing=True)
    ang=start
    for ch in body:
        if ch!=' ':
            o=text(ch,size,m,(center[0]+r*math.sin(ang),center[1],center[2]+r*math.cos(ang)),(math.pi/2,ang,0),parent)
        w={' ':.45,'.':.35,'/':.5,'1':.5,'I':.4,'-':.5}.get(ch,.74)
        ang+=w*size/r*1.12

def materials():
    M={}
    M['body']=mat('body',(.018,.018,.020),.46,bump=.10,bscale=95,Specular_IOR_Level=.5)
    M['deck']=mat('deck',(.022,.022,.024),.40,bump=.06,bscale=120)
    M['grip']=mat('grip',(.010,.010,.011),.62,bump=.9,bscale=9,btype='v')
    M['blk']=mat('blk',(.008,.008,.009),.35); M['gloss']=mat('gloss',(.006,.006,.007),.08,Coat_Weight=1.0,Coat_Roughness=.03)
    M['rub']=mat('rub',(.012,.012,.012),.7); M['steel']=mat('steel',(.62,.62,.63),.24,1); M['dsteel']=mat('dsteel',(.22,.22,.23),.32,1)
    M['orange']=mat('orange',ORANGE,.28,.35,Coat_Weight=.6,Coat_Roughness=.08); M['orub']=mat('orub',(.95,.17,.015),.42,bump=.05,bscale=80,Subsurface_Weight=.08)
    M['white']=mat('white',(.78,.78,.78),.5); M['grey']=mat('grey',(.35,.35,.36),.5); M['red']=mat('red',(.75,.02,.015),.35)
    M['alu']=mat('alu',(.42,.43,.45),.30,1); M['screen']=mat('screen',(.004,.004,.005),.05,Coat_Weight=1.0,Coat_Roughness=.02)
    g=mat('glass',(1,1,1),.0,0,Transmission_Weight=1.0,IOR=1.45); b=g.node_tree.nodes['Principled BSDF']
    b.inputs['Thin Film Thickness'].default_value=430; b.inputs['Thin Film IOR'].default_value=1.9; M['glass']=g
    g2=mat('glass2',(.006,.004,.012),.02,0,IOR=1.8,Coat_Weight=1.0,Coat_Roughness=.0); b=g2.node_tree.nodes['Principled BSDF']
    b.inputs['Thin Film Thickness'].default_value=520; b.inputs['Thin Film IOR'].default_value=2.1; M['glass2']=g2
    return M

def dome(r,h,n=14):
    R=(r*r+h*h)/(2*h); return [(math.sqrt(max(R*R-(R-h+h*i/n)**2,0)) if i<n else 0,h*i/n) for i in range(n+1)]

def camera(M):
    root=bpy.data.objects.new('CAM',None); bpy.context.collection.objects.link(root); P=dict(parent=root)
    O=[(-5.75,1.3,.55),(5.75,1.3,.55),(5.75,-1.0,.75),(-2.75,-1.0,.6),(-3.35,-2.25,.75),(-5.75,-2.25,1.05)]
    prism('lower',O,0,5.02,M['body'],bevel=.16,**P); prism('upper',O,5.06,6.2,M['deck'],bevel=.26,seg=6,**P)
    prism('seam',[(x*.992,y*.985,r) for x,y,r in O],4.9,5.2,M['blk'],bevel=0,**P)
    G=[(-5.79,.95,.4),(-5.79,-2.30,1.08),(-3.32,-2.30,.77),(-2.70,-1.05,.6),(-2.25,-1.05,.1),(-2.25,-.4,.1),(-5,-.2,.1)]
    prism('grip',G[::-1],.42,4.86,M['grip'],bevel=.05,**P)
    # objetivo
    L=(.95,-1.0,3.02)
    lathe('mount0',[(3.0,-.1),(3.0,.05),(2.97,.08),(2.6,.08)],M['blk'],L,**P)
    lathe('orange',[(2.80,0),(2.93,.0),(2.95,.02),(2.95,.20),(2.93,.22),(2.6,.22)],M['orange'],L,**P)
    lathe('steel',[(2.6,.2),(2.86,.2),(2.88,.22),(2.88,.34),(2.86,.36),(2.5,.36)],M['steel'],L,**P)
    lathe('b1',[(2.7,.34),(3.10,.36),(3.18,.44),(3.18,1.10),(3.12,1.16),(2.9,1.16)],M['body'],L,**P)
    lathe('zoom',[(2.95,1.14),(3.08,1.16),(3.12,1.20),(3.12,2.02),(3.08,2.06),(2.9,2.06)],M['rub'],L,ribs=110,ribamp=.05,ribrng=(2,3),**P)
    lathe('b2',[(2.8,2.0),(3.05,2.04),(3.10,2.10),(3.10,2.42),(3.02,2.50),(2.6,2.50)],M['body'],L,**P)
    lathe('face',[(2.74,2.46),(2.74,2.515),(2.90,2.515),(2.90,2.46)],M['orange'],L,**P)
    lathe('b3',[(2.5,2.4),(2.62,2.4),(2.62,3.18),(2.58,3.22),(2.4,3.22)],M['gloss'],L,**P)
    lathe('b4',[(2.2,3.1),(2.38,3.1),(2.38,3.84),(2.32,3.90),(2.16,3.90),(2.12,3.86),(2.10,3.66),(1.50,3.50),(1.46,3.46),(1.44,2.6)],M['body'],L,**P)
    lathe('line',[(3.09,2.16),(3.125,2.17),(3.125,2.29),(3.09,2.30)],M['orange'],L,**P)
    for r,d in((1.44,3.2),(1.30,2.9),(1.14,2.6),(.95,2.35)): lathe('in',[(r+.2,d),(r,d),(r-.04,d-.03),(r-.04,d-.3)],M['blk'],L,**P)
    lathe('g2',[(a,b+2.25) for a,b in dome(1.15,.42)],M['glass2'],L,**P)
    lathe('g1',[(a,b+3.28) for a,b in dome(1.46,.30)]+[(0,3.45)] ,M['glass'],L,**P) if False else None
    g=lathe('g1',[(0,3.18),(1.45,3.18)]+[(a,b+3.22) for a,b in dome(1.45,.34)],M['glass'],L,**P)
    s=1
    ringtext('16-50 mm   F3.5-5.6   PZ OSS',1.83,.21,M['white'],(L[0],L[1]-3.655,L[2]),-1.25,root)
    # disparador, dial, deck
    T=6.2
    lathe('pw',[(.0,-.1),(.86,-.1),(.86,.10),(.82,.14),(.60,.14)],M['blk'],(-4.55,-1.25,T),'z',**P)
    lathe('zl',[(.62,.1),(.78,.1),(.80,.12),(.80,.27),(.76,.31),(.52,.31)],M['rub'],(-4.55,-1.25,T),'z',ribs=42,ribamp=.035,ribrng=(2,3),**P)
    lathe('sh',[(0,.2),(.50,.2),(.50,.38),(.44,.44),(.25,.42),(0,.40)],M['steel'],(-4.55,-1.25,T),'z',**P)
    lathe('rec',[(0,0),(.56,0),(.56,.10),(.50,.15),(0,.13)],M['gloss'],(-3.05,-.15,T),'z',**P); lathe('recd',[(0,.13),(.24,.13),(.24,.155),(0,.155)],M['red'],(-3.05,-.15,T),'z',**P)
    lathe('c1',[(0,0),(.32,0),(.32,.09),(.28,.12),(0,.11)],M['gloss'],(-4.15,.25,T),'z',**P)
    lathe('dial',[(0,-.2),(.98,-.2),(.98,.30),(.92,.36),(.5,.36),(.46,.33),(0,.33)],M['dsteel'],(-4.55,.95,T-.2),'z',ribs=64,ribamp=.04,ribrng=(1,2),**P)
    prism('mic',rrect(-.1,.0,3.3,1.25,.6),T-.05,T+.07,M['blk'],bevel=.05,**P)
    for i in range(17):
        for j in range(6):
            x=-1.5+i*.175+(j%2)*.0875; y=-.42+j*.165
            if abs(x+.1)<1.45: lathe('h',[(0,.0),(.048,.0),(.048,.035),(0,.045)],M['dsteel'],(x,y,T+.055),'z',seg=8,**P)
    prism('shoe',rrect(3.0,.1,2.1,2.0,.12),T-.05,T+.05,M['dsteel'],bevel=.02,**P)
    for sx in(-1,1):
        prism('rail',rrect(3.0+sx*.93,.1,.22,1.9,.05),T+.04,T+.30,M['steel'],bevel=.02,**P); prism('lip',rrect(3.0+sx*.82,.1,.42,1.9,.05),T+.26,T+.33,M['steel'],bevel=.02,**P)
    prism('sb',rrect(3.0,-.8,1.7,.2,.05),T+.02,T+.16,M['steel'],bevel=.02,**P)
    # correas
    for sx in(-1,1):
        bpy.ops.mesh.primitive_torus_add(major_radius=.24,minor_radius=.055,location=(sx*5.86,.15,5.55),rotation=(math.pi/2,0,0)); o=bpy.context.object; o.data.materials.append(M['steel']); o.parent=root
        for p in o.data.polygons:p.use_smooth=True
    lathe('af',[(0,0),(.17,0),(.17,.03),(0,.05)],M['red'],(-2.3,-1.0,5.55),**P); lathe('afr',[(.17,0),(.22,0),(.22,.05),(.17,.05)],M['blk'],(-2.3,-1.0,5.55),**P)
    # puertos lateral derecho
    prism('door',rrect(.25,3.0,1.35,3.7,.2),5.70,5.79,M['rub'],'x',bevel=.04,**P)
    prism('usbm',rrect(.25,3.0,.42,1.06,.2),5.72,5.82,M['steel'],'x',bevel=.01,**P); prism('usbh',rrect(.25,3.0,.30,.92,.145),5.76,5.825,M['blk'],'x',bevel=0,**P)
    # trasera
    B=1.3
    prism('lcdf',rrect(1.45,3.0,8.1,5.5,.34),B-.05,B+.34,M['body'],'y',bevel=.08,**P)
    prism('lcd',rrect(1.45,3.0,7.66,5.08,.16),B+.30,B+.355,M['screen'],'y',bevel=.02,**P)
    W=(-4.25,B,2.55)
    lathe('wh',[(0,-.05),(1.02,-.05),(1.02,.14),(.96,.20),(.62,.20),(.58,.16),(0,.16)],M['dsteel'],W,'y',ribs=70,ribamp=.03,ribrng=(1,2),**P)
    lathe('whp',[(0,.1),(.60,.1),(.60,.19),(.55,.22),(.36,.20),(0,.20)],M['gloss'],W,'y',**P); lathe('whc',[(0,.18),(.33,.18),(.33,.27),(.29,.30),(0,.29)],M['blk'],W,'y',**P)
    for x,z in((-3.35,4.35),(-5.0,4.35),(-3.4,1.05),(-5.05,1.05)): lathe('bt',[(0,-.02),(.33,-.02),(.33,.10),(.28,.14),(0,.12)],M['gloss'],(x,B,z),'y',**P)
    for s,x,z in(('MENU',-3.35,4.85),('Fn',-5.0,4.85),('C2',-5.05,1.52)): text(s,.24,M['white'],(x,B+.004,z),(math.pi/2,0,math.pi),root)
    prism('ply',[(-3.58,1.2,.02),(-3.58,.9,.02),(-3.27,1.05,.02)],B+.13,B+.15,M['white'],'y',bevel=0,**P)
    return root

def phone(M):
    root=bpy.data.objects.new('PHONE',None); bpy.context.collection.objects.link(root); P=dict(parent=root)
    prism('frame',rrect(0,0,7.3,15.6,1.15),-.42,.42,M['alu'],'y',bevel=.20,seg=8,**P)
    prism('gls',rrect(0,0,7.06,15.36,1.03),-.47,-.38,M['screen'],'y',bevel=.05,seg=4,**P)
    for z,h in((3.6,1.9),(1.4,1.0)): prism('btn',rrect(0,z,.28,h,.13),3.62,3.74,M['alu'],'x',bevel=.03,**P)
    return root

def plug(M):
    """conector usb-c apuntando a +Z, con el arranque del cable naranja"""
    root=bpy.data.objects.new('PLUG',None); bpy.context.collection.objects.link(root); P=dict(parent=root)
    prism('tip',rrect(0,0,.84,.26,.128),0,.66,M['steel'],bevel=.02,**P); prism('tipi',rrect(0,0,.66,.12,.05),.4,.665,M['blk'],bevel=0,**P)
    prism('hs',rrect(0,0,1.18,.66,.30),-2.0,.0,M['body'],bevel=.10,seg=6,**P); prism('hs2',rrect(0,0,1.20,.68,.31),-.42,-.34,M['orange'],bevel=.01,**P)
    lathe('sr',[(0,-2.9),(.24,-2.9),(.27,-2.85),(.31,-2.0),(.31,-1.9)],M['orub'],(0,0,0),'z',**P)
    for i in range(4): lathe('sg',[(.2,-2.75+i*.2),(.32,-2.75+i*.2),(.32,-2.66+i*.2),(.2,-2.66+i*.2)],M['orub'],(0,0,0),'z',**P)
    return root

def area(loc,target,size,power,color=(1,1,1),sy=None,shape='RECTANGLE'):
    l=bpy.data.lights.new('a','AREA'); l.energy=power; l.color=color; l.shape=shape; l.size=size; l.size_y=sy or size
    o=bpy.data.objects.new('a',l); bpy.context.collection.objects.link(o); o.location=loc; o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); return o

def studio(back=False,k=1.0):
    s=-1 if not back else 1; t=(0,0,3)
    area((0,s*4,26),t,22,6800*k,shape='ELLIPSE'); area((-24,s*7,9),t,5,5600*k,(.93,.96,1),20); area((24,s*3,9),t,5,5200*k,(1,.97,.93),20)
    area((-4,s*30,13),t,13,3600*k,shape='ELLIPSE'); area((10,-s*22,14),t,10,1500*k)
    w=bpy.data.worlds.new('w'); bpy.context.scene.world=w; w.use_nodes=True; w.node_tree.nodes['Background'].inputs[0].default_value=(.5,.52,.55,1); w.node_tree.nodes['Background'].inputs[1].default_value=.25

def shoot(loc,target,lens=None,ortho=None,res=(1000,800),samples=48,out='o.png',shift=(0,0)):
    s=bpy.context.scene; c=bpy.data.cameras.new('c'); o=bpy.data.objects.new('c',c); bpy.context.collection.objects.link(o); s.camera=o
    o.location=loc; o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); c.clip_end=1000
    if ortho: c.type='ORTHO'; c.ortho_scale=ortho
    else: c.lens=lens
    c.shift_x,c.shift_y=shift; s.render.resolution_x,s.render.resolution_y=res; s.cycles.samples=samples; s.render.filepath=out; bpy.ops.render.render(write_still=True)
