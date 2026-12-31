// The Android side of the display: gives HarmonyOS memory that Android's compositor can show, and hands the finished pictures to it (SurfaceControl), so nothing
// is copied between render_service and the screen. Built without the NDK: the few functions of the public libraries are declared here.
#include "disp.h"
#include "rotation.h"
#include "vib.h"
#include "sen.h"
#include "wifi.h"
#include "gps.h"
#define J extern "C" __attribute__((visibility("default")))
extern "C" {
void*dlopen(const char*,int); void*dlsym(void*,const char*);
typedef __SIZE_TYPE__ size_t; typedef long ssize_t; struct iovec{ void*b; size_t n; }; struct msghdr{ void*name; u32 namelen; iovec*iov; size_t iovlen; void*control; size_t controllen; int flags; }; struct pollfd{ int fd; short ev,rev; };
int socket(int,int,int); int bind(int,const void*,u32); int listen(int,int); int accept4(int,void*,u32*,int); ssize_t sendmsg(int,const msghdr*,int); ssize_t recvmsg(int,msghdr*,int); int poll(pollfd*,unsigned long,int); int close(int); int dup(int); int fstat(int,void*); int getsockopt(int,int,int,void*,u32*); u32 getuid(); int usleep(u32); int fcntl(int,int,...); ssize_t readlink(const char*,char*,size_t); int access(const char*,int); int snprintf(char*,size_t,const char*,...); int memcmp(const void*,const void*,size_t); int eventfd(u32,int); ssize_t read(int,void*,size_t); ssize_t write(int,const void*,size_t); int memfd_create(const char*,unsigned); int ftruncate(int,long); void*mmap(void*,size_t,int,int,int,long); int munmap(void*,size_t); long syscall(long,...); struct timespec{ long s,n; }; int clock_gettime(int,timespec*);
void*memset(void*,int,size_t); void*memcpy(void*,const void*,size_t); size_t strlen(const char*); int*__errno(); int pthread_create(long*,const void*,void*(*)(void*),void*); int __android_log_print(int,const char*,const char*,...);
struct AHB; struct AHBDesc{ u32 w,h,layers,format; u64 usage; u32 stride,r0; u64 r1; }; struct NH{ int version,numFds,numInts,data[]; };
int AHardwareBuffer_allocate(const AHBDesc*,AHB**); void AHardwareBuffer_describe(const AHB*,AHBDesc*); void AHardwareBuffer_release(AHB*); const NH*AHardwareBuffer_getNativeHandle(const AHB*);
struct Win; struct SC; struct Tx; struct Stats; Win*ANativeWindow_fromSurface(void*env,void*surface); void ANativeWindow_release(Win*);
SC*ASurfaceControl_createFromWindow(Win*,const char*); SC*ASurfaceControl_create(SC*,const char*); void ASurfaceControl_acquire(SC*); void ASurfaceControl_release(SC*); Tx*ASurfaceTransaction_create(); void ASurfaceTransaction_delete(Tx*); void ASurfaceTransaction_apply(Tx*);
void ASurfaceTransaction_setBuffer(Tx*,SC*,AHB*,int fence); void ASurfaceTransaction_setVisibility(Tx*,SC*,signed char); void ASurfaceTransaction_setDesiredPresentTime(Tx*,long); void ASurfaceTransaction_setZOrder(Tx*,SC*,int); void ASurfaceTransaction_setGeometry(Tx*,SC*,const ARect&src,const ARect&dst,int tr); void ASurfaceTransaction_setBufferAlpha(Tx*,SC*,float); void ASurfaceTransaction_setBufferTransparency(Tx*,SC*,signed char); void ASurfaceTransaction_setColor(Tx*,SC*,float,float,float,float,int); void ASurfaceTransaction_setOnComplete(Tx*,void*,void(*)(void*,Stats*)); void ASurfaceTransaction_setFrameRate(Tx*,SC*,float,signed char); void ASurfaceTransaction_reparent(Tx*,SC*,SC*);
void ASurfaceTransaction_setCrop(Tx*,SC*,const ARect&);
int AHardwareBuffer_lock(AHB*,u64 usage,int fence,const ARect*,void**); int AHardwareBuffer_unlock(AHB*,int*fence);
int ASurfaceTransactionStats_getPreviousReleaseFenceFd(Stats*,SC*); struct AA; struct AAB; int AAudio_createStreamBuilder(AAB**); void AAudioStreamBuilder_setFormat(AAB*,int); void AAudioStreamBuilder_setSampleRate(AAB*,int); void AAudioStreamBuilder_setChannelCount(AAB*,int); void AAudioStreamBuilder_setDirection(AAB*,int); void AAudioStreamBuilder_setInputPreset(AAB*,int); void AAudioStreamBuilder_setDataCallback(AAB*,int(*)(AA*,void*,void*,int),void*); void AAudioStreamBuilder_setErrorCallback(AAB*,void(*)(AA*,void*,int),void*); int AAudioStreamBuilder_openStream(AAB*,AA**); int AAudioStreamBuilder_delete(AAB*); void AAudioStreamBuilder_setPerformanceMode(AAB*,int);
int AAudioStream_requestStart(AA*); int AAudioStream_close(AA*); int AAudioStream_getBufferSizeInFrames(AA*); int AAudioStream_setBufferSizeInFrames(AA*,int); int AAudioStream_getFramesPerBurst(AA*); int AAudioStream_getXRunCount(AA*); int AAudioStream_getPerformanceMode(AA*); long AAudioStream_getFramesWritten(AA*); int AAudioStream_getTimestamp(AA*,int,long*,long*); const char*AAudio_convertResultToText(int); int AAudioStream_getChannelCount(AA*); int AAudioStream_getSampleRate(AA*); int AAudioStream_getFormat(AA*);
void*AChoreographer_getInstance(); void AChoreographer_postFrameCallback64(void*,void(*)(u64,void*),void*); void*ALooper_prepare(int); int ALooper_pollOnce(int,int*,int*,void**); }
#define LOG(...) __android_log_print(4,"msh",__VA_ARGS__)
struct Lk{ u32 v=0; void lock(){ while(__atomic_exchange_n(&v,1,__ATOMIC_ACQUIRE))usleep(20); } void unlock(){ __atomic_store_n(&v,0,__ATOMIC_RELEASE); } };
struct Buf{ u64 ino; AHB*b; u32 w,h; int pins; bool dead; Buf*next; }; static Buf*bufs[256]; static Lk bl; static u32 nbuf;
static Buf*buf_get(u64 ino,int pin){ bl.lock(); Buf*b=bufs[ino&255]; while(b&&b->ino!=ino)b=b->next; if(b)b->pins+=pin; bl.unlock(); return b; }
static void buf_drop(u64 ino,int pin,bool dead){ bl.lock(); for(Buf**p=&bufs[ino&255];*p;p=&(*p)->next)if((*p)->ino==ino){ Buf*b=*p; b->pins-=pin; b->dead|=dead; if(b->dead&&b->pins<=0){ *p=b->next; nbuf--; bl.unlock(); AHardwareBuffer_release(b->b); delete b; return; } break; } bl.unlock(); }
void*operator new(size_t n){ extern void*malloc_(size_t)__asm__("malloc"); void*p=malloc_(n); memset(p,0,n); return p; } void operator delete(void*p)noexcept{ extern void free_(void*)__asm__("free"); free_(p); } void operator delete(void*p,size_t)noexcept{ operator delete(p); }
static bool put(int s,const DMsg&m,size_t n,int fd,int how=0x4000){ iovec v={(void*)&m,n}; struct{ u64 len; int level,type; int fd,pad; }c={20,1,1,fd,0}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1; if(fd>=0){ h.control=&c; h.controllen=sizeof c; } return sendmsg(s,&h,how)==(ssize_t)n; }
static int get(int s,DMsg&m,int*fds,int cap){ iovec v={&m,sizeof m}; alignas(8) u8 c[128]; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1; h.control=c; h.controllen=sizeof c; ssize_t r=recvmsg(s,&h,0x40000000); if(r<(ssize_t)D_HEAD)return -1; int n=0; if(h.controllen>=16){ u64 len; memcpy(&len,c,8); int k=(int)(len-16)/4; for(int i=0;i<k;i++){ int f; memcpy(&f,c+16+4*i,4); if(n<cap)fds[n++]=f; else close(f); } } return n; }
// ---- the screen ----
// One of them; for a phone that folds two, the inner one (0) and the outer one (1), each with a size of its own. The app's window shows the one that is in front, the other one's pictures are only counted as shown.
struct Scr{ Win*win; SC*root,*sc[D_MAXL]; u64 onsc[D_MAXL]; bool shown[D_MAXL]; Lk sl; int W,H,HZ,DPI,comp; bool visible; float over[D_MAXL]; DLayer now_l[D_MAXL]; u32 now_n; int pace,dark,light=-1; u64 before,slot,count; Viewport viewport; };
static Scr S[2]={{.HZ=120,.DPI=400,.comp=-1},{.HZ=120,.DPI=400,.comp=-1}}; static int front; static u64 frames,pulse; /* pulse: when the last picture came and which it was, in one number (Rate.kt) */ static Lk cl;
static void tell(Scr&z,u32 type,u64 seq){ cl.lock(); if(z.comp>=0){ DMsg m; memset(&m,0,D_HEAD); m.type=type; m.seq=seq; put(z.comp,m,D_HEAD,-1,type==D_VSYNC?0x4040:0x4000); } cl.unlock(); } // a beat that finds no room is dropped, nothing may wait behind it
// What the panel shows (its layers with their buffers) can be held, to make a small picture of it: when HarmonyOS' screen is left, sent to sleep or switched off. Nothing of it runs for each picture but the copy of the list.
// Android 14 on: a picture whose white is brighter than an ordinary white
static void(*bright)(Tx*,SC*,float,float); static void(*space)(Tx*,SC*,int);
static void light(Scr&z,Tx*t,SC*s,u32 i,float o){ if(o<1)o=1; if(o==z.over[i])return; static bool looked; if(!looked){ looked=true; if(void*l=dlopen("libandroid.so",2)){ bright=(decltype(bright))dlsym(l,"ASurfaceTransaction_setExtendedRangeBrightness"); space=(decltype(space))dlsym(l,"ASurfaceTransaction_setBufferDataSpace"); } LOG("brighter than white: %s",bright&&space?"possible":"not with this Android"); }
  if(!bright||!space)return; if((o>1)!=(z.over[i]>1)){ static int said; if(said++<20)LOG("layer %u: HDR %s",i,o>1?"on":"off"); } z.over[i]=o; space(t,s,o>1?0x18810000:0); bright(t,s,o,o); } // 0x18810000: sRGB that may go beyond its white
