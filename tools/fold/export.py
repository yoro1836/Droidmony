# export.py: makes app/src/main/assets/fold/ (body.mesh, leather.png) out of the model of the phone that folds, body.py and cam.py: one small mesh and the tables of its light.
# blender -b -P tools/fold/export.py [-- FOLDER]
import bpy, sys, os, math, struct, random, numpy as np
D=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,D); sys.dont_write_bytecode=True; O=(sys.argv[sys.argv.index('--')+1] if '--' in sys.argv else D+'/../../app/src/main/assets/fold')+'/'
import body, cam
from body import *
from mathutils import Vector
from mathutils.bvhtree import BVHTree
NAMES=['gold','ring','spine','leather','rim','dark','bezel','plate','barrel','steel','blade','sensor','window','white','amber','outer','inner','frost','SPINE','BACK']; ID={n:i for i,n in enumerate(NAMES)}
# ---- the same shapes with fewer steps where nobody can see them ----
_t=cam.turn
def turn(cx,cy,p,mat,par,name='part',n=128,angle=35,**k): return _t(cx,cy,p,mat,par,name,min(n,{'eye':24,'eyering':24,'dot':24,'well':48,'hold':48,'line':48,'stop':32}.get(name,64)),angle,**k)
def barrel(cx,cy,r0,par,M,deep=-3.6):
    p=[(r0+2.0,3.30),(r0+1.9,3.22),(r0+1.62,3.18),(r0+1.6,3.06),(r0+1.25,3.02),(r0+1.22,2.92),(r0+.85,2.88),(r0+.82,2.8),(r0+.45,2.76),(r0+.4,2.7)]; r,h=r0+.38,2.55
    while h>deep: p+=[(r,h),(r-.1,h-.12),(r-.1,h-.34),(r,h-.46)]; h-=.7; r=max(r0*.62,r-.152)
    p+=[(r,deep),(r0*.30,deep)]; turn(cx,cy,p,M['barrel'],par,'barrel',48,30)
    turn(cx,cy,[(r0+2.02,3.31),(r0+2.05,3.345),(r0+2.12,3.345),(r0+2.15,3.31)],M['steel'],par,'line'); turn(cx,cy,[(r0+.40,2.72),(r0+.34,2.78),(r0+.2,2.78),(r0+.10,2.7),(r0+.1,2.5)],M['steel'],par,'hold')
cam.turn=turn; cam.barrel=barrel; cam.element=lambda *a,**k:None
for o in list(bpy.data.objects): bpy.data.objects.remove(o)
M={n:bpy.data.materials.new(n) for n in 'gold ring spine leather rim dark bezel plate barrel steel blade cover e1 e2 e3 e4 sensor window white amber frost outer inner'.split()}; top,L,R_,Lc=build(M); cam.camera(M,R_); cam.selfie(M,Lc,-HALF/2,71.95,-F-.335,-1); cam.selfie(M,R_,63.45,71.04,F+.06,1)
objs=[o for o in bpy.data.objects if o.type=='MESH' and o.name.split('.')[0]!='cover']
UNDER={'plate','barrel','line','hold','blade','stop','sensor','well','window','eye','eyering','dot','led','diffuser','flashline'}
tri={}
def tris(me):
    me.calc_loop_triangles(); cn=np.empty(len(me.corner_normals)*3,np.float32); me.corner_normals.foreach_get('vector',cn); cn=cn.reshape(-1,3); v=np.empty(len(me.vertices)*3,np.float32); me.vertices.foreach_get('co',v); v=v.reshape(-1,3)
    t=np.empty(len(me.loop_triangles)*3,np.int32); me.loop_triangles.foreach_get('loops',t); lv=np.empty(len(me.loops),np.int32); me.loops.foreach_get('vertex_index',lv); return v,lv,cn,t
