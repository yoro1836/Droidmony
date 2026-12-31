// Run with sh tests/display.sh on an Android phone. No container required.
#include "display/composer.cc"
#include <assert.h>
#include <dirent.h>

extern "C" void*display_host(void*);
extern "C" int HiLogPrint(int,int,unsigned,const char*,const char*,...){ return 0; }

static bool plugged;
static void connected(u32 id,bool active,void*){ plugged=id==0 && active; }
static bool ready(int fd){
    pollfd p={fd,POLLIN,0};
    assert(fd>=0 && poll(&p,1,0)>=0 && !(p.revents&(POLLNVAL|POLLERR)));
    return p.revents&POLLIN;
}
static int fd_count(){
    DIR*d=opendir("/proc/self/fd");
    assert(d);
    int n=0;
    while(readdir(d))n++;
    closedir(d);
    return n;
}
static void storage(int fd,u32 n){
    assert(fd>=0 && lseek(fd,0,SEEK_END)>=n);
    auto*p=(u8*)mmap(nullptr,n,PROT_READ|PROT_WRITE,MAP_SHARED,fd,0);
    assert(p!=MAP_FAILED);
    p[0]=17; p[n-1]=22;
    assert(p[0]==17 && p[n-1]==22);
    munmap(p,n);
    close(fd);
}
int main(){
    alarm(20);
    int pair[2];
    assert(!socketpair(AF_UNIX,SOCK_SEQPACKET,0,pair));
    X.s=pair[0];
    pthread_t t;
    assert(!pthread_create(&t,nullptr,display_host,(void*)(long)pair[1]));
    // Exercise the Android fallback even on phones that have a DMA heap.
    DMsg blob={}; blob.type=D_PLAIN; blob.size=16384;
    storage(ask_alloc(blob),16384);
    for(u32 i=1;i<=300;i++)storage(plain_alloc(i*512),i*512);
    BufferHandle h={};
    h.width=1080; h.height=2340; h.stride=4352; h.size=h.stride*h.height;
    h.format=12; h.usage=0x540;
    h.fd=screen_alloc(h.width,h.height,h.format,h.usage,h.stride,h.size);
    assert(h.fd>=0);
    assert(RegHotPlugCallback(connected,nullptr)==OK && plugged);
    Disp&D=Ds[0];
    assert(D.SW==1080 && D.SH==2340 && D.HZ==60);
    assert(SetDisplayClientBuffer(0,h,-1)==OK);
    int fd=-1;
    assert(Commit(0,fd)==OK);
    if(X.synchronous){
        assert(fd==-1 && X.submits>0 && __atomic_load_n(&X.done,__ATOMIC_ACQUIRE)>=X.submits);
    } else {
        assert(fd>=0);
        pollfd first={fd,POLLIN,0};
        assert(poll(&first,1,2000)==1 && ready(fd));
        close(fd);
    }
    screen_free(h.fd,h.format,h.usage);
    close(h.fd);
    printf("Buffers, display registration and frame acknowledgement passed (%s)\n",X.synchronous?"SYNCHRONOUS":X.mali.fd>=0?"KBASE":X.use_source?"SYNCSOURCE":"TIMELINE");
    if(X.synchronous)return 0;
    // Commit and multiple layers may request the same sequence. Completion
    // can skip ahead and a caller can close its copy before presentation.
    int before=fd_count();
    for(u64 i=2;i<3002;i+=3){
        pthread_mutex_lock(&D.M);
        int a=hand(D,i), b=hand(D,i), c=hand(D,i+1), d=hand(D,i+2);
        pthread_mutex_unlock(&D.M);
        assert(!ready(a) && !ready(b) && !ready(c) && !ready(d));
        close(a);
        seq_done(X,i+1);
        assert(ready(b) && ready(c) && !ready(d));
        seq_done(X,i);
        assert(seq_fd(X,i)==-1 && !ready(d));
        seq_done(X,i+2);
        assert(ready(d));
        close(b); close(c); close(d);
    }
    assert(fd_count()<=before);
    puts("3000 fence sequences passed");
}