struct Held{ u32 n; int w,h; DLayer l[D_MAXL]; }; static Held*slept;
static Held*hold(){ Scr&z=S[front]; z.sl.lock(); Held*q=nullptr; if(z.now_n){ q=new Held; q->w=z.W; q->h=z.H; for(u32 i=0;i<z.now_n;i++){ DLayer&d=z.now_l[i]; if(!(d.flags&1)&&!buf_get(d.ino,1))continue; q->l[q->n++]=d; } } z.sl.unlock(); return q; }
static void let_go(Held*q){ if(!q)return; for(u32 i=0;i<q->n;i++)if(!(q->l[i].flags&1))buf_drop(q->l[i].ino,1,false); delete q; }
static void paint(Held*q,u32*out,int w,int h){ for(u32 i=0;i<q->n;i++){ DLayer&d=q->l[i]; if(d.dst[2]<=0||d.dst[3]<=0)continue; Buf*b=d.flags&1?nullptr:buf_get(d.ino,0); AHBDesc a; void*mem=nullptr; if(!(d.flags&1)){ if(!b)continue; AHardwareBuffer_describe(b->b,&a); if((a.format!=1&&a.format!=2&&a.format!=0x2b)||AHardwareBuffer_lock(b->b,2,-1,nullptr,&mem)){ static int said; if(said++<5)LOG("picture: a layer of format %u is left out",a.format); continue; } }
  float kx=(float)q->w/(float)w,ky=(float)q->h/(float)h,dw=(float)d.dst[2],dh=(float)d.dst[3]; int turn=(int)(d.flags>>2&3); for(int y=0;y<h;y++){ float py=((float)y+.5f)*ky-(float)d.dst[1]; if(py<0||py>=(float)d.dst[3])continue; for(int x=0;x<w;x++){ float px=((float)x+.5f)*kx-(float)d.dst[0]; if(px<0||px>=(float)d.dst[2])continue; u32 c[4]={d.color&255,d.color>>8&255,d.color>>16&255,255};
      if(mem){ u32 s[4]={}; for(int j=0;j<9;j++){ float u=(px+(float)(j%3-1)*kx/3)/dw,v0=(py+(float)(j/3-1)*ky/3)/dh; unturn(turn,u,v0); int ux=d.crop[0]+(int)(u*(float)d.crop[2]),uy=d.crop[1]+(int)(v0*(float)d.crop[3]); if(ux<0)ux=0; if(uy<0)uy=0; if(ux>=(int)a.stride)ux=(int)a.stride-1; if(uy>=(int)a.h)uy=(int)a.h-1; u32 v=((u32*)mem)[(size_t)uy*a.stride+(size_t)ux]; if(a.format==0x2b){ s[0]+=v>>2&255; s[1]+=v>>12&255; s[2]+=v>>22&255; s[3]+=(v>>30)*85; } else { s[0]+=v&255; s[1]+=v>>8&255; s[2]+=v>>16&255; s[3]+=v>>24; } } for(int k=0;k<4;k++)c[k]=s[k]/9; if(d.flags&2||a.format==2)c[3]=255; }
      u32 al=(u32)(d.alpha*256),o=out[y*w+x],left=256-(c[3]*al>>8)*256/255,r=0; for(int k=0;k<3;k++){ u32 was=o>>(16-8*k)&255,v=(c[k]*(d.flags&1?c[3]*al/255:al)+was*left)>>8; r|=(v>255?255:v)<<(16-8*k); } out[y*w+x]=r|0xff000000; } } if(mem)AHardwareBuffer_unlock(b->b,nullptr); } }
