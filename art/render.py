import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from rig import *
out=sys.argv[1]; job=sys.argv[2]; os.makedirs(out,exist_ok=True); p=lambda n: os.path.join(out,n)
s=reset(); M=materials()
def emis(name,img,k):
    m=bpy.data.materials.new(name); m.use_nodes=True; n=m.node_tree.nodes; l=m.node_tree.links; n.clear()
    t=n.new('ShaderNodeTexImage'); t.image=bpy.data.images.load(img); e=n.new('ShaderNodeEmission'); e.inputs[1].default_value=k; o=n.new('ShaderNodeOutputMaterial'); l.new(t.outputs[0],e.inputs[0]); l.new(e.outputs[0],o.inputs[0]); return m
if job=='front': camera(M); studio(); shoot((0,-60,3.1),(0,0,3.1),ortho=13.4,res=(1500,1000),samples=96,out=p('cam_front.png'))
if job=='phone': r=phone(M); studio(); r.location=(0,0,3); shoot((0,-60,3),(0,0,3),ortho=16.6,res=(900,1800),samples=96,out=p('phone.png'))
if job=='plug': r=plug(M); r.location=(0,0,3); studio(); shoot((0,-60,2),(0,0,2),ortho=4.2,res=(300,700),samples=128,out=p('plug.png'))
if job=='tile_usb':
    camera(M); studio(); pl=plug(M); pl.rotation_euler=(0,-math.pi/2,0); pl.location=(6.36,.25,3.0)
    c=bpy.data.curves.new('k','CURVE'); c.dimensions='3D'; c.bevel_depth=.24; c.bevel_resolution=8; c.resolution_u=40; sp=c.splines.new('BEZIER'); sp.bezier_points.add(1)
    A,B=sp.bezier_points; A.co=(9.16,.25,3.0); A.handle_left=(8.4,.25,3); A.handle_right=(12.9,.25,3.0); B.co=(15,-9,-1.5); B.handle_left=(16,-4,1.0); B.handle_right=(14,-14,-4)
    o=bpy.data.objects.new('k',c); bpy.context.collection.objects.link(o); c.materials.append(M['orub'])
    shoot((25,-31,14),(6.3,-.6,3.75),lens=126,res=(1000,900),samples=96,out=p('tile_usb.png'))
if job=='tile_wifi':
    camera(M); studio(True); bpy.ops.mesh.primitive_plane_add(size=1,location=(1.45,1.3+.36,3.0),rotation=(math.pi/2,0,math.pi)); o=bpy.context.object; o.scale=(7.5,4.95,1); o.data.materials.append(emis('q',sys.argv[3],1.6))
    shoot((-20,34,13),(.4,0,2.9),lens=118,res=(1000,900),samples=96,out=p('tile_wifi.png'))
