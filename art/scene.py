"""Escena de conexión: cámara y móvil sobre la mesa, unidos por un cable largo con un lazo.
uso: scene.py salida fotograma|nocable [ancho] [muestras]   (fotograma 0 = suelto ... N-1 = enchufado)"""
import sys,os,json; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from rig import *
from bpy_extras.object_utils import world_to_camera_view as project
N=13; TRAVEL=2.8
out,what=sys.argv[1],sys.argv[2]; W=int(sys.argv[3]) if len(sys.argv)>3 else 1080; SP=int(sys.argv[4]) if len(sys.argv)>4 else 40
H=int(W*1.06); os.makedirs(out,exist_ok=True)
s=reset(); M=materials()

def braid():
    """Trenzado textil: relieve a rombos a lo largo del tubo, con un hilo más oscuro."""
    m=mat('braid',(.90,.17,.02),.66,Sheen_Weight=.08); n=m.node_tree.nodes; l=m.node_tree.links; b=n['Principled BSDF']
    uv=n.new('ShaderNodeUVMap'); sep=n.new('ShaderNodeSeparateXYZ'); l.new(uv.outputs[0],sep.inputs[0])
    def math_(op,a,b_=None,v=None):
        x=n.new('ShaderNodeMath'); x.operation=op; l.new(a,x.inputs[0])
        if b_ is not None: l.new(b_,x.inputs[1])
        if v is not None: x.inputs[1].default_value=v
        return x.outputs[0]
    u=math_('MULTIPLY',sep.outputs[0],v=13.0); v=math_('MULTIPLY',sep.outputs[1],v=2*math.pi*5)
    a=math_('SINE',math_('ADD',u,v)); c=math_('SINE',math_('SUBTRACT',u,v)); h=math_('MULTIPLY',a,c)
    bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.55; bp.inputs['Distance'].default_value=.05; l.new(h,bp.inputs['Height']); l.new(bp.outputs[0],b.inputs['Normal'])
    r=n.new('ShaderNodeValToRGB'); r.color_ramp.elements[0].color=(.36,.035,.002,1); r.color_ramp.elements[1].color=(.90,.125,.006,1); r.color_ramp.elements[0].position=.15; r.color_ramp.elements[1].position=.62
    l.new(math_('ADD',math_('MULTIPLY',h,v=.5),v=.5),r.inputs[0]); l.new(r.outputs[0],b.inputs['Base Color']); return m

def spline(P,k=26):
    """Catmull-Rom centrípeta: curva suave que pasa por todos los puntos."""
    P=[Vector(p) for p in P]; P=[2*P[0]-P[1]]+P+[2*P[-1]-P[-2]]; o=[]
    for i in range(1,len(P)-2):
        p0,p1,p2,p3=P[i-1:i+3]; t0=0; t1=t0+(p1-p0).length**.5; t2=t1+(p2-p1).length**.5; t3=t2+(p3-p2).length**.5
        for j in range(k):
            t=t1+(t2-t1)*j/k
            a1=p0*((t1-t)/(t1-t0))+p1*((t-t0)/(t1-t0)); a2=p1*((t2-t)/(t2-t1))+p2*((t-t1)/(t2-t1)); a3=p2*((t3-t)/(t3-t2))+p3*((t-t2)/(t3-t2))
            b1=a1*((t2-t)/(t2-t0))+a2*((t-t0)/(t2-t0)); b2=a2*((t3-t)/(t3-t1))+a3*((t-t1)/(t3-t1)); o.append(b1*((t2-t)/(t2-t1))+b2*((t-t1)/(t2-t1)))
    return o+[P[-2]]