struct Flight{ Scr*z; u64 seq; int n; struct{ SC*s; u64 old; }l[D_MAXL]; };
static void complete(void*p,Stats*st){ Flight*f=(Flight*)p; for(int i=0;i<f->n;i++){ int fd=ASurfaceTransactionStats_getPreviousReleaseFenceFd(st,f->l[i].s); ASurfaceControl_release(f->l[i].s); if(fd>=0){ pollfd q={fd,1,0}; poll(&q,1,100); close(fd); } if(f->l[i].old)buf_drop(f->l[i].old,1,false); } tell(*f->z,D_DONE,f->seq); delete f; }
// Every picture gets a refresh of the panel of its own. Given to Android as soon as they were finished, a fifth of the pictures of a fluent movement came in pairs for the
// same refresh: Android dropped the first of the two and the next refresh had none.
static u64 beat_at,beat_len=8333333;
static u64 next_slot(u64&slot){ timespec x; clock_gettime(1,&x); u64 now=(u64)x.s*1000000000+(u64)x.n,l=__atomic_load_n(&beat_len,__ATOMIC_RELAXED),b=__atomic_load_n(&beat_at,__ATOMIC_RELAXED),at=now+l*3/4; if(!b||now>b+1000000000)return 0; u64 t=b+(at>b?(at-b+l-1)/l:0)*l; if(t<slot+l/2)t+=l*((slot+l/2-t)/l+1); if(t>at+l*3)t=at; slot=t; return t-l/2; }
static bool layer(Scr&z,Tx*t,u32 i,const DLayer&d,int*fence){
  SC*s=z.sc[i]; ARect dst=z.viewport.place({d.dst[0],d.dst[1],d.dst[0]+d.dst[2],d.dst[1]+d.dst[3]});
  if(!s||dst.l>=dst.r||dst.t>=dst.b)return false;
  Buf*b=d.flags&1?nullptr:buf_get(d.ino,1); if(!b&&!(d.flags&1)){ static int said; if(said++<10)LOG("unknown buffer %llu",(unsigned long long)d.ino); return false; }
  ASurfaceTransaction_setZOrder(t,s,(int)i+1); if(!z.shown[i]){ ASurfaceTransaction_setVisibility(t,s,1); z.shown[i]=true; ASurfaceTransaction_setFrameRate(t,s,(float)(z.pace?z.pace:z.HZ),0); }
  if(b){
    ARect src={d.crop[0],d.crop[1],d.crop[0]+d.crop[2],d.crop[1]+d.crop[3]};
    if(!z.onsc[i]){ ASurfaceTransaction_setCrop(t,s,{}); ASurfaceTransaction_setColor(t,s,0,0,0,0,0); }
    ASurfaceTransaction_setBuffer(t,s,b->b,fence?*fence:-1); if(fence)*fence=-1;
    ASurfaceTransaction_setGeometry(t,s,src,dst,z.viewport.turned(d.flags>>2&3)); ASurfaceTransaction_setBufferTransparency(t,s,d.flags&2?2:1); ASurfaceTransaction_setBufferAlpha(t,s,d.alpha); light(z,t,s,i,d.over); z.onsc[i]=d.ino;
  } else {
    // A colour has no buffer to bound it, so give it its own crop.
    ARect bounds={0,0,dst.r-dst.l,dst.b-dst.t};
    ASurfaceTransaction_setBuffer(t,s,nullptr,-1); ASurfaceTransaction_setGeometry(t,s,bounds,dst,0); ASurfaceTransaction_setCrop(t,s,bounds); ASurfaceTransaction_setBufferAlpha(t,s,1);
    ASurfaceTransaction_setColor(t,s,(d.color&255)/255.f,(d.color>>8&255)/255.f,(d.color>>16&255)/255.f,d.alpha,0); z.onsc[i]=0;
  }
  return true;
}
// The picture goes to Android only when the GPU has finished it: with the fence alone the panel showed pictures that were still being drawn (flicker that no recording shows).
static void show(Scr&z,DMsg&m,int*fds,int nf){ for(int i=0;i<nf;i++){ pollfd q={fds[i],1,0}; poll(&q,1,1000); }
  if(z.pace&&z.pace*2<=z.HZ){ timespec x; clock_gettime(1,&x); u64 at=(u64)x.s*1000000000+(u64)x.n,next=z.before+1000000000/(u32)z.pace; if(next>at&&next-at<100000000){ usleep((u32)((next-at)/1000)); at=next; } z.before=at; } // small, in the app's pages: HarmonyOS waits with the next picture until this one was taken
  z.sl.lock(); if(!z.visible||!z.root){ z.sl.unlock(); for(int i=0;i<nf;i++)close(fds[i]); tell(z,D_DONE,m.seq); return; }
  Tx*t=ASurfaceTransaction_create(); Flight*f=new Flight; f->z=&z; f->seq=m.seq; bool used[D_MAXL+1]={}; if(m.n>D_MAXL)m.n=D_MAXL; { if(!frames++)LOG("first picture: %u layers",m.n); timespec x; clock_gettime(1,&x); __atomic_store_n(&pulse,((u64)x.s*1000000+(u64)x.n/1000)<<20|(frames&0xfffff),__ATOMIC_RELAXED); } z.now_n=m.n; z.count++; memcpy(z.now_l,m.l,m.n*sizeof(DLayer));
  for(u32 i=0;i<m.n;i++){ DLayer&d=m.l[i]; u64 old=z.onsc[i];
    if(!layer(z,t,i,d,d.fence>=0&&d.fence<nf?&fds[d.fence]:nullptr))continue;
    f->l[f->n++]={z.sc[i],old}; used[i]=true; }
  for(int i=0;i<D_MAXL;i++)if(!used[i]&&z.shown[i]){ ASurfaceTransaction_setVisibility(t,z.sc[i],0); ASurfaceTransaction_setBuffer(t,z.sc[i],nullptr,-1); f->l[f->n].s=z.sc[i]; f->l[f->n++].old=z.onsc[i]; z.onsc[i]=0; z.shown[i]=false; }
  for(int i=0;i<f->n;i++)ASurfaceControl_acquire(f->l[i].s); // a turn can replace the surface before complete()
  if(u64 at=next_slot(z.slot))ASurfaceTransaction_setDesiredPresentTime(t,(long)at); ASurfaceTransaction_setOnComplete(t,f,complete); ASurfaceTransaction_apply(t); ASurfaceTransaction_delete(t); z.sl.unlock(); for(int i=0;i<nf;i++)if(fds[i]>=0)close(fds[i]); }
// A new surface shows at once what the last one showed: HarmonyOS itself draws again only when something changes.
static void again(Scr&z){ Tx*t=ASurfaceTransaction_create(); ASurfaceTransaction_setCrop(t,z.root,z.viewport.place({0,0,z.W,z.H}));
  for(u32 i=0;i<z.now_n;i++)layer(z,t,i,z.now_l[i],nullptr);
  ASurfaceTransaction_apply(t); ASurfaceTransaction_delete(t); }
// Same surface, new size/rotation: move existing layers without re-binding buffers or leaking pins.
static void refit(Scr&z){ Tx*t=ASurfaceTransaction_create(); ASurfaceTransaction_setCrop(t,z.root,z.viewport.place({0,0,z.W,z.H}));
  for(u32 i=0;i<z.now_n;i++){
    if(!z.shown[i]||!z.sc[i])continue;
    const DLayer&d=z.now_l[i]; ARect dst=z.viewport.place({d.dst[0],d.dst[1],d.dst[0]+d.dst[2],d.dst[1]+d.dst[3]});
    if(dst.l>=dst.r||dst.t>=dst.b){ ASurfaceTransaction_setVisibility(t,z.sc[i],0); z.shown[i]=false; continue; }
    if(d.flags&1){ ARect bounds={0,0,dst.r-dst.l,dst.b-dst.t}; ASurfaceTransaction_setGeometry(t,z.sc[i],bounds,dst,0); ASurfaceTransaction_setCrop(t,z.sc[i],bounds); }
    else { ARect src={d.crop[0],d.crop[1],d.crop[0]+d.crop[2],d.crop[1]+d.crop[3]}; ASurfaceTransaction_setGeometry(t,z.sc[i],src,dst,z.viewport.turned(d.flags>>2&3)); }
  }
  ASurfaceTransaction_apply(t); ASurfaceTransaction_delete(t); }
