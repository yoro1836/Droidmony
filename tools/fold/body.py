# The body of the phone in Blender. 1 unit = 1 cm, all measures below in mm. x: right, y: up, z: towards the one who looks at the open inner screen.
import bpy, math, bmesh
from mathutils import Matrix, Vector
H,HALF,T=156.8,72.1,4.5; F=T/2; AX=2.5; R=9.6; K=.1
OUT=(66.6,150.8); INN=(137.2,149.9)
def mesh(name,v,f,mat=None,smooth=True,parent=None,uv=None,angle=35):
    m=bpy.data.meshes.new(name); m.from_pydata([(a*K,b*K,c*K) for a,b,c in v],[],f); m.update()
    if uv:
        l=m.uv_layers.new(name='UV'); 
        for p in m.polygons:
            for k in p.loop_indices: l.data[k].uv=uv[m.loops[k].vertex_index]
    o=bpy.data.objects.new(name,m); bpy.context.collection.objects.link(o)
    b=bmesh.new(); b.from_mesh(m); 
    if not uv: bmesh.ops.remove_doubles(b,verts=b.verts,dist=1e-6)
    bmesh.ops.recalc_face_normals(b,faces=b.faces); b.to_mesh(m); b.free()
    if smooth:
        for p in m.polygons: p.use_smooth=True
        if angle: m.set_sharp_from_angle(angle=math.radians(angle))
    if mat: m.materials.append(mat)
    if parent: o.parent=parent
    return o
def arc(cx,cy,r,a,b,n): return [(cx+r*math.cos(math.radians(a+(b-a)*k/n)),cy+r*math.sin(math.radians(a+(b-a)*k/n)),math.cos(math.radians(a+(b-a)*k/n)),math.sin(math.radians(a+(b-a)*k/n))) for k in range(n+1)]
def rect(x0,x1,y0,y1,rl,rr,q=24): return arc(x1-rr,y0+rr,rr,-90,0,q)+arc(x1-rr,y1-rr,rr,0,90,q)+arc(x0+rl,y1-rl,rl,90,180,q)+arc(x0+rl,y0+rl,rl,180,270,q)
def circ(cx,cy,r,n=96): return arc(cx,cy,r,0,360-360/n,n-1)
def loft(rings,close0=True,close1=True):
    """rings: lists of (x,y,z), each closed, all as long"""
    n=len(rings[0]); v=[p for r in rings for p in r]; f=[]
    for k in range(len(rings)-1):
        for j in range(n): f.append((k*n+j,k*n+(j+1)%n,(k+1)*n+(j+1)%n,(k+1)*n+j))
    if close0: f.append(tuple(range(n))[::-1])
    if close1: f.append(tuple((len(rings)-1)*n+j for j in range(n)))
    return v,f
def prof(o,p): return [[(x-nx*i,y-ny*i,z) for x,y,nx,ny in o] for i,z in p]
def rnd(z0,z1,r0,r1,bulge=0,n=8):
    """the edge of a slab: rounded at both sides, a little full between"""
    p=[(r0*(1-math.sin(t)),z0+r0*(1-math.cos(t))) for t in [k/n*math.pi/2 for k in range(n+1)]]
    for k in range(1,6): u=k/6; p.append((-bulge*math.sin(u*math.pi),z0+r0+(z1-r1-z0-r0)*u))
    return p+[(r1*(1-math.cos(t)),z1-r1*(1-math.sin(t))) for t in [k/n*math.pi/2 for k in range(n+1)]]
def lathe(cx,cy,p,n=128,close0=False,close1=False):
    """p: (radius, z) from one end to the other"""
    return loft([[(cx+r*math.cos(2*math.pi*k/n),cy+r*math.sin(2*math.pi*k/n),z) for k in range(n)] for r,z in p],close0,close1)
