# the camera on the back, with what is under its glass. h: mm outwards from the leather
import math, bpy
from body import *
B=-F-.235
def Zp(p): return [(r,B-h) for r,h in p]
def turn(cx,cy,p,mat,par,name='part',n=128,angle=35,**k): v,f=lathe(cx,cy,Zp(p),n,**k); return mesh(name,v,f,mat,parent=par,angle=angle)
def element(cx,cy,rad,h,t,R1,R2,mat,par,n=128,m=20):
    """one lens: at h, t thick in the middle; R1 its curve outside, R2 inside (mm, minus: hollow), with a ground edge"""
    s=lambda r,R:0 if not R else R-math.copysign(math.sqrt(max(R*R-r*r,0)),R)
    rs=[max(.004,rad*k/m) for k in range(m+1)]; p=[(r,h-s(r,R1)) for r in rs]+[(rad,h-t+s(rad,R2))]+[(r,h-t+s(r,R2)) for r in rs[::-1]]; return turn(cx,cy,p,mat,par,'lens',n,40,close0=True,close1=True)
def barrel(cx,cy,r0,par,M,deep=-3.6):
    p=[(r0+2.0,3.30),(r0+1.9,3.22),(r0+1.62,3.18),(r0+1.6,3.06),(r0+1.25,3.02),(r0+1.22,2.92),(r0+.85,2.88),(r0+.82,2.8),(r0+.45,2.76),(r0+.4,2.7)]; r,h=r0+.38,2.55
    while h>deep:
        p+=[(r,h),(r-.09,h-.05),(r-.09,h-.13),(r,h-.18)]; h-=.24; r=max(r0*.62,r-.052)
    p+=[(r,deep),(r0*.30,deep)]; turn(cx,cy,p,M['barrel'],par,'barrel',160,30)
    turn(cx,cy,[(r0+2.02,3.31),(r0+2.05,3.345),(r0+2.12,3.345),(r0+2.15,3.31)],M['steel'],par,'line'); turn(cx,cy,[(r0+.40,2.72),(r0+.34,2.78),(r0+.2,2.78),(r0+.10,2.7),(r0+.1,2.5)],M['steel'],par,'hold')
def iris(cx,cy,rin,rout,h,par,M,n=10):
    for k in range(n):
        a=2*math.pi*k/n; ca,sa=math.cos(a),math.sin(a); pts=[]; N=14; half=rin*math.tan(math.pi/n)*1.15
        loc=[(rin,-half),(rin,half)]; e=math.atan2(half,rin); loc+=[(rout*math.cos(e+(1.15-e)*j/N),rout*math.sin(e+(1.15-e)*j/N)) for j in range(N+1)][::-1][:0]
        arc_=[(rout*math.cos(t),rout*math.sin(t)) for t in [-.38+(1.25+.38)*j/N for j in range(N+1)]]
        loc=[(rin+.02,-half)]+arc_[:]+[(rin+.55,half*3.0),(rin,half)]
        v=[]; 
        for d in (0,.03):
            for x,y in loc: v.append((cx+x*ca-y*sa,cy+x*sa+y*ca,B-(h+d+.05*(y/rout))))
        m=len(loc); f=[tuple(range(m)),tuple(range(2*m-1,m-1,-1))]+[(j,(j+1)%m,m+(j+1)%m,m+j) for j in range(m)]; mesh('blade',v,f,M['blade'],False,par)