static bool unseen; // while HarmonyOS starts it is told to draw, slowly, though no surface is there: without the beat its start stands still at the first picture
static void beat(u64 t,void*c){ AChoreographer_postFrameCallback64(c,beat,c); u64 d=t-beat_at; if(d>4000000&&d<45000000)__atomic_store_n(&beat_len,d,__ATOMIC_RELAXED); __atomic_store_n(&beat_at,t,__ATOMIC_RELAXED); static u32 turn; const bool here=S[0].visible||S[1].visible; const int fast=S[front].pace; u32 per=(u32)((1000000000+beat_len/2)/beat_len),slow=here?(u32)fast:30,every=slow&&per>slow?per/slow:1; if((here||unseen)&&++turn%every==0)tell(S[0],D_VSYNC,t); }
// Hardly any work, but the picture waits for it: like Android's own display threads (nice -8)
static void quick(){ syscall(140,0,0,-8); }
static void*beats(void*){ quick(); ALooper_prepare(0); void*c=AChoreographer_getInstance(); AChoreographer_postFrameCallback64(c,beat,c); for(;;)ALooper_pollOnce(-1,nullptr,nullptr,nullptr); return nullptr; }
// ---- those who ask ----
// Of the files of a buffer the one that is the picture's memory. Qualcomm's allocator has it first, MediaTek's behind two of its own (gralloc_extra and what it knows of the buffer)
static int pixels(const NH*h){ for(int i=0;h&&i<h->numFds;i++){ char p[40],l[24]; snprintf(p,sizeof p,"/proc/self/fd/%d",h->data[i]); ssize_t n=readlink(p,l,sizeof l); if((n>=7&&!memcmp(l,"/dmabuf",7))||(n>=17&&!memcmp(l,"anon_inode:dmabuf",17)))return h->data[i]; } return h&&h->numFds>0?h->data[0]:-1; }
// Read and written by the CPU "often" gives memory that goes through its caches. Mali phones get that: MediaTek's other kind cannot do atomic operations, and a single one, by whichever program, takes the phone down (drivers/display/gralloc.cc)
static bool cached(){ static int k=-1; if(k<0){ char l[8]; k=readlink("/sys/class/misc/mali0",l,sizeof l)>0||!access("/dev/mali0",0); } return k; }
static void alloc(int s,DMsg&m){ u32 bpp=d_bpp(m.fmt),rows=(u32)((((m.size+4095)&~4095ull)+D_META+m.stride-1)/m.stride); AHBDesc d; memset(&d,0,sizeof d); d.w=m.stride/bpp; d.h=rows; d.layers=1; d.format=d_android(m.fmt); d.usage=(cached()?0x33:0x22)|0x100|0x200|0x800; AHB*b=nullptr; int fd=-1,e=AHardwareBuffer_allocate(&d,&b); if(!e){ AHardwareBuffer_describe(b,&d); const NH*h=AHardwareBuffer_getNativeHandle(b); const int mem=pixels(h); u64 st[32]; if(d.stride*bpp==m.stride&&mem>=0&&!fstat(mem,st)){ fd=mem; Buf*q=new Buf; q->ino=st[1]; q->b=b; q->w=(u32)m.w; q->h=(u32)m.h; bl.lock(); q->next=bufs[q->ino&255]; bufs[q->ino&255]=q; nbuf++; bl.unlock(); m.seq=q->ino; } else { LOG("%dx%d format %u: row of %u bytes, wanted %u",m.w,m.h,m.fmt,d.stride*bpp,m.stride); AHardwareBuffer_release(b); } } else LOG("%dx%d format %u: %d",m.w,m.h,m.fmt,e); put(s,m,D_HEAD,fd); }
// ---- sound: AAudio takes the samples straight out of the memory shared with HarmonyOS' driver (protocol/pcm.h) ----
struct Snd{ DRing*r; size_t len; AA*a; u32 fb,rate,part,least,most,skips,calls,dry,xruns; long calm; bool on,cut; };
// How much lies ready between HarmonyOS and Android: three parts of 20 ms. Each time it was not enough one more, and after a quiet minute one less, but never again as little as was too little.
static void depth(Snd*q,bool dry){ DRing*r=q->r; const u32 f=r->fill; if(dry){ q->dry++; if(q->cut){ q->least=f+q->part<q->most?f+q->part:q->most; q->cut=false; } if(f+q->part<=q->most)__atomic_store_n(&r->fill,f+q->part,__ATOMIC_RELEASE); q->calm=0; } else if(q->calm>(long)q->rate*60){ q->calm=0; if(f>=q->least+q->part){ __atomic_store_n(&r->fill,f-q->part,__ATOMIC_RELEASE); q->cut=true; } } }
static int feed(AA*a,void*p,void*out,int n){ Snd*q=(Snd*)p; DRing*r=q->r; u8*o=(u8*)out,*d=(u8*)r+4096; u32 sk=__atomic_load_n(&r->skips,__ATOMIC_ACQUIRE),rd=r->rd; if(sk!=q->skips){ q->skips=sk; if((int)(r->skip-rd)>0)rd=r->skip; q->on=false; }
  u32 have=__atomic_load_n(&r->wr,__ATOMIC_ACQUIRE)-rd,want=(u32)n; const bool last=__atomic_load_n(&r->last,__ATOMIC_ACQUIRE); if(!q->on&&(have+q->part>=r->fill||(have&&last)))q->on=true; if(q->on){ q->calm+=n; while(want&&have){ u32 at=rd%r->cap,k=want<have?want:have; if(k>r->cap-at)k=r->cap-at; memcpy(o,d+(size_t)at*q->fb,(size_t)k*q->fb); o+=(size_t)k*q->fb; rd+=k; want-=k; have-=k; } }
  if(want){ memset(o,0,(size_t)want*q->fb); if(q->on&&!last)depth(q,true); q->on=false; } else depth(q,false); __atomic_store_n(&r->rd,rd,__ATOMIC_RELEASE); __atomic_add_fetch(&r->tick,1,__ATOMIC_RELEASE); if(have+q->part<=r->fill||last)syscall(98,&r->tick,1,1,nullptr,nullptr,0);
  if(!(q->calls++&15)){ long f,t; if(!AAudioStream_getTimestamp(a,1,&f,&t)){ timespec x; clock_gettime(1,&x); long h=AAudioStream_getFramesWritten(a)+n-(f+(x.s*1000000000+x.n-t)*(long)q->rate/1000000000); r->hw=h>0&&h<(long)q->rate?(u32)h:0; } else r->hw=(u32)AAudioStream_getBufferSizeInFrames(a);
    const u32 xr=(u32)AAudioStream_getXRunCount(a); if(xr>q->xruns){ q->xruns=xr; AAudioStream_setBufferSizeInFrames(a,AAudioStream_getBufferSizeInFrames(a)+AAudioStream_getFramesPerBurst(a)); } } return 0; }