def tube(P,r,m,seg=22):
    bm=bmesh.new(); uvl=bm.loops.layers.uv.new('UVMap'); T=[(P[min(i+1,len(P)-1)]-P[max(i-1,0)]).normalized() for i in range(len(P))]
    nrm=T[0].cross(Vector((0,0,1))).normalized(); rings=[]; L=0; Ls=[]
    for i,(p,t) in enumerate(zip(P,T)):
        if i: nrm=(nrm-t*nrm.dot(t)).normalized(); L+=(p-P[i-1]).length
        bn=t.cross(nrm); Ls.append(L); rings.append([bm.verts.new(p+(nrm*math.cos(2*math.pi*k/seg)+bn*math.sin(2*math.pi*k/seg))*r) for k in range(seg)])
    for i in range(len(P)-1):
        for k in range(seg):
            f=bm.faces.new((rings[i][k],rings[i+1][k],rings[i+1][(k+1)%seg],rings[i][(k+1)%seg])); f.smooth=True
            for lp,(uu,vv) in zip(f.loops,((Ls[i],k/seg),(Ls[i+1],k/seg),(Ls[i+1],(k+1)/seg),(Ls[i],(k+1)/seg))): lp[uvl].uv=(uu,vv)
    bm.normal_update(); me=bpy.data.meshes.new('cable'); bm.to_mesh(me); o=bpy.data.objects.new('cable',me); bpy.context.collection.objects.link(o); me.materials.append(m); return o

# Colocación
cam=camera(M); CA=math.radians(-17); cam.rotation_euler=(0,0,CA); cam.location=(-4.3,5.4,0)
ph=phone(M); PA=math.radians(-7); ph.rotation_euler=(Matrix.Rotation(math.pi/2+PA,4,'Z')@Matrix.Rotation(-math.pi/2,4,'X')).to_euler(); ph.location=(-3.6,-7.2,.44)
rz=lambda v,a: Vector((v[0]*math.cos(a)-v[1]*math.sin(a),v[0]*math.sin(a)+v[1]*math.cos(a),v[2]))
portA=rz((5.80,.25,3.0),CA)+cam.location; dA=rz((1,0,0),CA)
dB=rz((1,0,0),PA); portB=Vector(ph.location)+dB*7.8
def putplug(port,d,roll):
    p=plug(M); p.matrix_world=Matrix.Translation(port)@d.to_track_quat('-Z','Y').to_matrix().to_4x4()@Matrix.Rotation(roll,4,'Z'); return p
path=[]
if what!='nocable':
    i=int(what); gap=TRAVEL*(1-i/(N-1))
    putplug(portA+dA*.02,dA,math.pi/2); endB=portB+dB*(.02+gap); putplug(endB,dB,0)
    a=portA+dA*2.88; b=endB+dB*2.88; g=lambda k: Vector((gap*k,gap*k*math.sin(PA),0))
    P=[a,a+dA*1.2+Vector((0,0,-.12)),(8.0,1.55,1.35),(10.6,.55,.24),(12.6,-1.5,.22),(12.7,-4.1,.22),(10.7,-5.6,.22),(8.4,-4.7,.22),(7.9,-2.5,.24),(9.7,-1.0,.42),(12.3,-1.75,.70),(14.3,-3.9,.30),(14.7,-6.6,.22),
       Vector((13.2,-8.9,.24))+g(.40),b+dB*1.3+Vector((0,-.05,-.10)),b]
    path=spline(P); tube(path,.215,braid())
studio(k=.72)
bpy.ops.mesh.primitive_plane_add(size=300,location=(0,0,0)); bpy.context.object.is_shadow_catcher=True
c=bpy.data.cameras.new('c'); o=bpy.data.objects.new('c',c); bpy.context.collection.objects.link(o); s.camera=o
T=Vector((2.35,-1.35,.6)); o.location=T+Vector((0,-math.cos(math.radians(50)),math.sin(math.radians(50))))*78; o.rotation_euler=(T-o.location).to_track_quat('-Z','Y').to_euler(); c.lens=98; c.clip_end=1000
s.render.resolution_x,s.render.resolution_y=W,H; s.cycles.samples=SP; bpy.context.view_layer.update()
def P2(v): q=project(s,o,Vector(v)); return [round(q.x,4),round((1-q.y)*H/W,4)]   # en unidades de ancho
scr=lambda x,y: ph.matrix_world@Vector((x,-.475,y))   # x,z propios del móvil tumbado
hx,hz=3.38,7.53
info=dict(aspect=H/W,path=[P2(p) for p in path[::6]]+([P2(path[-1])] if path else []),
    screen=[P2(scr(*q)) for q in ((-hx,hz),(-hx,-hz),(hx,-hz),(hx,hz))], port=P2(portA),phone=P2(portB))
name='c_none' if what=='nocable' else f'c{int(what):02d}'
json.dump(info,open(f'{out}/{name}.json','w'))
s.render.filepath=f'{out}/{name}.png'; bpy.ops.render.render(write_still=True)