def camera(M,par):
    # the ring
    P=[(-.12,-.2),(-.12,.75),(-.02,1.1),(.12,1.32),(.4,1.5),(.75,1.66),(5.1,3.5),(5.35,3.58),(5.55,3.5),(5.6,3.3),(5.6,.2)]; v,f=loft([ring(i,B-h) for i,h in P],False,False); mesh('ring',v,f,M['ring'],parent=par,angle=22)
    P=[(5.62,2.4),(5.62,3.28),(5.7,3.36),(6.9,3.62),(7.05,3.6),(7.08,3.3)]; v,f=loft([ring(i,B-h) for i,h in P],False,False); mesh('bezel',v,f,M['bezel'],parent=par,angle=22)
    # the glass over all of it, and the black plate below
    P=[(7.12,3.42),(7.12,3.74),(7.18,3.82),(7.34,3.86)]; v,f=loft([ring(i,B-h) for i,h in P]); mesh('cover',v,f,M['cover'],parent=par,angle=30)
    L=[(CX-9.8,CY+9,3.75),(CX+9.8,CY+9,3.35),(CX+9.8,CY-9,3.05)]; D=(CX-10,CY-9)
    v,f=loft([ring(7.05,B-h) for h in (2.95,3.33)]); pl=mesh('plate',v,f,M['plate'],False,par); tools=[]
    for x,y,r in L+[(*D,2.55)]: v,f=lathe(x,y,[(r+1.95,B-2),(r+1.95,B-5)],96,True,True); tools.append(mesh('t',v,f,M['dark'],False,par))
    q=rect(CX-1.3,CX+1.3,CY-4.9,CY+4.9,1.29,1.29,16); v,f=loft([[(a,b,B-h) for a,b,_,_ in q] for h in (2,5)]); tools.append(mesh('t',v,f,M['dark'],False,par)); cutout(pl,tools)
    # main camera: seven lenses, ten blades. The wide one bulges, the long one lies deep
    x,y,r=L[0]; barrel(x,y,r,par,M); element(x,y,r,2.72,.8,11,-17,M['e1'],par); element(x,y,r*.93,1.85,.55,-30,-9,M['e2'],par); iris(x,y,2.05,r*.92,1.05,par,M); element(x,y,r*.84,.85,.8,8,16,M['e3'],par); element(x,y,r*.8,-.15,.45,-12,20,M['e4'],par); element(x,y,r*.78,-.85,.6,14,-11,M['e1'],par); element(x,y,r*.8,-1.7,.55,-16,30,M['e3'],par)
    x,y,r=L[1]; barrel(x,y,r,par,M); element(x,y,r,2.85,.95,6.2,-5.4,M['e1'],par); element(x,y,r*.8,1.5,.6,-20,-6,M['e2'],par); element(x,y,r*.62,.5,.8,5,9,M['e4'],par); turn(x,y,[(r*.95,.25),(1.75,.2),(1.7,.12),(1.75,.05),(r*.95,0)],M['blade'],par,'stop'); element(x,y,r*.6,-.5,.7,7,-9,M['e3'],par); element(x,y,r*.7,-1.6,.5,-9,18,M['e1'],par)
    x,y,r=L[2]; barrel(x,y,r,par,M); element(x,y,r,2.6,.7,15,40,M['e2'],par); element(x,y,r*.88,1.7,.6,-26,-16,M['e4'],par); turn(x,y,[(r*.98,1.0),(2.35,.95),(2.3,.88),(2.35,.8),(r*.98,.75)],M['blade'],par,'stop'); element(x,y,r*.7,.5,.8,9,12,M['e1'],par); element(x,y,r*.66,-.7,.5,-14,22,M['e3'],par)
    for x,y,r in L:
        w=r*.62; v=[(x-w,y-w*.75,B+3.55),(x+w,y-w*.75,B+3.55),(x+w,y+w*.75,B+3.55),(x-w,y+w*.75,B+3.55)]; mesh('sensor',v,[(0,1,2,3)],M['sensor'],False,par)
    # what measures distance, colour and flicker
    x,y=D; turn(x,y,[(4.5,3.2),(4.5,2.9),(.01,2.85)],M['plate'],par,'well'); turn(x,y,[(4.62,3.31),(4.66,3.36),(4.76,3.36),(4.8,3.31)],M['steel'],par,'line')
    for a,b,w,h in ((-1.75,.0,1.15,.75),(1.75,.0,1.15,.75)):
        q=rect(x+a-w,x+a+w,y+b-h,y+b+h,.35,.35,10); v,f=loft([[(p,s,B-t) for p,s,_,_ in q] for t in (2.8,3.05)]); mesh('window',v,f,M['window'],True,par,angle=30); turn(x+a,y+b,[(.5,3.06),(.46,3.11),(.3,3.13),(.004,3.14)],M['e3'],par,'eye',48); turn(x+a,y+b,[(.62,3.06),(.6,3.09),(.52,3.09),(.5,3.06)],M['steel'],par,'eyering',48)
    turn(x,y+2.4,[(.5,2.86),(.5,3.05),(.42,3.1),(.004,3.12)],M['window'],par,'dot',48); turn(x,y-2.4,[(.36,2.86),(.36,3.02),(.004,3.05)],M['white'],par,'dot',48)
    # the flash: a cold and a warm light under a frosted cover with fine ribs
    for y0,y1,m in ((.12,4.75,'white'),(-4.75,-.12,'amber')):
        q=rect(CX-1.15,CX+1.15,CY+y0,CY+y1,.5,.5,8); v,f=loft([[(a,b,B-h) for a,b,_,_ in q] for h in (2.6,2.8)]); mesh('led',v,f,M[m],False,par)
    q=lambda i:rect(CX-1.22+i,CX+1.22-i,CY-4.82+i,CY+4.82-i,1.21-i,1.21-i,16); v,f=loft([[(a,b,B-h) for a,b,_,_ in q(i)] for i,h in ((0,2.95),(0,3.2),(.06,3.28),(.18,3.31))]); mesh('diffuser',v,f,M['frost'],parent=par)
    q=[rect(CX-1.32-w,CX+1.32+w,CY-4.92-w,CY+4.92+w,1.31+w,1.31+w,16) for w in (0,.14)]; v,f=loft([[(a,b,B-3.35) for a,b,_,_ in r] for r in q],False,False); mesh('flashline',v,f,M['steel'],parent=par)
def selfie(M,par,x,y,z,s):
    """the small camera in a screen; s: the way it looks along z"""
    g=lambda p:lathe(x,y,[(r,z+s*h) for r,h in p],64); 
    for p,m in (([(1.75,.004),(1.7,.012),(1.45,.012),(1.42,.006)],'barrel'),([(1.40,.006),(1.1,.008),(.98,.02),(.9,.02),(.88,.008)],'steel'),([(.86,.01),(.7,.05),(.4,.085),(.004,.1)],'window')): v,f=g(p); mesh('selfie',v,f,M[m],parent=par)
