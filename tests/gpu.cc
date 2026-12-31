#include <cassert>
#include <cstdarg>
#include <cstring>
#include "../drivers/gpu.h"

static int kgsl, mali, render, ioerror, jmerror, closes, probes, jmprobes;
static const char *driver;
extern "C" int __wrap_open(const char *p,int,...) {
    int e;
    if(!strcmp(p,"/dev/kgsl-3d0")) e=kgsl;
    else if(!strcmp(p,"/dev/mali0")) e=mali;
    else { assert(!strcmp(p,"/dev/dri/renderD128")); ++probes; e=render; }
    if(e){ errno=e; return -1; }
    return 42;
}
extern "C" int __wrap_close(int fd){ assert(fd==42); ++closes; return 0; }
extern "C" int __wrap_ioctl(int fd,unsigned long req,...) {
    assert(fd==42);
    if(req==_IOWR(0x80,52,unsigned int)){ ++jmprobes; if(jmerror){ errno=jmerror; return -1; } return 0; }
    assert(req==_IOWR('d',0,GpuDrmVersion));
    va_list ap; va_start(ap,req); auto *v=va_arg(ap,GpuDrmVersion*); va_end(ap);
    if(ioerror){ errno=ioerror; return -1; }
    size_t n=strlen(driver); memcpy(v->name,driver,n<v->name_len?n:v->name_len); v->name_len=n; return 0;
}
static void setup(int k,int m,int r,const char*d="amdgpu",int i=0){ kgsl=k; mali=m; render=r; driver=d; ioerror=i; jmerror=0; probes=jmprobes=closes=0; }
int main(){
    setup(0,0,0); assert(gpu_driver()==GPU_ADRENO && !probes && closes==1);
    setup(ENOENT,0,0); assert(gpu_driver()==GPU_MALI && !probes && closes==1);
    setup(ENOENT,ENODEV,0); assert(gpu_driver()==GPU_XCLIPSE && probes==1 && closes==1);
    setup(ENOENT,ENOENT,0,"panfrost"); assert(gpu_driver()==GPU_MALI && probes==1);
    setup(ENOENT,ENOENT,0,"amdgpu-extra"); assert(gpu_driver()==GPU_MALI);
    setup(ENOENT,ENOENT,ENOENT); assert(gpu_driver()==GPU_MALI);
    setup(ENOENT,ENOENT,0,"amdgpu",EIO); assert(gpu_driver()==GPU_MALI && closes==1);
    setup(EACCES,ENOENT,0); assert(gpu_driver()==GPU_MALI && !probes);
    setup(ENOENT,EACCES,0); assert(gpu_driver()==GPU_MALI && !probes);
    setup(ENOENT,0,0); assert(!gpu_mali_jm() && jmprobes==1 && closes==1);
    setup(ENOENT,0,0); jmerror=ENOTTY; assert(gpu_mali_jm() && jmprobes==1 && closes==1);
    setup(ENOENT,EACCES,0); assert(!gpu_mali_jm() && !jmprobes && !closes);
}