def cutout(o,tools):
    for t in tools:
        m=o.modifiers.new('cut','BOOLEAN'); m.object=t; m.operation='DIFFERENCE'; m.solver='EXACT'; bpy.context.view_layer.objects.active=o; bpy.ops.object.modifier_apply(modifier=m.name); bpy.data.objects.remove(t)
    o.data.set_sharp_from_angle(angle=math.radians(35))
# ---- the outline of the camera's ring: two arcs, two straight sides, a facet at each of the four corners ----
CX,CY=HALF/2,H/2-35.2
W_,Q_,C_=24.6,30.4,-4.2; A0=math.radians(42); PB=(Q_*math.cos(A0),C_+Q_*math.sin(A0)); PA=(W_,11.2); _l=math.dist(PA,PB); FN=((PB[1]-PA[1])/_l,-(PB[0]-PA[0])/_l)
def ring(ins,z,n=48):
    """every side moved inwards by ins, the corners where they then meet"""
    r=Q_-ins; w=W_-ins; k=FN[0]*PA[0]+FN[1]*PA[1]-ins; y1=(k-FN[0]*w)/FN[1]
    # the facet's line and the arc: a point on the line, along it to the circle
    px,py=FN[0]*k,FN[1]*k-C_; dx,dy=-FN[1],FN[0]; b=px*dx+py*dy; q=b*b-(px*px+py*py-r*r); s=-b+math.sqrt(max(q,0)); s2=-b-math.sqrt(max(q,0)); c=[(px+dx*u,py+dy*u+C_) for u in (s,s2)]; e=min(c,key=lambda p:math.dist(p,(PB[0]-ins*.9,PB[1]-ins*.5))); a=math.atan2(e[1]-C_,e[0])
    up=[(r*math.cos(u),C_+r*math.sin(u)) for u in [a+(math.pi-2*a)*j/n for j in range(n+1)]]; dn=[(x,-y) for x,y in up][::-1]; m=8
    right=[(w,-y1+2*y1*j/m) for j in range(m+1)]; left=[(-x,-y) for x,y in right]
    return [(CX+x,CY+y,z) for x,y in right+up+left+dn]
