"""Recorridos de la cámara entre pantallas, sobre el mismo lienzo que la escena del cable.
uso: moves.py salida cable|wifi fotograma|desde-hasta total [ancho] [muestras]   (0 = de frente, en la portada)
     moves.py salida plan total                                      (esquinas de la pantalla trasera)"""
import sys,os,json; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
what=sys.argv[2]; total=int(sys.argv[4] if what!='plan' else sys.argv[3]); frames=[int(v) for v in sys.argv[3].split('-')] if what!='plan' else [0]; frames=list(range(frames[0],frames[-1]+1))
if what!='plan':
    # La escena del cable ya sabe colocar el móvil y el cable: la reutilizamos sin que llegue a renderizar.
    import types
    src=open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'scene.py')).read()
from rig import *
from bpy_extras.object_utils import world_to_camera_view as project
out=sys.argv[1]; os.makedirs(out,exist_ok=True)
W=int(sys.argv[5]) if len(sys.argv)>5 else 760; SP=int(sys.argv[6]) if len(sys.argv)>6 else 24; H=int(W*1.06)
smooth=lambda v: v*v*v*(v*(6*v-15)+10)
part=lambda t,a,b: smooth(min(1,max(0,(t-a)/(b-a))))
mix=lambda a,b,f: a+(b-a)*f
HOME=dict(angle=37.5,at=Vector((0,0,0)),target=Vector((0,-.4,2.75)),elev=18.0,dist=46.0,lens=107.0,shift=0.0)
CABLE=dict(angle=-17.0,at=Vector((-4.3,5.4,0)),target=Vector((2.35,-1.35,.6)),elev=50.0,dist=78.0,lens=98.0,shift=0.0)
BACK=dict(angle=174.0,at=Vector((0,0,0)),target=Vector((0,0,3.1)),elev=5.0,dist=45.0,lens=107.0,shift=-.185)

def view(cam,p,q,f):
    g=lambda k: mix(p[k],q[k],f)
    cam.rotation_euler=(0,0,math.radians(g('angle'))); cam.location=g('at')
    c=bpy.data.cameras.new('c'); o=bpy.data.objects.new('c',c); bpy.context.collection.objects.link(o); bpy.context.scene.camera=o
    e=math.radians(g('elev')); T=g('target'); o.location=T+Vector((0,-math.cos(e),math.sin(e)))*g('dist'); o.rotation_euler=(T-o.location).to_track_quat('-Z','Y').to_euler()
    c.lens=g('lens'); c.shift_y=g('shift'); c.clip_end=1000; return o

s=reset(); s.render.resolution_x,s.render.resolution_y=W,H; s.cycles.samples=SP
if what=='plan':
    cam=bpy.data.objects.new('CAM',None); bpy.context.collection.objects.link(cam); rows=[]
    for i in range(total):
        o=view(cam,HOME,BACK,smooth(i/(total-1))); bpy.context.view_layer.update()
        corners=[cam.matrix_world@Vector((x,1.3+.36,z)) for x,z in ((5.28,5.54),(-2.38,5.54),(-2.38,.46),(5.28,.46))]   # vista desde atrás: arriba izquierda y en el sentido del reloj
        facing=(cam.matrix_world.to_3x3()@Vector((0,1,0))).dot((o.location-corners[0]).normalized())
        rows.append([[round(q.x,4),round((1-q.y)*H/W,4)] for q in (project(s,o,c) for c in corners)] if facing>.12 else None)
    json.dump(rows,open(f'{out}/lcd.json','w')); sys.exit()
# La cámara se construye una vez; en cada fotograma solo se mueve.
M=materials()
if what=='wifi':
    cam=camera(M); studio()
    def pose(t): view(cam,HOME,BACK,smooth(t))
else:
    # Móvil y cable salen de la propia escena final, y entran cada uno por su lado.
    body=src[src.index('def braid'):src.index('# Colocación')]
    exec(body); cam=camera(M); cam.rotation_euler=(0,0,math.radians(CABLE['angle'])); cam.location=CABLE['at']
    place=src[src.index('ph=phone(M)'):src.index('studio(k=.72)')].replace("what!='nocable'",'True').replace('int(what)','0').replace('N-1','12')
    CA=math.radians(-17); TRAVEL=2.8; before=set(bpy.context.scene.objects); exec(place)
    new=[o for o in bpy.context.scene.objects if o not in before and o.parent is None]
    slide=bpy.data.objects.new('cable+',None); bpy.context.collection.objects.link(slide)
    for o in new:
        if o is not ph: o.parent=slide
    rest=Vector(ph.location); studio(); lamps=[(o.data,o.data.energy) for o in bpy.context.scene.objects if o.type=='LIGHT']
    def pose(t):
        slide.location=dA*30*(1-part(t,.30,1)); ph.location=rest+Vector((-13,-15,0))*(1-part(t,.18,.92)); f=part(t,0,.86)
        for l,e in lamps: l.energy=e*mix(1,.72,f)
        view(cam,HOME,CABLE,f)
bpy.ops.mesh.primitive_plane_add(size=300,location=(0,0,0)); bpy.context.object.is_shadow_catcher=True
for index in frames:
    f=f'{out}/{what[0]}{index:02d}.png'
    if os.path.exists(f): continue
    pose(index/(total-1)); s.render.filepath=f; bpy.ops.render.render(write_still=True)
