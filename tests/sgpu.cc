// Host regression: c++ -std=c++17 -pthread -Idrivers -Iprotocol tests/sgpu.cc -ldl -o /tmp/sgpu-test && /tmp/sgpu-test
#include "display/composer.cc"
#include <assert.h>

extern "C" int HiLogPrint(int,int,unsigned,const char*,const char*,...){ return 0; }
static int returned;
static void*commit(void*){ int fence=42; assert(Commit(0,fence)==OK); assert(fence==-1); __atomic_store_n(&returned,1,__ATOMIC_RELEASE); return nullptr; }
static void send_event(int fd,u32 type,u64 seq){ DMsg m={}; m.type=type; m.seq=seq; assert(d_send(fd,m,D_HEAD,nullptr,0)); }
int main(){
  alarm(5);
  int pair[2]; assert(!socketpair(AF_UNIX,SOCK_SEQPACKET,0,pair));
  X.s=pair[0]; X.synchronous=true;
  hasfb=true; fb.w=16; fb.h=16; fb.fmt=12;
  pthread_t sender,receiver,caller;
  assert(!pthread_create(&sender,nullptr,show,nullptr));
  assert(!pthread_create(&receiver,nullptr,answers,nullptr));
  assert(!pthread_create(&caller,nullptr,commit,nullptr));
  DMsg m={}; assert(d_recv(pair[1],m,nullptr)); assert(m.type==D_SHOW && m.seq==1);
  assert(!__atomic_load_n(&returned,__ATOMIC_ACQUIRE));
  // Vsync takes M, so it must proceed while the caller waits for completion.
  send_event(pair[1],D_VSYNC,1);
  bool ticked=false;
  for(int i=0;i<1000&&!ticked;i++){ pthread_mutex_lock(&M); ticked=vseq!=0; pthread_mutex_unlock(&M); if(!ticked)usleep(1000); }
  assert(ticked);
  assert(!__atomic_load_n(&returned,__ATOMIC_ACQUIRE));
  send_event(pair[1],D_DONE,1);
  assert(!pthread_join(caller,nullptr));
  assert(__atomic_load_n(&returned,__ATOMIC_ACQUIRE));
  assert(seq_fd(3)==-1);
  // A failed send must wake a synchronous caller as well.
  __atomic_store_n(&returned,0,__ATOMIC_RELEASE);
  shutdown(pair[1],SHUT_RDWR);
  assert(!pthread_create(&caller,nullptr,commit,nullptr));
  assert(!pthread_join(caller,nullptr));
  assert(__atomic_load_n(&returned,__ATOMIC_ACQUIRE));
  puts("synchronous display completion passed");
}