static void lost(AA*,void*p,int e){ Snd*q=(Snd*)p; LOG("sound ends: %s",AAudio_convertResultToText(e)); __atomic_store_n(&q->r->dead,1,__ATOMIC_RELEASE); __atomic_add_fetch(&q->r->tick,1,__ATOMIC_RELEASE); syscall(98,&q->r->tick,1,1,nullptr,nullptr,0); } // the driver connects again, then to where the sound goes now
static void sound_end(Snd*q){ if(!q)return; if(q->a){ AAudioStream_close(q->a); if(q->part)LOG("sound ends: ran dry %u times, Android %u times, %u ms kept ready, %u ms inside Android",q->dry,q->xruns,q->r->fill*1000/q->rate,q->r->hw*1000/q->rate); } if(q->r)munmap(q->r,q->len); delete q; }
// the microphone: what HarmonyOS does not fetch in time is lost, the newest first
static int hear(AA*,void*p,void*in,int n){ Snd*q=(Snd*)p; DRing*r=q->r; const u8*i=(const u8*)in; u8*d=(u8*)r+4096; u32 w=r->wr,room=r->cap-(w-__atomic_load_n(&r->rd,__ATOMIC_ACQUIRE)),k=(u32)n<room?(u32)n:room; while(k){ u32 at=w%r->cap,c=k<r->cap-at?k:r->cap-at; memcpy(d+(size_t)at*q->fb,i,(size_t)c*q->fb); i+=(size_t)c*q->fb; w+=c; k-=c; } __atomic_store_n(&r->wr,w,__ATOMIC_RELEASE); __atomic_add_fetch(&r->tick,1,__ATOMIC_RELEASE); syscall(98,&r->tick,1,1,nullptr,nullptr,0); return 0; }
static Snd*sound(int s,DMsg&m){ const bool mic=m.type==D_MIC; Snd*q=new Snd; int fd=-1,e=-1; u32 bytes=m.fmt==1?2:m.fmt==3?3:4; if(m.w>=8000&&m.w<=384000&&m.h>0&&m.h<=8&&m.fmt>=1&&m.fmt<=4&&m.stride==bytes*(u32)m.h){ u32 cap=1024; while(cap<(u32)m.w/(mic?12:4))cap*=2; q->fb=m.stride; q->rate=(u32)m.w; if(!mic){ q->part=m.n&&m.n<=cap/8?m.n:cap/8; q->least=q->part*3; q->most=cap; } q->len=4096+(size_t)cap*q->fb;
    fd=memfd_create("msh sound",1); void*p=fd>=0&&!ftruncate(fd,(long)q->len)?mmap(nullptr,q->len,3,1,fd,0):(void*)-1; if(p!=(void*)-1){ q->r=(DRing*)p; q->r->cap=cap; q->r->fill=q->least; AAB*b; if(!(e=AAudio_createStreamBuilder(&b))){ AAudioStreamBuilder_setFormat(b,(int)m.fmt); AAudioStreamBuilder_setSampleRate(b,m.w); AAudioStreamBuilder_setChannelCount(b,m.h); if(mic){ AAudioStreamBuilder_setDirection(b,1); AAudioStreamBuilder_setInputPreset(b,5); } else AAudioStreamBuilder_setPerformanceMode(b,12); /* low latency: without it a phone may choose the way made for saving power, 150 ms long, that takes 80 ms at a sip */ AAudioStreamBuilder_setDataCallback(b,mic?hear:feed,q); AAudioStreamBuilder_setErrorCallback(b,lost,q); e=AAudioStreamBuilder_openStream(b,&q->a); if(e)q->a=nullptr; AAudioStreamBuilder_delete(b); if(!e&&!mic){ const int sip=AAudioStream_getFramesPerBurst(q->a); if(sip>0&&(u32)sip>q->part){ q->least=(u32)sip*2+q->part; if(q->least>cap)q->least=cap; q->r->fill=q->least; } /* more than what is there at once would never come whole */ if(sip>0&&AAudioStream_getPerformanceMode(q->a)==12)AAudioStream_setBufferSizeInFrames(q->a,sip*3>m.w/100?sip*3:m.w/100); LOG("sound: Android takes %d frames at a time, %d ready inside it, way %d",sip,AAudioStream_getBufferSizeInFrames(q->a),AAudioStream_getPerformanceMode(q->a)); } if(!e)e=AAudioStream_requestStart(q->a); } } }
  LOG("%s: %d Hz, %d channels, format %u: %s",mic?"microphone":"sound",m.w,m.h,m.fmt,e?AAudio_convertResultToText(e):"open"); if(e){ sound_end(q); q=nullptr; } m.size=q?q->len:0; put(s,m,D_HEAD,q?fd:-1); if(fd>=0)close(fd); return q; }
#include "video.h"
// HarmonyOS' screen is off when every one it has spoken of is
static int off(){ int a=__atomic_load_n(&S[0].dark,__ATOMIC_ACQUIRE),b=__atomic_load_n(&S[1].dark,__ATOMIC_ACQUIRE); return (a==2||b==2)&&a!=1&&b!=1; }
// memory for a picture that is never shown (D_PLAIN). The file keeps it, the buffer's own object is not needed.
static void plain(int s,DMsg&m){ AHBDesc d; memset(&d,0,sizeof d); d.w=(u32)m.size; d.h=d.layers=1; d.format=0x21; d.usage=3|0x30|1u<<24; AHB*b=nullptr; int fd=-1,e=m.size&&m.size<1u<<31?AHardwareBuffer_allocate(&d,&b):-22; if(!e){ const NH*h=AHardwareBuffer_getNativeHandle(b); if(h&&h->numFds>0)fd=h->data[0]; } if(fd<0)LOG("%llu bytes: %d",(unsigned long long)m.size,e); put(s,m,D_HEAD,fd); if(b)AHardwareBuffer_release(b); }
// ---- vibrator: HarmonyOS' vibrator VDI sends VibMsg packets (protocol/vib.h); a daemon thread in Main.java reads them via vibNext() ----
static Lk vl; static VibMsg vib_last; static u32 vib_seq,vib_seen,vib_conns;
static void vib_push(const VibMsg&q){ vl.lock(); vib_last=q; if(vib_last.count>VIB_MAX_STEPS)vib_last.count=VIB_MAX_STEPS; __atomic_add_fetch(&vib_seq,1,__ATOMIC_RELEASE); vl.unlock(); syscall(98,&vib_seq,129,1,nullptr,nullptr,0); }
static void vib_serve(int s){ __atomic_add_fetch(&vib_conns,1,__ATOMIC_ACQ_REL); VibMsg q; for(;;){ iovec v={&q,sizeof q}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1; ssize_t r; do r=recvmsg(s,&h,0x40000000); while(r<0&&*__errno()==4); if(r<(ssize_t)sizeof q)break; vib_push(q); } if(__atomic_sub_fetch(&vib_conns,1,__ATOMIC_ACQ_REL)==0){ VibMsg stop; memset(&stop,0,sizeof stop); stop.op=VIB_STOP; vib_push(stop); } }
// ---- sensors: HarmonyOS' sensor VDI sends SenCmd over MSHDISP (protocol/sen.h); Main.java answers with SensorManager events ----
static Lk sen_sl,sen_ql; static int sen_fd=-1; static SenInfo sen_cat[SEN_MAX]; static int sen_ncat;
static SenCmd sen_q[32]; static u32 sen_qh,sen_qt,sen_seq;
static void sen_cmd_push(const SenCmd&q){ sen_ql.lock(); if(sen_qh-sen_qt<32)sen_q[sen_qh++&31]=q; __atomic_add_fetch(&sen_seq,1,__ATOMIC_RELEASE); sen_ql.unlock(); syscall(98,&sen_seq,129,1,nullptr,nullptr,0); }
static void sen_serve(int s){ sen_sl.lock(); sen_fd=s; sen_sl.unlock(); SenCmd q; for(;;){ iovec v={&q,sizeof q}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1; ssize_t r; do r=recvmsg(s,&h,0x40000000); while(r<0&&*__errno()==4); if(r<(ssize_t)sizeof q)break;
    if(q.op==SEN_LIST){ sen_sl.lock(); int n=sen_ncat; SenInfo tmp[SEN_MAX]; if(n>0)memcpy(tmp,sen_cat,(size_t)n*sizeof(SenInfo)); sen_sl.unlock(); u8 zero=0; iovec ov={n>0?(void*)tmp:(void*)&zero,n>0?(size_t)n*sizeof(SenInfo):1}; msghdr oh; memset(&oh,0,sizeof oh); oh.iov=&ov; oh.iovlen=1; sendmsg(s,&oh,0x4000); }
    else if(q.op==SEN_ENABLE||q.op==SEN_DISABLE||q.op==SEN_BATCH)sen_cmd_push(q); }
  sen_sl.lock(); if(sen_fd==s)sen_fd=-1; sen_sl.unlock(); SenCmd rst={SEN_RESET,0,0,0}; sen_cmd_push(rst); }