def ring_pts(ins): return [(x,y) for x,y,_ in ring(ins,0)]
def build(M):
    c=bpy.data.objects; col=bpy.context.collection
    rootR=c.new('R',None); rootL=c.new('L',None); top=c.new('phone',None)
    for o in (top,rootR,rootL): col.objects.link(o)
    rootR.parent=top; rootL.parent=top; rootL.location=(0,0,AX*K); Lc=c.new('Lc',None); col.objects.link(Lc); Lc.parent=rootL; Lc.location=(0,0,-AX*K)
    for s,par in ((1,rootR),(-1,Lc)):
        o=rect(0,HALF,-H/2,H/2,1.1,R) if s>0 else rect(-HALF,0,-H/2,H/2,R,1.1)
        v,f=loft(prof(o,rnd(-F,F,.95,.7,.10,10))); fr=mesh('frame'+('R' if s>0 else 'L'),v,f,M['gold'],parent=par,angle=50)
        tools=[]
        def hole(x,z,r,y,d=3,sy=1): 
            q=[(x+r*math.cos(2*math.pi*k/40),z+r*math.sin(2*math.pi*k/40)) for k in range(40)]; v,f=loft([[(a,y-d,b) for a,b in q],[(a,y+d,b) for a,b in q]]); tools.append(mesh('t',v,f,M['dark'],False,par))
        def slot(x,z,w,h,y,d):
            q=[(p[0],p[1]) for p in rect(x-w/2,x+w/2,z-h/2,z+h/2,h/2-.01,h/2-.01,12)]; v,f=loft([[(a,y-d,b) for a,b in q],[(a,y+d,b) for a,b in q]]); tools.append(mesh('t',v,f,M['dark'],False,par))
        if s<0:
            for k in range(7): hole(-HALF/2+(k-3)*2.25,0,.52,H/2)
            for k in range(5): hole(-HALF/2+(k-2)*2.25,0,.52,-H/2)
        else:
            v,f=loft([[(CX+16.6*math.cos(2*math.pi*k/96),CY+17.6*math.sin(2*math.pi*k/96),z) for k in range(96)] for z in (-F-2,F-.7)]); tools.append(mesh('t',v,f,M['dark'],False,par))
            slot(HALF/2,0,9,3,-H/2,6); hole(HALF/2+12,0,.4,-H/2); hole(HALF/2-12,0,.4,-H/2); hole(HALF/2+18,0,.45,H/2)
            for y0,y1 in ((17,37),(-3,10)):
                q=rect(y0-.25,y1+.25,-1.12,1.12,1.11,1.11,12); v,f=loft([[(HALF-.55,a,b) for a,b,_,_ in q],[(HALF+2,a,b) for a,b,_,_ in q]]); tools.append(mesh('t',v,f,M['dark'],False,par))
        cutout(fr,tools)
        # keys
        if s>0:
            for y0,y1,mat in ((17,37,'gold'),(-3,10,'gold')):
                q=rect(y0,y1,-.95,.95,.94,.94,12); rr=[(0,-1.2),(0,-.05),(.05,.16),(.2,.3),(.5,.37)]
                v,f=loft([[(HALF+z,a-na*i,b-nb*i) for a,b,na,nb in q] for i,z in rr]); mesh('key',v,f,M[mat],parent=par,angle=60)
            q=rect(HALF/2-3.1,HALF/2+3.1,-.35,.35,.1,.1,3); v,f=loft([[(a,-H/2+.6,b) for a,b,_,_ in q],[(a,-H/2+5,b) for a,b,_,_ in q]]); mesh('tongue',v,f,M['dark'],parent=par)
        # the rim around the inner screen, open towards the hinge
        path=[p for p in o if abs(p[0])>1.2]; path=[(0,path[0][1],0,path[0][3])]+path+[(0,path[-1][1],0,path[-1][3])]
        pr=[(.72,F-.02),(.74,F+.16),(.9,F+.27),(1.25,F+.3),(1.75,F+.24),(1.95,F+.1),(1.98,F-.05)]
        n=len(path); v=[(x-nx*i,y-ny*i,z) for i,z in pr for x,y,nx,ny in path]; f=[(k*n+j,k*n+j+1,(k+1)*n+j+1,(k+1)*n+j) for k in range(len(pr)-1) for j in range(n-1)]
        mesh('rim',v,f,M['rim'],parent=par)
        if s<0: # the outer screen: glass with a round edge over the picture
            ins=[(.62,-F+.12),(.62,-F-.02),(.7,-F-.13),(.95,-F-.24),(1.4,-F-.31),(2.2,-F-.335)]; rg=prof(o,ins); v,f=loft(rg,False,True); uv=[((-(x+HALF/2)/OUT[0])+.5,y/OUT[1]+.5) for x,y,_ in v]
            mesh('glass',v,f,M['outer'],parent=par,uv=uv,angle=None)
    # ---- leather: from the edge of the back to the ring, which it climbs a little ----
    o=rect(1.35,HALF-.95,-H/2+.95,H/2-.95,4.6,R-.95,40); pts=[]
    def dense(l,step):
        r=[]
        for j in range(len(l)):
            a,b=l[j],l[(j+1)%len(l)]; d=math.dist(a[:2],b[:2]); n=max(1,int(d/step)); r+=[tuple(a[i]+(b[i]-a[i])*k/n for i in range(4)) for k in range(n)]
        return r
    O=dense(o,.9); rp=ring_pts(-.35); N=len(rp)
    def toring(x,y):
        a=math.atan2(y-CY,x-CX); dx,dy=math.cos(a),math.sin(a)
        for j in range(N):
            (x0,y0),(x1,y1)=rp[j],rp[(j+1)%N]; x0-=CX;x1-=CX;y0-=CY;y1-=CY; den=dx*(y1-y0)-dy*(x1-x0)
            if abs(den)<1e-9: continue
            t=(x0*(y1-y0)-y0*(x1-x0))/den; u=(x0*dy-y0*dx)/den
            if t>0 and -1e-6<=u<=1+1e-6: return CX+dx*t,CY+dy*t
        return CX,CY
    edge=[(0,-F+.1),(0,-F-.02),(.04,-F-.1),(.14,-F-.17),(.32,-F-.215),(.62,-F-.235)]; rows=[[(x-nx*i,y-ny*i,z) for x,y,nx,ny in O] for i,z in edge]; last=rows[-1]; Q=[toring(x,y) for x,y,_ in last]
    for k in range(1,61):
        u=k/60; u=1-(1-u)**1.7; row=[]
        for (x,y,z),(a,b) in zip(last,Q):
            px,py=x+(a-x)*u,y+(b-y)*u; d=math.dist((px,py),(a,b)); h=.95*math.exp(-(d/3.1)**1.6); row.append((px,py,-F-.235-h))
        rows.append(row)
    rows.append([(CX+(a-CX)*.985,CY+(b-CY)*.985,-F-.4) for a,b in Q]); v,f=loft(rows,False,False); mesh('leather',v,f,M['leather'],parent=rootR,uv=[(x,y) for x,y,_ in v],angle=None)
    return top,rootL,rootR,Lc
