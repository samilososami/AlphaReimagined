import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from rig import *
out=sys.argv[1]; job=sys.argv[2]; os.makedirs(out,exist_ok=True); p=lambda n: os.path.join(out,n)
s=reset(); M=materials()
def catcher():
    bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,0)); bpy.context.object.is_shadow_catcher=True
def emis(name,img,k):
    m=bpy.data.materials.new(name); m.use_nodes=True; n=m.node_tree.nodes; l=m.node_tree.links; n.clear()
    t=n.new('ShaderNodeTexImage'); t.image=bpy.data.images.load(img); e=n.new('ShaderNodeEmission'); e.inputs[1].default_value=k; o=n.new('ShaderNodeOutputMaterial'); l.new(t.outputs[0],e.inputs[0]); l.new(e.outputs[0],o.inputs[0]); return m
if job=='turn':
    r=camera(M); studio(); catcher(); N=48; a,b=int(sys.argv[3]),int(sys.argv[4])
    for i in range(a,b):
        r.rotation_euler=(0,0,2*math.pi*i/N)
        shoot((0,-44,17),(0,-.4,2.75),lens=92,res=(1080,760),samples=int(os.environ.get('AR_SAMPLES','40')),out=p(f't{i:02d}.png'))
if job=='front': camera(M); studio(); shoot((0,-60,3.1),(0,0,3.1),ortho=13.4,res=(1500,1000),samples=96,out=p('cam_front.png'))
if job=='back': camera(M); studio(True); shoot((0,60,3.1),(0,0,3.1),ortho=13.4,res=(1500,1000),samples=96,out=p('cam_back.png'))
if job=='phone': r=phone(M); studio(); r.location=(0,0,3); shoot((0,-60,3),(0,0,3),ortho=16.6,res=(900,1800),samples=96,out=p('phone.png'))
if job=='plug': r=plug(M); r.location=(0,0,3); studio(); shoot((0,-60,2),(0,0,2),ortho=4.2,res=(300,700),samples=128,out=p('plug.png'))
if job=='tile_usb':
    camera(M); studio(); pl=plug(M); pl.rotation_euler=(0,-math.pi/2,0); pl.location=(7.0,.25,3.0)
    c=bpy.data.curves.new('k','CURVE'); c.dimensions='3D'; c.bevel_depth=.24; c.bevel_resolution=8; c.resolution_u=40; sp=c.splines.new('BEZIER'); sp.bezier_points.add(1)
    A,B=sp.bezier_points; A.co=(9.8,.25,3.0); A.handle_left=(9,.25,3); A.handle_right=(13.5,.25,3.0); B.co=(15,-9,-1.5); B.handle_left=(16,-4,1.0); B.handle_right=(14,-14,-4)
    o=bpy.data.objects.new('k',c); bpy.context.collection.objects.link(o); c.materials.append(M['orub'])
    shoot((25,-31,14),(6.3,-.6,3.75),lens=126,res=(1000,900),samples=96,out=p('tile_usb.png'))
if job=='tile_wifi':
    camera(M); studio(True); bpy.ops.mesh.primitive_plane_add(size=1,location=(1.45,1.3+.36,3.0),rotation=(math.pi/2,0,math.pi)); o=bpy.context.object; o.scale=(7.5,4.95,1); o.data.materials.append(emis('q',sys.argv[3],1.6))
    shoot((-20,34,13),(.4,0,2.9),lens=118,res=(1000,900),samples=96,out=p('tile_wifi.png'))
if job=='icon':
    c=bpy.data.curves.new('k','CURVE'); c.dimensions='3D'; c.bevel_depth=.52; c.bevel_resolution=16; c.resolution_u=60; c.use_fill_caps=True; sp=c.splines.new('BEZIER'); sp.bezier_points.add(4)
    pts=[((3.25,0,2.55),(3.6,0,3.3),(2.75,0,1.5)),((-1.0,0,-2.25),(1.05,0,-2.25),(-2.35,0,-2.25)),((-3.35,0,0),(-3.35,0,-1.3),(-3.35,0,1.3)),((-1.0,-.35,2.25),(-2.35,-.15,2.25),(1.05,-.8,2.25)),((3.25,-.6,-2.55),(2.75,-.85,-1.5),(3.6,-.4,-3.3))]
    for b,(co,h1,h2) in zip(sp.bezier_points,pts): b.co=co; b.handle_left=h1; b.handle_right=h2
    root=bpy.data.objects.new('R',None); bpy.context.collection.objects.link(root); root.location=(0,0,3)
    o=bpy.data.objects.new('k',c); bpy.context.collection.objects.link(o); c.materials.append(M['orub']); o.parent=root
    L=(-1.02,.55,0)
    lathe('r',[(1.2,0),(1.62,0),(1.66,.04),(1.66,.7),(1.60,.78),(1.42,.78),(1.22,.50),(1.2,0)],M['body'],L,parent=root); lathe('r2',[(1.60,.74),(1.63,.74),(1.63,.80),(1.52,.80),(1.52,.74)],M['steel'],L,parent=root)
    for r,d in ((1.24,.42),(1.08,.30),(.9,.18)): lathe('s',[(r+.15,d),(r,d),(r-.03,d-.02),(r-.03,d-.12)],M['dsteel' if r==1.08 else 'blk'],L,parent=root)
    lathe('g2',[(a,b+.10) for a,b in dome(.88,.34)],M['glass2'],L,parent=root); lathe('g1',[(0,.44),(1.25,.44)]+[(a,b+.47) for a,b in dome(1.25,.32)],M['glass'],L,parent=root)
    studio(); shoot((0,-60,3),(0,0,3),ortho=13.2,res=(1024,1024),samples=64,out=p('icon.png'))