// ---- Wi-Fi: HarmonyOS' Wi-Fi HAL/wpa sends WifiCmd over MSHDISP (protocol/wifi.h); Main.java answers via wifiDone() ----
struct WifiWait{ u32 id,done; int res; bool used; };
static Lk wifi_ql; static WifiCmd wifi_q[16]; static WifiWait wifi_w[16]; static u32 wifi_qh,wifi_qt,wifi_seq,wifi_next_id;
static void wifi_serve(int s){
  WifiCmd q; iovec v={&q,sizeof q}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1;
  ssize_t r; do r=recvmsg(s,&h,0x40000000); while(r<0&&*__errno()==4);
  if(r<(ssize_t)sizeof q)return;
  int slot=-1,res=WIFI_RES_FAIL; u32 id=0;
  wifi_ql.lock();
  if(wifi_qh-wifi_qt<16){
    for(int i=0;i<16;i++)if(!wifi_w[i].used){ slot=i; break; }
    if(slot>=0){
      id=++wifi_next_id; if(!id)id=++wifi_next_id;
      q.id=id; q.ssid[32]=0; q.bssid[17]=0; q.psk[64]=0;
      wifi_w[slot]={id,0,WIFI_RES_FAIL,true};
      wifi_q[wifi_qh++&15]=q;
      __atomic_add_fetch(&wifi_seq,1,__ATOMIC_RELEASE);
    }
  }
  wifi_ql.unlock();
  if(slot>=0){
    syscall(98,&wifi_seq,129,1,nullptr,nullptr,0);
    for(int k=0;k<14;k++){
      if(__atomic_load_n(&wifi_w[slot].done,__ATOMIC_ACQUIRE))break;
      timespec ts={1,0}; syscall(98,&wifi_w[slot].done,128,0,&ts,nullptr,0);
    }
    wifi_ql.lock();
    if(__atomic_load_n(&wifi_w[slot].done,__ATOMIC_ACQUIRE))res=wifi_w[slot].res;
    wifi_w[slot]={};
    wifi_ql.unlock();
  }
  iovec ov={&res,sizeof res}; msghdr oh; memset(&oh,0,sizeof oh); oh.iov=&ov; oh.iovlen=1;
  sendmsg(s,&oh,0x4000);
}
static void wifi_reset(){
  wifi_ql.lock(); wifi_qt=wifi_qh;
  for(int i=0;i<16;i++)if(wifi_w[i].used){ wifi_w[i].res=WIFI_RES_FAIL; __atomic_store_n(&wifi_w[i].done,1,__ATOMIC_RELEASE); syscall(98,&wifi_w[i].done,129,1,nullptr,nullptr,0); }
  wifi_ql.unlock();
}
// ---- GNSS: HarmonyOS' vendorGnssAdapter.so sends GpsCmd over MSHDISP (protocol/gps.h); Main.java answers with LocationManager fixes ----
static Lk gps_sl,gps_ql; static int gps_fd=-1;
static GpsCmd gps_q[16]; static u32 gps_qh,gps_qt,gps_seq;
static void gps_cmd_push(const GpsCmd&q){ gps_ql.lock(); if(gps_qh-gps_qt<16)gps_q[gps_qh++&15]=q; __atomic_add_fetch(&gps_seq,1,__ATOMIC_RELEASE); gps_ql.unlock(); syscall(98,&gps_seq,129,1,nullptr,nullptr,0); }
static void gps_serve(int s){ gps_sl.lock(); gps_fd=s; gps_sl.unlock(); GpsCmd q; for(;;){ iovec v={&q,sizeof q}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1; ssize_t r; do r=recvmsg(s,&h,0x40000000); while(r<0&&*__errno()==4); if(r<(ssize_t)sizeof q)break;
    if(q.op==GPS_START||q.op==GPS_STOP)gps_cmd_push(q); }
  gps_sl.lock(); if(gps_fd==s)gps_fd=-1; gps_sl.unlock(); GpsCmd rst={GPS_RESET,0}; gps_cmd_push(rst); }
// how bright HarmonyOS wants the panel; -1 when it has ended
static const int LF=eventfd(0,02000000); static int lit_n=-1; static void lit(int n){ __atomic_store_n(&lit_n,n,__ATOMIC_RELEASE); u64 o=1; write(LF,&o,8); }
static void*serve(void*p){ int s=(int)(long)p; Scr*z=S; DMsg*m=new DMsg; Snd*snd=nullptr; int fds[D_MAXL+1]; for(;;){ int n=get(s,*m,fds,D_MAXL+1); if(n<0)break; if(m->type==D_ALLOC)alloc(s,*m); else if(m->type==D_PLAIN)plain(s,*m); else if(m->type==D_POWER){ if(m->n&&!off())let_go(__atomic_exchange_n(&slept,hold(),__ATOMIC_ACQ_REL)); __atomic_store_n(&S[m->w==1].dark,m->n?2:1,__ATOMIC_RELEASE); LOG("HarmonyOS' screen %d: %s",m->w,m->n?"off":"on"); } else if(m->type==D_LIGHT){ S[m->w==1].light=(int)m->n; if((m->w==1)==front)lit((int)m->n); } else if(m->type==D_AUDIO||m->type==D_MIC){ sound_end(snd); snd=sound(s,*m); } else if(m->type==D_CAMERA){ static void(*go)(int,bool); if(!go)if(void*l=dlopen("libcam.so",2))go=(void(*)(int,bool))dlsym(l,"cam_serve"); for(int i=0;i<n;i++)close(fds[i]); if(go)go(s,S[1].W>0); break; } else if(m->type==D_VIBRATOR){ for(int i=0;i<n;i++)close(fds[i]); vib_serve(s); break; } else if(m->type==D_SENSOR){ for(int i=0;i<n;i++)close(fds[i]); sen_serve(s); break; } else if(m->type==D_WIFI){ for(int i=0;i<n;i++)close(fds[i]); wifi_serve(s); break; } else if(m->type==D_GPS){ for(int i=0;i<n;i++)close(fds[i]); gps_serve(s); break; } else if(m->type==D_VIDEO){ video(s,*m,n?fds[0]:-1); for(int i=0;i<n;i++)close(fds[i]); break; } else if(m->type==D_FREE)buf_drop(m->seq,0,true); else if(m->type==D_SHOW){ show(*z,*m,fds,n); continue; } else if(m->type==D_DISPLAY){ z=&S[m->n==1]; while(!z->W)usleep(20000); m->type=D_HELLO; m->w=z->W; m->h=z->H; m->hz=z->HZ; m->dpi=z->DPI; m->n=S[1].W?2:1; put(s,*m,D_HEAD,-1); quick(); cl.lock(); z->comp=s; cl.unlock(); LOG("display driver connected: screen %d, %dx%d %d Hz",(int)(z-S),z->W,z->H,z->HZ); } for(int i=0;i<n;i++)close(fds[i]); }
  cl.lock(); if(z->comp==s)z->comp=-1; cl.unlock(); sound_end(snd); close(s); delete m; return nullptr; }