# ---- what bends ----
def swing(x,z,f): c,s=math.cos(f),math.sin(f); a=z-AX; return x*c+a*s,-x*s+a*c+AX
def sheet(f,NB=48,C=9.,SW=71.0,SH=77.3,r=9.0):
    zs=F+.06; pts=[]; ln=lambda x:swing(x,zs,f) if x<0 else (x,zs); a,b=ln(-C),ln(C); k=2*C/3; c1=(a[0]+math.cos(f)*k,a[1]-math.sin(f)*k); c2=(b[0]-k,b[1])
    xs=[-SW+r*(1-math.cos(t)) for t in [math.pi/2*j/16 for j in range(17)]]+[-SW+r+(SW-r-C)*j/12 for j in range(1,12)]
    for x in xs: pts.append((ln(x),x))
    for j in range(NB+1):
        t=j/NB; s=1-t; pts.append((tuple(s**3*a[i]+3*s*s*t*c1[i]+3*s*t*t*c2[i]+t**3*b[i] for i in (0,1)),-C+2*C*t))
    for x in xs[::-1]: pts.append((ln(-x),-x))
    v=[];uv=[];fc=[]
    for (x,z),u in pts:
        e=SW-abs(u); h=SH-(r-math.sqrt(max(0,r*r-(r-e)**2)) if e<r else 0)
        for y in (-h,h): v.append((x,y,z)); uv.append((u/INN[0]+.5,y/INN[1]+.5))
    fc=[(2*j,2*j+2,2*j+3,2*j+1) for j in range(len(pts)-1)]; return v,fc,uv
def spine(f,N=64):
    o=1-f/math.pi; b=1.75+2.6*min(1,o*4); a=4.6; e=1.3*min(1,o*3); g=f/2; hh=H/2-.4; dx,dz=-math.sin(g),-math.cos(g); px,pz=-dz,dx; q=[]
    for j in range(N+1): t=-math.pi/2+math.pi*j/N; u,d=a*math.sin(t),e+(b-e)*math.cos(t); q.append((px*u+dx*d,AX+pz*u+dz*d,px*math.sin(t)*.9+dx*math.cos(t),pz*math.sin(t)*.9+dz*math.cos(t)))
    return loft([[(x-nx*i,y,z-nz*i) for x,z,nx,nz in q] for i,y in ((.35,-hh),(.08,-hh+.12),(0,-hh+.4),(0,hh-.4),(.08,hh-.12),(.35,hh))])
