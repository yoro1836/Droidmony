// What Android's own driver sets on an Adreno 740, for the driver HarmonyOS draws with (Mesa's Turnip).
// Register b602 (TPL1_DBG_ECO_CNTL1) belongs to the whole GPU, not to one program. Its bit 18 says how compressed pictures are read, and Android's drivers for the 740 differ: some set it, some do not.
// If the two drivers disagree, a compressed picture is read the wrong way whenever the other one drew last: blocks go missing for single frames. The kernel does not let a program read the register,
// so this lets Android's driver draw one point and looks into the commands it wrote for that.
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES2/gl2.h>
#include <GLES2/gl2ext.h>
#include <jni.h>
#include "../drivers/gpu.h"
extern "C" JNIEXPORT jboolean JNICALL Java_moe_n4tsu_ash_Gpu_xclipse(JNIEnv*,jclass){ return gpu_driver()==GPU_XCLIPSE; }
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/uio.h>
#include <unistd.h>
typedef uint32_t u32; typedef uint64_t u64;
enum{ REG=0xb602,BIT=1u<<18,PART=1<<16 };
static u32 odd(u32 v){ return ~__builtin_popcount(v)&1; } // the check bit of a command's head
// The commands name a register in one of two ways: in a list of pairs of register and value, or in a head (type 4) with the first register and how many values follow
static void look(const u32*m,size_t n,int&with,int&without){ for(size_t i=0;i+1<n;i++){ u32 h=m[i],k=0; if(h==REG)k=1; else if(h>>28==4){ u32 c=h&0x7f,r=h>>8&0x3ffff; if(r<=REG&&REG<r+c&&(h>>7&1)==odd(c)&&(h>>27&1)==odd(r))k=1+REG-r; } if(k&&i+k<n&&!(m[i+k]>>24))++(m[i+k]&BIT?with:without); } }
// the memory the GPU and this process share. Read through the kernel: other threads may give a part of it back at any moment
static int written(){ FILE*f=fopen("/proc/self/maps","re"); if(!f)return -1; static u32 b[PART/4]; char l[512]; int with=0,without=0;
  while(fgets(l,sizeof l,f)){ u64 a,e; char p[8]; if(!strstr(l,"/dev/kgsl-3d0")||sscanf(l,"%lx-%lx %7s",&a,&e,p)!=3||p[0]!='r')continue; if(e-a>16<<20)continue; /* pictures, not commands */
    for(;a<e;a+=PART){ iovec to={b,PART},from={(void*)a,e-a<PART?e-a:(size_t)PART}; ssize_t r=process_vm_readv(getpid(),&to,1,&from,1,0); if(r>0)look(b,r/4,with,without); } }
  fclose(f); return with>without?1:without?0:-1; }
// 1: Android's driver sets the bit, 0: it does not, -1: another GPU, or not known. The display is the one Android's own drawing uses, so it is not closed
extern "C" JNIEXPORT jint JNICALL Java_moe_n4tsu_ash_Gpu_hint(JNIEnv*,jclass){ EGLDisplay d=eglGetDisplay(EGL_DEFAULT_DISPLAY); if(!eglInitialize(d,nullptr,nullptr))return -1;
  EGLConfig c; EGLint n=0; const EGLint want[]={EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_NONE},size[]={EGL_WIDTH,16,EGL_HEIGHT,16,EGL_NONE},two[]={EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE}; if(!eglChooseConfig(d,want,&c,1,&n)||!n)return -1;
  EGLSurface s=eglCreatePbufferSurface(d,c,size); EGLContext x=eglCreateContext(d,c,EGL_NO_CONTEXT,two); int r=-1;
  if(s&&x&&eglMakeCurrent(d,s,s,x)){ const char*g=(const char*)glGetString(GL_RENDERER); if(g&&strstr(g,"Adreno")&&strstr(g,"740")){ glClearColor(1,0,0,1); glClear(GL_COLOR_BUFFER_BIT); u32 p; glReadPixels(0,0,1,1,GL_RGBA,GL_UNSIGNED_BYTE,&p); r=written(); } eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT); }
  if(x)eglDestroyContext(d,x); if(s)eglDestroySurface(d,s); eglReleaseThread(); return r; }
// For the copies of HarmonyOS' pictures (Copy.kt): the memory `b` (AHardwareBuffer) becomes the external texture that is bound; 0: the driver does not take it
extern "C" JNIEXPORT jlong JNICALL Java_moe_n4tsu_ash_Copy_bind(JNIEnv*,jobject,jlong b){ static auto of=(PFNEGLGETNATIVECLIENTBUFFERANDROIDPROC)eglGetProcAddress("eglGetNativeClientBufferANDROID"); static auto make=(PFNEGLCREATEIMAGEKHRPROC)eglGetProcAddress("eglCreateImageKHR"); static auto bind=(PFNGLEGLIMAGETARGETTEXTURE2DOESPROC)eglGetProcAddress("glEGLImageTargetTexture2DOES"); if(!of||!make||!bind)return 0;
  EGLImageKHR i=make(eglGetCurrentDisplay(),EGL_NO_CONTEXT,EGL_NATIVE_BUFFER_ANDROID,of((AHardwareBuffer*)b),nullptr); if(i)bind(GL_TEXTURE_EXTERNAL_OES,i); return (jlong)i; }
extern "C" JNIEXPORT void JNICALL Java_moe_n4tsu_ash_Copy_free(JNIEnv*,jobject,jlong i){ static auto gone=(PFNEGLDESTROYIMAGEKHRPROC)eglGetProcAddress("eglDestroyImageKHR"); if(gone)gone(eglGetCurrentDisplay(),(EGLImageKHR)i); }