static void*door(void*p){ int l=(int)(long)p; for(;;){ int s=accept4(l,nullptr,nullptr,02000000); if(s<0){ usleep(10000); continue; } u32 who[3]={0,~0u,0},n=12; getsockopt(s,1,17,who,&n); long t; if(who[1]!=getuid()||pthread_create(&t,nullptr,serve,(void*)(long)s))close(s); } return nullptr; }
// the address: the one the runtime makes of MSHDISP (runtime/sys.cc, sun()), with the number of this run of HarmonyOS in it
J int Java_moe_n4tsu_ash_Main_listen(void*,void*,long magic){ static int l=-1; static bool on; int old=l; l=socket(1,5|02000000,0); struct{ unsigned short fam; char p[108]; }a; memset(&a,0,sizeof a); a.fam=1; a.p[1]='m'; for(int i=0;i<8;i++)a.p[2+i]="0123456789abcdef"[(u64)magic>>(60-4*i)&15]; size_t k=strlen(MSHDISP); memcpy(a.p+10,MSHDISP,k); if(bind(l,&a,(u32)(2+10+k))||listen(l,64)){ int e=*__errno(); LOG("listen: %d",e); return e; } (void)old; long t; pthread_create(&t,nullptr,door,(void*)(long)l); if(!on){ on=true; pthread_create(&t,nullptr,beats,nullptr); } return 0; }
J int Java_moe_n4tsu_ash_Main_asleep(void*,void*){ return off(); }
// waits until it changes
J int Java_moe_n4tsu_ash_Main_brightness(void*,void*){ u64 o; read(LF,&o,8); return __atomic_load_n(&lit_n,__ATOMIC_ACQUIRE); }
// HarmonyOS has ended: nobody will ask for its buffers again
J void Java_moe_n4tsu_ash_Main_forget(void*,void*){ VibMsg stop; memset(&stop,0,sizeof stop); stop.op=VIB_STOP; vib_push(stop); SenCmd rst={SEN_RESET,0,0,0}; sen_cmd_push(rst); GpsCmd grst={GPS_RESET,0}; gps_cmd_push(grst); wifi_reset(); let_go(__atomic_exchange_n(&slept,(Held*)nullptr,__ATOMIC_ACQ_REL)); for(Scr&z:S){ z.sl.lock(); z.now_n=0; z.sl.unlock(); z.dark=0; } bl.lock(); int n=0; for(auto&h:bufs)for(Buf**p=&h;*p;){ Buf*b=*p; b->dead=true; if(b->pins>0){ p=&b->next; continue; } *p=b->next; nbuf--; n++; AHardwareBuffer_release(b->b); delete b; } bl.unlock(); lit(-1); frames=0; LOG("%d buffers of the last run let go, %u still shown",n,nbuf); }
J void Java_moe_n4tsu_ash_Main_senCatalog(void**env,void*,void*types,void*ranges,void*res,void*powers,void*minUs,void*maxUs,int count){
  if(count<0)count=0; if(count>SEN_MAX)count=SEN_MAX;
  int ty[SEN_MAX],mn[SEN_MAX],mx[SEN_MAX]; float rg[SEN_MAX],rs[SEN_MAX],pw[SEN_MAX];
  auto gi=(void(*)(void*,void*,int,int,int*))((void**)*env)[203];
  auto gf=(void(*)(void*,void*,int,int,float*))((void**)*env)[205];
  if(count>0){ gi(env,types,0,count,ty); gf(env,ranges,0,count,rg); gf(env,res,0,count,rs); gf(env,powers,0,count,pw); gi(env,minUs,0,count,mn); gi(env,maxUs,0,count,mx); }
  sen_sl.lock(); sen_ncat=count; for(int i=0;i<count;i++)sen_cat[i]={ty[i],rg[i],rs[i],pw[i],mn[i],mx[i]}; sen_sl.unlock();
  LOG("sensor catalog: %d sensors",count); }
J int Java_moe_n4tsu_ash_Main_senNext(void**env,void*,void*out){
  SenCmd q; for(;;){ u32 cur=__atomic_load_n(&sen_seq,__ATOMIC_ACQUIRE); sen_ql.lock(); if(sen_qh!=sen_qt){ q=sen_q[sen_qt++&31]; sen_ql.unlock(); break; } sen_ql.unlock(); syscall(98,&sen_seq,128,cur,nullptr,nullptr,0); }
  int b[3]={(int)q.op,q.type,q.period_us}; ((void(*)(void*,void*,int,int,const int*))((void**)*env)[211])(env,out,0,3,b); return 3; }
// A phone that folds: the magnet (type 17: which values are valid, 1: open) and the hinge (type 267: the angle is the 7th value), as OpenHarmony's window manager reads them.
J void Java_moe_n4tsu_ash_Main_senFold(void*,void*,long ts,int hall,float angle){
  SenEv e; memset(&e,0,sizeof e); e.accuracy=3; e.timestamp=ts; if(hall>=0){ e.type=17; e.count=5; e.v[0]=2; e.v[1]=(float)hall; } else { e.type=267; e.count=13; e.v[6]=angle; }
  sen_sl.lock(); int fd=sen_fd; sen_sl.unlock(); if(fd<0)return; iovec v={&e,sizeof e}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1; sendmsg(fd,&h,0x4040); }
J void Java_moe_n4tsu_ash_Main_senEvent(void*,void*,int type,long ts,int acc,float v0,float v1,float v2,float v3,int count){
  if(count<1||count>4)return;
  SenEv e; memset(&e,0,sizeof e); e.type=type; e.accuracy=acc; e.timestamp=ts; e.count=(u32)count; e.v[0]=v0; e.v[1]=v1; e.v[2]=v2; e.v[3]=v3;
  sen_sl.lock(); int fd=sen_fd; sen_sl.unlock();
  if(fd<0)return;
  iovec v={&e,sizeof e}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1;
  sendmsg(fd,&h,0x4040); }
J int Java_moe_n4tsu_ash_Main_wifiNext(void**env,void*,void*out,int cap){
  if(!out||cap<(int)sizeof(WifiCmd))return 0;
  WifiCmd q; for(;;){ u32 cur=__atomic_load_n(&wifi_seq,__ATOMIC_ACQUIRE); wifi_ql.lock(); if(wifi_qh!=wifi_qt){ q=wifi_q[wifi_qt++&15]; wifi_ql.unlock(); break; } wifi_ql.unlock(); syscall(98,&wifi_seq,128,cur,nullptr,nullptr,0); }
  ((void(*)(void*,void*,int,int,const u8*))((void**)*env)[208])(env,out,0,(int)sizeof(WifiCmd),(const u8*)&q); return (int)sizeof(WifiCmd); }
J void Java_moe_n4tsu_ash_Main_wifiDone(void*,void*,int id,int res){
  int slot=-1; wifi_ql.lock(); for(int i=0;i<16;i++)if(wifi_w[i].used&&wifi_w[i].id==(u32)id){ wifi_w[i].res=res; __atomic_store_n(&wifi_w[i].done,1,__ATOMIC_RELEASE); slot=i; break; } wifi_ql.unlock();
  if(slot>=0)syscall(98,&wifi_w[slot].done,129,1,nullptr,nullptr,0); }
J int Java_moe_n4tsu_ash_Main_gpsNext(void**env,void*,void*out){
  GpsCmd q; for(;;){ u32 cur=__atomic_load_n(&gps_seq,__ATOMIC_ACQUIRE); gps_ql.lock(); if(gps_qh!=gps_qt){ q=gps_q[gps_qt++&15]; gps_ql.unlock(); break; } gps_ql.unlock(); syscall(98,&gps_seq,128,cur,nullptr,nullptr,0); }
  int b[2]={(int)q.op,(int)q.interval_ms}; ((void(*)(void*,void*,int,int,const int*))((void**)*env)[211])(env,out,0,2,b); return 2; }
