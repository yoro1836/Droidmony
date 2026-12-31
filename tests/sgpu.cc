// Host regression: c++ -std=c++17 -pthread -Idrivers -Iprotocol tests/sgpu.cc -ldl -o /tmp/sgpu-test && /tmp/sgpu-test
#include "display/composer.cc"
#include <assert.h>

extern "C" int HiLogPrint(int,int,unsigned,const char*,const char*,...){ return 0; }
struct Call { u32 dev; int returned; bool release; };
static void*call(void*p){ Call&c=*(Call*)p; if(c.release){ Vec<u32> ids={}; Vec<int> fds={}; assert(GetDisplayReleaseFence(c.dev,ids,fds)==OK); } else { int fence=42; assert(Commit(c.dev,fence)==OK); assert(fence==-1); } __atomic_store_n(&c.returned,1,__ATOMIC_RELEASE); return nullptr; }
static bool returned(Call&c){ return __atomic_load_n(&c.returned,__ATOMIC_ACQUIRE); }
static void send_event(int fd,u32 type,u64 seq){ DMsg m={}; m.type=type; m.seq=seq; assert(d_send(fd,m,D_HEAD,nullptr,0)); }
static int ticks;
static void on_tick(u32,u64,void*){ __atomic_add_fetch(&ticks,1,__ATOMIC_RELEASE); }
int main(){
  alarm(8);
  int pair[2][2]; pthread_t sender[2],receiver[2],caller[2],release;
  Ctx*ctx[]={&X,&X1};
  for(int i=0;i<2;i++){
    assert(!socketpair(AF_UNIX,SOCK_SEQPACKET,0,pair[i]));
    ctx[i]->s=pair[i][0]; ctx[i]->synchronous=true;
    Disp&D=Ds[i]; D.id=i?OUTER:0; D.c=ctx[i]; D.started=true;
    D.hasfb=true; D.fb.w=16; D.fb.h=16; D.fb.fmt=12;
    assert(!pthread_create(&sender[i],nullptr,show,&D));
    assert(!pthread_create(&receiver[i],nullptr,answers,&D));
  }
  assert(RegDisplayVBlankCallback(0,on_tick,nullptr)==OK);
  assert(SetDisplayVsyncEnabled(0,true)==OK);
  Call calls[2]={{0,0,false},{OUTER,0,false}}, rel={0,0,true};
  for(int i=0;i<2;i++)assert(!pthread_create(&caller[i],nullptr,call,&calls[i]));
  for(int i=0;i<2;i++){ DMsg m={}; assert(d_recv(pair[i][1],m,nullptr)); assert(m.type==D_SHOW && m.seq==1); }
  assert(!returned(calls[0])&&!returned(calls[1]));
  assert(!pthread_create(&release,nullptr,call,&rel));
  send_event(pair[0][1],D_VSYNC,1);
  for(int i=0;i<1000&&!__atomic_load_n(&ticks,__ATOMIC_ACQUIRE);i++)usleep(1000);
  assert(__atomic_load_n(&ticks,__ATOMIC_ACQUIRE));
  // The same sequence on the other display cannot complete this display.
  send_event(pair[1][1],D_DONE,1);
  assert(!pthread_join(caller[1],nullptr));
  assert(returned(calls[1])&&!returned(calls[0])&&!returned(rel));
  assert(__atomic_load_n(&X.done,__ATOMIC_ACQUIRE)==0);
  send_event(pair[0][1],D_DONE,2); // a later acknowledgement also completes earlier frames
  assert(!pthread_join(caller[0],nullptr)); assert(!pthread_join(release,nullptr));
  assert(returned(calls[0])&&returned(rel));
  assert(seq_fd(X,3)==-1 && seq_fd(X1,2)==-1);
  // New outer presentation must unblock when its connection disappears.
  __atomic_store_n(&calls[1].returned,0,__ATOMIC_RELEASE);
  assert(!pthread_create(&caller[1],nullptr,call,&calls[1]));
  DMsg m={}; assert(d_recv(pair[1][1],m,nullptr)); assert(m.type==D_SHOW&&m.seq==2);
  assert(!returned(calls[1])); shutdown(pair[1][1],SHUT_RDWR);
  assert(!pthread_join(caller[1],nullptr)); assert(returned(calls[1]));
  // A send after disconnect must not hang either.
  __atomic_store_n(&calls[1].returned,0,__ATOMIC_RELEASE);
  assert(!pthread_create(&caller[1],nullptr,call,&calls[1]));
  assert(!pthread_join(caller[1],nullptr)); assert(returned(calls[1]));
  puts("independent synchronous display completion passed");
}
