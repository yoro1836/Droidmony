#pragma once
#include <fcntl.h>
#include <errno.h>
#include <stddef.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

// DRM_IOCTL_VERSION, shared by the Android probe and the guest. Other GPUs
// have render nodes too; RADV Xclipse specifically requires the amdgpu ABI.
struct GpuDrmVersion {
    int major, minor, patch;
    size_t name_len; char *name;
    size_t date_len; char *date;
    size_t desc_len; char *desc;
};
static bool gpu_xclipse(){
    int fd=open("/dev/dri/renderD128",O_RDWR|O_CLOEXEC);
    if(fd<0)return false;
    char name[16]={}; GpuDrmVersion v={}; v.name=name; v.name_len=sizeof name;
    int r=ioctl(fd,_IOWR('d',0,GpuDrmVersion),&v);
    close(fd);
    return !r&&v.name_len==6&&!memcmp(name,"amdgpu",6);
}

enum GpuDriver { GPU_ADRENO, GPU_MALI, GPU_XCLIPSE };
// An inaccessible legacy node is not evidence that it is absent. Keep the
// existing Mali fallback unless both old nodes are actually missing.
static bool gpu_missing(int e){ return e==ENOENT||e==ENODEV; }
static GpuDriver gpu_driver(){
    int k=open("/dev/kgsl-3d0",O_RDWR|O_CLOEXEC);
    if(k>=0){ close(k); return GPU_ADRENO; }
    int ke=errno;
    int m=open("/dev/mali0",O_RDWR|O_CLOEXEC);
    if(m>=0){ close(m); return GPU_MALI; }
    int me=errno;
    return gpu_missing(ke)&&gpu_missing(me)&&gpu_xclipse()?GPU_XCLIPSE:GPU_MALI;
}

// CSF implements version check 52; older kbase Job Manager kernels do not.
// Preserve the CSF default when the node itself cannot be opened.
static bool gpu_mali_jm(){
    int fd=open("/dev/mali0",O_RDWR|O_CLOEXEC);
    if(fd<0)return false;
    struct Version { unsigned short major,minor; } v={};
    bool jm=ioctl(fd,_IOWR(0x80,52,Version),&v)!=0;
    close(fd);
    return jm;
}