J void Java_moe_n4tsu_ash_Main_gpsFix(void*,void*,int flags,int sats,double lat,double lon,double alt,float speed,float bearing,float hacc,float vacc,float sacc,float bacc,long timeMs,long bootNs){
  GpsFix f; memset(&f,0,sizeof f); f.flags=(u32)flags; f.sats=(u32)sats; f.lat=lat; f.lon=lon; f.alt=alt; f.speed=speed; f.bearing=bearing; f.hacc=hacc; f.vacc=vacc; f.sacc=sacc; f.bacc=bacc; f.time_ms=timeMs; f.boot_ns=(u64)bootNs;
  gps_sl.lock(); int fd=gps_fd; gps_sl.unlock();
  if(fd<0)return;
  iovec v={&f,sizeof f}; msghdr h; memset(&h,0,sizeof h); h.iov=&v; h.iovlen=1;
  sendmsg(fd,&h,0x4040); }
J int Java_moe_n4tsu_ash_Main_vibNext(void**env,void*,void*out,int cap){ u32 cur=__atomic_load_n(&vib_seq,__ATOMIC_ACQUIRE); while(cur==vib_seen){ syscall(98,&vib_seq,128,cur,nullptr,nullptr,0); cur=__atomic_load_n(&vib_seq,__ATOMIC_ACQUIRE); } VibMsg q; vl.lock(); q=vib_last; vib_seen=__atomic_load_n(&vib_seq,__ATOMIC_ACQUIRE); vl.unlock(); u32 cnt=q.count>VIB_MAX_STEPS?VIB_MAX_STEPS:q.count; int len=5+(int)cnt*2; if(cap<len||!out)return 0; int b[5+VIB_MAX_STEPS*2]; b[0]=(int)q.op; b[1]=(int)q.duration; b[2]=q.amplitude; b[3]=q.effect; b[4]=(int)cnt; for(u32 i=0;i<cnt;i++){ b[5+i]=(int)q.durations[i]; b[5+cnt+i]=(int)q.amplitudes[i]; } ((void(*)(void*,void*,int,int,const int*))((void**)*env)[211])(env,out,0,len,b); return len; }
J long Java_moe_n4tsu_ash_Main_hold(void*,void*,unsigned char asleep){ return (long)(asleep?__atomic_exchange_n(&slept,(Held*)nullptr,__ATOMIC_ACQ_REL):hold()); }
J void Java_moe_n4tsu_ash_Main_shot(void**env,void*,long held,void*to,int w,int h){ Held*q=(Held*)held; size_t n=(size_t)w*(size_t)h*4; u32*o=(u32*)operator new(n); for(size_t i=0;i<n/4;i++)o[i]=0xff000000; paint(q,o,w,h); let_go(q); ((void(*)(void*,void*,int,int,const int*))((void**)*env)[211])(env,to,0,w*h,(const int*)o); operator delete(o); } // 211: SetIntArrayRegion
J void Java_moe_n4tsu_ash_Main_unseen(void*,void*,bool on){ unseen=on; }
// For a copy that the GPU makes (Copy.kt). Layer i of what is held: its memory, 0 for a plain colour, -1 if there is none, -2 if it cannot be shown; to: place, part, size of the memory, flags, colour, alpha
J long Java_moe_n4tsu_ash_Main_layer(void**env,void*,long held,int i,void*to){ Held*q=(Held*)held; if(i>=(int)q->n)return -1; DLayer&d=q->l[i]; AHBDesc a={}; Buf*b=d.flags&1?nullptr:buf_get(d.ino,0); if(d.dst[2]<=0||d.dst[3]<=0||(!(d.flags&1)&&!b))return -2; if(b)AHardwareBuffer_describe(b->b,&a);
  int v[13]; memcpy(v,d.dst,16); memcpy(v+4,d.crop,16); v[8]=(int)a.w; v[9]=(int)a.h; v[10]=(int)d.flags; v[11]=(int)d.color; memcpy(v+12,&d.alpha,4); ((void(*)(void*,void*,int,int,const int*))((void**)*env)[211])(env,to,0,13,v); return b?(long)b->b:0; }
// Lets go of it. 1: the panel still showed just that, so HarmonyOS has not drawn into its memory again
J unsigned char Java_moe_n4tsu_ash_Main_drop(void*,void*,long held){ Held*q=(Held*)held; Scr&z=S[front]; z.sl.lock(); bool same=z.now_n==q->n; for(u32 i=0;same&&i<q->n;i++)same=z.now_l[i].ino==q->l[i].ino; z.sl.unlock(); let_go(q); return same; }
J long Java_moe_n4tsu_ash_Main_shown(void*,void*){ return (long)S[front].count; } // how many pictures the screen in front has shown
J long Java_moe_n4tsu_ash_Main_frames(void*,void*){ return (long)frames; }
J long Java_moe_n4tsu_ash_Main_pulse(void*,void*){ return (long)__atomic_load_n(&pulse,__ATOMIC_RELAXED); }
static void leave(Scr&z){ z.visible=false; if(z.root){ Tx*t=ASurfaceTransaction_create(); ASurfaceTransaction_reparent(t,z.root,nullptr); ASurfaceTransaction_apply(t); ASurfaceTransaction_delete(t); for(int i=0;i<D_MAXL;i++){ if(z.sc[i])ASurfaceControl_release(z.sc[i]); z.sc[i]=nullptr; if(z.onsc[i])buf_drop(z.onsc[i],1,false); z.onsc[i]=0; z.shown[i]=false; z.over[i]=0; } ASurfaceControl_release(z.root); z.root=nullptr; } if(z.win){ ANativeWindow_release(z.win); z.win=nullptr; } }
// The size of a screen, before HarmonyOS starts: it stays as long as the app runs.
J void Java_moe_n4tsu_ash_Main_screen(void*,void*,int which,int w,int h,int hz,int dpi){ Scr&z=S[which==1]; z.sl.lock(); if(!z.W){ z.H=h; z.HZ=hz; z.DPI=dpi; __atomic_store_n(&z.W,w,__ATOMIC_RELEASE); } z.sl.unlock(); LOG("screen %d: %dx%d, %d dots an inch",which,z.W,z.H,z.DPI); }
J void Java_moe_n4tsu_ash_Main_surface(void*env,void*,int which,void*surface,int w,int h,int hz,int dpi,int panelW,int panelH,int rotation){
  Scr&z=S[which==1],&other=S[which!=1]; other.sl.lock(); leave(other); other.sl.unlock(); if(front!=(which==1)){ front=which==1; if(z.light>=0)lit(z.light); }
  z.sl.lock();
  Win*n=(surface&&w>0&&h>0&&panelW>0&&panelH>0)?ANativeWindow_fromSurface(env,surface):nullptr;
  if(n&&n==z.win&&z.root){
    ANativeWindow_release(n);
    z.viewport.fit(z.W,z.H,w,h,rotation); z.pace=hz; z.visible=true; refit(z);
    LOG("screen %d: refit %dx%d %d Hz, panel %dx%d rotation %d",which,w,h,hz,z.W,z.H,rotation);
    z.sl.unlock(); return;
  }
  leave(z);
  if(n){
    z.root=ASurfaceControl_createFromWindow(n,"msh"); if(z.root)for(auto&s:z.sc)s=ASurfaceControl_create(z.root,"msh layer");
    if(z.root)z.win=n; else ANativeWindow_release(n);
    if(!z.W){ z.W=panelW; z.H=panelH; z.HZ=hz; z.DPI=dpi; }
    z.viewport.fit(z.W,z.H,w,h,rotation); z.pace=hz; z.visible=z.root!=nullptr; if(z.root)again(z);
    LOG("screen %d: surface %dx%d %d Hz, panel %dx%d rotation %d",which,w,h,hz,z.W,z.H,rotation);
  }
  z.sl.unlock();
}