P=[];Nn=[];K_=[];
bv={R_:[[],[]],Lc:[[],[]]}
for o in objs:
    me=o.data; name=o.name.split('.')[0]; ratio={'leather':.06}.get(name); src=None
    if ratio:
        v,lv,cn,t=tris(me); f=lv[t].reshape(-1,3); src=(BVHTree.FromPolygons(v.tolist(),f.tolist()),v,f,cn[t].reshape(-1,3,3)); md=o.modifiers.new('d','DECIMATE'); md.ratio=ratio; bpy.context.view_layer.objects.active=o; bpy.ops.object.modifier_apply(modifier=md.name)
    v,lv,cn,t=tris(me); p=v[lv[t]]; n=cn[t]
    if src:
        b,sv,sf,sn=src; uq,inv=np.unique(np.round(p,5),axis=0,return_inverse=True); q=np.empty_like(uq)
        for i,x in enumerate(uq):
            c,_,fi,_=b.find_nearest(Vector(x)); a=sv[sf[fi]]; from mathutils.interpolate import poly_3d_calc; w=poly_3d_calc([Vector(y) for y in a],c); q[i]=sum(sn[fi][j]*w[j] for j in range(3))
        n=q[inv.ravel()]; n/=np.linalg.norm(n,axis=1,keepdims=True)
    mat=me.materials[0].name; k=ID['window' if mat=='e3' else mat]; k|=(128 if o.parent==Lc else 0)|(64 if name in UNDER else 0)
    # every face looks outwards, so that the phone can leave out those that look away
    p3=p.reshape(-1,3,3); g=np.cross(p3[:,1]-p3[:,0],p3[:,2]-p3[:,0]); out=1. if name=='rim' or (name=='selfie' and o.parent==R_) else -1.; al=(g*n.reshape(-1,3,3).sum(1)).sum(1); face=(g*np.sign(al)[:,None]).sum(0)
    if name in ('glass','leather','rim','ring','bezel','barrel','line','hold','stop','sensor','well','eye','eyering','dot','flashline','selfie') and face[2]*out<0: n=-n; al=-al; print('EXP turned',name)
    w=np.nonzero(al<0)[0]; p=p.copy(); n=n.copy(); p[3*w+1],p[3*w+2]=p[3*w+2].copy(),p[3*w+1].copy(); n[3*w+1],n[3*w+2]=n[3*w+2].copy(),n[3*w+1].copy()
    P.append(p); Nn.append(n); K_.append(np.full(len(p),k,np.uint8)); s=bv[o.parent]; base=len(s[0]); s[0].extend(p.tolist()); s[1].extend([(base+3*i,base+3*i+1,base+3*i+2) for i in range(len(p)//3)])
P=np.concatenate(P);Nn=np.concatenate(Nn);K_=np.concatenate(K_)
rows=np.concatenate([np.round(P*4000),np.round(Nn*500),K_[:,None]],1).astype(np.int32); uq,first,inv=np.unique(rows,axis=0,return_index=True,return_inverse=True); inv=inv.ravel(); print('EXP verts',len(uq),'tris',len(P)//3)
from collections import Counter
print('EXP parts',[(NAMES[k&63]+('L' if k&128 else ''),n//3) for k,n in Counter(K_.tolist()).most_common(14)])
# ---- how much of the sky each corner sees ----
trees={128:BVHTree.FromPolygons(*bv[Lc]),0:BVHTree.FromPolygons(*bv[R_])}; random.seed(1); S=[]
for i in range(40): u=(i+.5)/40; a=i*2.399963; r=math.sqrt(u); S.append((r*math.cos(a),r*math.sin(a),math.sqrt(1-u)))
ao=np.ones(len(uq))
for i,f in enumerate(first):
    n=Vector(Nn[f]).normalized(); p=Vector(P[f])+n*.004; t=trees[int(K_[f])&128]; x=n.orthogonal().normalized(); y=n.cross(x); hit=0
    for a,b,c in S:
        h=t.ray_cast(p,x*a+y*b+n*c,3.)
        if h[0] is not None: hit+=1-min(1,h[3]/3.)**1.
    ao[i]=1-hit/len(S)
pos=np.round(P[first]*4000).astype(np.int16); nor=Nn[first]; km=K_[first]; idx=list(inv.reshape(-1,3)); idx=[tuple(t) for t in idx if len(set(t))==3]
def octa(n):
    n=n/np.abs(n).sum(1,keepdims=True); xy=n[:,:2].copy(); s=np.where(xy>=0,1,-1); neg=n[:,2]<0; xy[neg]=((1-np.abs(n[:,1::-1]))*s)[neg]; return np.round(np.clip(xy,-1,1)*32767).astype(np.int16)
V=[(*pos[i],int(km[i]),int(round(ao[i]*255)),*o) for i,o in enumerate(octa(nor))]
def add(x,y,z,k,a,n): V.append((round(x*400),round(y*400),round(z*400),k,a,*octa(np.array([n],float))[0])); return len(V)-1
# the sheet: how far from the middle, above or below; its shape is worked out on the phone for every angle
r,SW=9.,71.; xs=[-SW+r*(1-math.cos(math.pi/2*j/12)) for j in range(13)]+[-50,-30,-15]+[-9+18*j/32 for j in range(33)]; xs=xs+[-x for x in xs[:16]][::-1]; prev=None
for u in xs:
    c=[add(u,y,0,ID['inner'],255,(0,0,1)) for y in (-77.3,77.3)]
    if prev: idx+=[(prev[0],c[0],c[1]),(prev[0],c[1],prev[1])]
    prev=c
# the spine: angle round it, height, how far inwards
at0=len(idx)
hh=H/2-.4; ro=[(.35,-hh,-1,0),(.35,-hh,-.7,.7),(.08,-hh+.12,-.7,.7),(0,-hh+.4,0,1),(0,hh-.4,0,1),(.08,hh-.12,.7,.7),(.35,hh,.7,.7),(.35,hh,1,0)]; g=[]
for i,y,ny,nr in ro: g.append([add(-45+90*j/40,y,i,ID['SPINE'],255,(nr,ny,0)) for j in range(41)])
for a in range(len(g)-1):
    if a in(0,len(g)-2): continue
    for j in range(40): idx+=[(g[a][j],g[a][j+1],g[a+1][j+1]),(g[a][j],g[a+1][j+1],g[a+1][j])]
for a in (0,-1):
    for j in range(39): idx.append((g[a][0],g[a][j+1],g[a][j+2]))
def sp0(i): x,y,z,_,_,*nn=V[i]; t=math.radians(x/400*2); r=z/400; return np.array([(4.6-r)*math.sin(t),y/400,-(4.35-r)*math.cos(t)]),np.array([math.sin(t),0,-math.cos(t)])
for k in range(at0,len(idx)):
    q=[sp0(i) for i in idx[k]]; g=np.cross(q[1][0]-q[0][0],q[2][0]-q[0][0]); y=q[0][0][1]; flat=abs(q[0][0][1]-q[1][0][1])<1e-6 and abs(q[0][0][1]-q[2][0][1])<1e-6; n=np.array([0,np.sign(y),0]) if flat else sum(a[1] for a in q)
    if g@n<0: idx[k]=(idx[k][0],idx[k][2],idx[k][1])
b=[add(x,y,0,ID['BACK'],255,(0,0,1)) for x,y in ((-1,-1),(1,-1),(1,1),(-1,1))]; idx+=[(b[0],b[1],b[2]),(b[0],b[2],b[3])]
# ---- order for the phone's vertex cache: neighbours together ----
idx=np.array(idx,np.int32); km_=np.array([v[3]&63 for v in V])[idx[:,0]]; rank=np.full(len(NAMES),3); rank[ID['outer']]=0; rank[ID['inner']]=1; rank[ID['leather']]=2; rank[ID['BACK']]=4; order=np.lexsort((idx.min(1),rank[km_])); idx=idx[order]; # what covers most comes first: the rest behind it is then not worked out
assert len(V)<65536,len(V)
# ---- the world's gradient, blurred: rows for reflections from sharp to rough, the last one for what falls on a surface ----
st=[(0,(.02,.02,.024)),(.30,(.10,.098,.10)),(.47,(.55,.52,.49)),(.54,(.10,.10,.105)),(.72,(.70,.67,.64)),(1,(.95,.92,.88))]
def ramp(y):
    x=np.clip((y+1)/2,0,1); out=np.zeros(x.shape+(3,))
    for (a,ca),(b,cb) in zip(st,st[1:]): u=np.clip((x-a)/(b-a),0,1); u=u*u*(3-2*u); m=(x>=a)&(x<=b); out[m]=(np.array(ca)+(np.array(cb)-np.array(ca))*u[...,None])[m]
    return out*.55
SIG=[0,.02,.05,.1,.2,.35,.55]; W=128; rng=np.random.default_rng(1); dirs=rng.normal(size=(200000,3)); dirs/=np.linalg.norm(dirs,axis=1,keepdims=True); rad=ramp(dirs[:,1]); tab=[]
ys=np.linspace(-1,1,W)
for s in SIG:
    if s==0: tab.append(ramp(ys)); continue
    el=np.arcsin(ys); g=np.linspace(-3,3,61); w=np.exp(-g*g/2); w/=w.sum(); a=el[:,None]+g*s; tab.append((ramp(np.sin(a))*w[None,:,None]).sum(1))
E_=[]
for y in ys: n=np.array([math.sqrt(1-y*y),y,0]); c=np.maximum(dirs@n,0); E_.append((rad*c[:,None]).mean(0)*4*math.pi)
tab.append(np.array(E_)); sky=np.concatenate([np.array(tab),np.ones((8,W,1))],2).astype(np.float16)
# ---- the tone curve, as a cube: log2 of the light in, the screen's value out ----
N3=32; s=bpy.context.scene; s.view_settings.view_transform='AgX'; s.view_settings.look='AgX - Medium High Contrast'; s.render.image_settings.file_format='PNG'; s.render.image_settings.color_depth='16'; LO,HI=-10.,6.5
ax=.18*2**(LO+(HI-LO)*np.arange(N3)/(N3-1)); ax[0]=0; im=np.ones((N3,N3*N3,4),np.float32); gg,bb,rr=[a for a in np.meshgrid(np.arange(N3),np.arange(N3),np.arange(N3),indexing='ij')]; im[gg,bb*N3+rr,0]=ax[rr]; im[gg,bb*N3+rr,1]=ax[gg]; im[gg,bb*N3+rr,2]=ax[bb]
i=bpy.data.images.new('x',N3*N3,N3,float_buffer=True); i.colorspace_settings.name='Linear Rec.709'; i.pixels.foreach_set(im.ravel()); i.update(); i.save_render(O+'_t.png',scene=s); j=bpy.data.images.load(O+'_t.png'); j.colorspace_settings.name='Non-Color'; a=np.empty(N3*N3*N3*4,np.float32); j.pixels.foreach_get(a); a=a.reshape(N3,N3*N3,4); os.remove(O+'_t.png')
c=a[gg,bb*N3+rr,:3]; c=np.transpose(c,(1,0,2,3)); q=np.round(np.clip(c,0,1)*1023).astype(np.uint32); lut=(q[...,0]|q[...,1]<<10|q[...,2]<<20|(3<<30)).astype('<u4'); print('EXP black',a[0,0,:3],'white',a[-1,-1,:3])
# ---- the five soft boxes: where, how wide, how high, which colour; and each as six points for what falls on a surface ----
def lamps():
    nz=lambda a:a/np.linalg.norm(a); at,li,aw,A,X,Y,Z,Cc,Sz=[[] for _ in range(9)]
    for p,(w,h),pw,c in (((-10,27,30),(34,24),17,(1,.965,.92)),((-34,2,14),(10,56),15,(.86,.92,1)),((33,-2,15),(9,50),14,(1,.93,.84)),((6,22,-26),(40,12),16,(1,.95,.9)),((0,-32,16),(36,9),3,(.9,.94,1))):
        p=np.array(p,float); c=np.array(c); z=nz(p); y=nz(np.array([0,0,1.])-z*z[2]); x=np.cross(y,z); A+=list(p*10); X+=list(x/w/10); Y+=list(-y/h/10); Z+=list(-z); Sz+=[.1/w,.1/h]; Cc+=list(c*pw)
        for u in (.27,.5,.73):
            for v in (.32,.68): at+=list((p+x*(u-.5)*w+y*(v-.5)*h)*10); li+=list(c*pw*w*h*100*.1933*.29); aw+=list(-z)
    return at+li+aw+A+X+Y+Z+Cc+Sz
with open(O+'body.mesh','wb') as f:
    f.write(struct.pack('<4i',len(V),len(idx)*3,W,N3)); f.write(b''.join(struct.pack('<3h2B2h',*v) for v in V)); f.write(idx.astype('<u2').tobytes()); f.write(b'\0'*(-f.tell()%4)); f.write(sky.tobytes()); f.write(lut.tobytes()); f.write(np.array(lamps(),'<f4').tobytes())
print('EXP all verts',len(V),'tris',len(idx),'bytes',os.path.getsize(O+'body.mesh'))
# ---- leather that repeats: 24 cells of .571 mm on 256 dots ----
C,PX=24,256; rng=np.random.default_rng(7); y,x=np.meshgrid((np.arange(PX)+.5)/PX*C,(np.arange(PX)+.5)/PX*C,indexing='ij')
def wave(k0,k1,num): 
    r=np.zeros((PX,PX))
    for _ in range(num): kx,ky=0,0; 
    ks=[(a,b) for a in range(-k1,k1+1) for b in range(0,k1+1) if k0<=math.hypot(a,b)<=k1]; 
    for t in range(num): a,b=ks[rng.integers(len(ks))]; r+=np.sin(2*math.pi*(a*x+b*y)/C+rng.uniform(0,6.28))
    return r/math.sqrt(num/2)
xw=x+wave(3,9,14)*.13*1.75*.8; yw=y+wave(3,9,14)*.13*1.75*.8; pts=rng.random((C,C,2)); best=[]
cx=np.floor(xw).astype(int); cy=np.floor(yw).astype(int); near=[]
for dy in range(-2,3):
    for dx in range(-2,3): gx,gy=cx+dx,cy+dy; p=pts[gy%C,gx%C]; near.append((gx+p[...,0],gy+p[...,1]))
nx=np.stack([a for a,_ in near]);ny=np.stack([b for _,b in near]); d=np.hypot(nx-xw,ny-yw); k=d.argmin(0); ax_=np.take_along_axis(nx,k[None],0)[0]; ay_=np.take_along_axis(ny,k[None],0)[0]; f1=d.min(0); ed=np.full((PX,PX),9.)
for a,b in zip(nx,ny):
    vx,vy=a-ax_,b-ay_; l=np.hypot(vx,vy); ok=l>1e-6; l=np.where(ok,l,1); e=((a+ax_)/2-xw)*vx/l+((b+ay_)/2-yw)*vy/l; ed=np.where(ok,np.minimum(ed,e),ed)
m=np.clip(ed/.42,0,1); m=m*m*(3-2*m); h=m*.7-.8*f1+.12*(wave(40,90,60)*.17+.5); mm=PX/(C*.5714)/1. # dots per mm
sc=.0085*10*mm # height in mm times dots per mm
gx=(np.roll(h,-1,1)-np.roll(h,1,1))/2*sc; gy=(np.roll(h,-1,0)-np.roll(h,1,0))/2*sc; n=np.stack([-gx,-gy,np.ones_like(gx)],2); n/=np.linalg.norm(n,axis=2,keepdims=True); n=n*.6+np.array([0,0,.4]); n/=np.linalg.norm(n,axis=2,keepdims=True); print('EXP bump',float(np.abs(n[...,:2]).mean()))
im=np.ones((PX,PX,4),np.float32); im[...,:2]=n[...,:2]*.5+.5; im[...,2]=m; i=bpy.data.images.new('l',PX,PX); i.colorspace_settings.name='Non-Color'; i.pixels.foreach_set(im.ravel()); i.update(); i.file_format='PNG'; i.filepath_raw=O+'leather.png'; i.save(); print('EXP leather',os.path.getsize(O+'leather.png'))
