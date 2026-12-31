// msh_notes: hands HarmonyOS' notifications to Droidmony, which shows them as Android's (app: Notes.kt). A service of init.msh.cfg, because only those have the permission to read them.
// Each notification is a file in /dev/msh/notes, named after its key: lines "name=value" (shared: Note.kt). It goes when the notification goes. NAME.icon: a picture of its own, width, height, RGBA.
// NAME.picture: the large one some have.
// In /dev/msh/notes/do the app asks for something: "open-NAME", what a tap does in HarmonyOS, "drop-NAME", swiped away, and "but0-NAME", its first button.
#include <dirent.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/inotify.h>
#include <sys/stat.h>
#include <unistd.h>
#define DIR_ "/dev/msh/notes"
#define NS "_ZN4OHOS12Notification"
#define NC "_ZNK4OHOS12Notification"
#define STRING "NSt3__h12basic_stringIcNS2_11char_traitsIcEENS2_9allocatorIcEEEE"
typedef unsigned long u64;
static void*ans; static void(*weak)(void*),(*unref)(const void*,const void*);

// What HarmonyOS' C++ hands out: a string, a shared_ptr, an sptr. They have destructors, so that functions return them through x8, as HarmonyOS' own do.
struct Str { union { struct { u64 cap,len; char*p; } l; struct { unsigned char n; char s[23]; } s; }; Str(){ memset((void*)this,0,sizeof *this); } ~Str(){ if(s.n&1)free(l.p); } const char*c()const{ return s.n&1?l.p:s.s; } size_t size()const{ return s.n&1?l.len:s.n/2; } };
struct Shared { void*p=nullptr,*c=nullptr; Shared(){} ~Shared(){ drop(); } Shared(const Shared&)=delete; void take(Shared&o){ void*a=o.p,*b=o.c; o.p=p; o.c=c; p=a; c=b; }
  void drop(){ if(c&&__atomic_fetch_add((long*)c+1,-1l,__ATOMIC_ACQ_REL)==0){ (*(void(***)(void*))c)[2](c); if(weak)weak(c); } p=c=nullptr; } };
/// A list, with everything in it.
template<class T> struct List { T*b=nullptr,*e=nullptr,*c=nullptr; List(){} ~List(){ for(T*i=b;i<e;i++)i->~T(); free(b); } List(const List&)=delete; };
struct Ref { void*p=nullptr; Ref(){} ~Ref(){ if(p&&unref)unref((char*)p+(*(long**)p)[-3],this); } Ref(const Ref&)=delete; };
static_assert(sizeof(Str)==24&&sizeof(Shared)==16&&sizeof(Ref)==8);

template<class F> static F find(const char*n,void*l=nullptr){ void*f=dlsym(l?l:ans,n); if(!f)printf("msh_notes: no %s\n",n); return (F)f; }
static void*lib(const char*n){ char p[120]; void*l=dlopen(n,RTLD_NOW); if(!l){ snprintf(p,sizeof p,"/system/lib64/platformsdk/%s",n); l=dlopen(p,RTLD_NOW); } if(!l)printf("msh_notes: %s\n",dlerror()); return l; }

typedef Str(*Text)(const void*); typedef Shared(*Part)(const void*); typedef int(*Number)(const void*); typedef long(*Long)(const void*); typedef bool(*Is)(const void*);
static Text key,bundle,title,text,more,longer; static Part content,inner,wants,big,large,form,values,agent,input; static Text owner,maker,named,label; static List<Str>(*lines)(const void*); static List<Shared>(*buttons)(const void*); static int(*number)(const void*,const Str*,int),(*sort)(const Shared*); static Ref(*request)(const void*); static Number kind,slot; static Long when_; static unsigned(*most)(const void*),(*value)(const void*); static Is fixed,running,once,dismiss;
static int(*subscribe)(const void*),(*listed)(void*),(*removed)(const Str*,int);

struct Kept { u64 id=0,age=0; Str key; Shared want,button[3]; bool dismiss=false; }; static Kept all[256]; static u64 age; static pthread_mutex_t M=PTHREAD_MUTEX_INITIALIZER;
static void set(Str&s,const char*c){ size_t n=strlen(c); s.~Str(); memset((void*)&s,0,sizeof s); if(n<=22){ s.s.n=(unsigned char)(n*2); memcpy(s.s.s,c,n+1); } else { s.l.cap=((n+16)&~15ul)|1; s.l.len=n; s.l.p=(char*)malloc((n+16)&~15ul); memcpy(s.l.p,c,n+1); } }
static u64 name(const char*k){ u64 h=0xcbf29ce484222325ul; for(;*k;k++)h=(h^(unsigned char)*k)*0x100000001b3ul; return h?h:1; }
static Kept*kept(u64 id){ for(Kept&k:all)if(k.id==id)return &k; return nullptr; }

/// One line for each value: line ends and backslashes in it are written as \n and \\ .
static void line(FILE*f,const char*k,const Str&v){ if(!v.size())return; fprintf(f,"%s=",k); const char*c=v.c(); for(size_t i=0,n=v.size()<8000?v.size():8000;i<n;i++){ if(c[i]=='\n')fputs("\\n",f); else if(c[i]=='\\')fputs("\\\\",f); else if((unsigned char)c[i]>=32)fputc(c[i],f); } fputc('\n',f); }
/// A PixelMap of 4 bytes a point, up to `most` points wide and high.
static bool picture(u64 id,void*m,const char*as,int most){ static void*l=lib("libimage_native.z.so"); static auto w=find<Number>("_ZN4OHOS5Media8PixelMap8GetWidthEv",l),h=find<Number>("_ZN4OHOS5Media8PixelMap9GetHeightEv",l),b=find<Number>("_ZN4OHOS5Media8PixelMap11GetRowBytesEv",l),format=find<Number>("_ZN4OHOS5Media8PixelMap14GetPixelFormatEv",l); static auto at=find<const char*(*)(void*)>("_ZN4OHOS5Media8PixelMap9GetPixelsEv",l);
  if(!l||!w||!h||!b||!at||!format)return false; int x=w(m),y=h(m),z=b(m),k=format(m); const char*p=at(m); if(!p||x<1||y<1||x>most||y>most||z<x*4||(k!=3&&k!=4))return false; // 3: RGBA, 4: BGRA
  char n[80],t[84]; snprintf(n,sizeof n,DIR_"/%016lx.%s",id,as); snprintf(t,sizeof t,"%s.new",n); FILE*f=fopen(t,"w"); if(!f)return false; int d[3]={x,y,k}; bool ok=fwrite(d,sizeof d,1,f)==1; for(int i=0;i<y&&ok;i++)ok=fwrite(p+(long)i*z,(size_t)x*4,1,f)==1; if(fclose(f))ok=false; if(ok&&!rename(t,n))return true; unlink(t); return false; }

enum { LONG=3, MEDIA=4, LINES=5, PICTURE=6, ABILITY=1, ABILITIES=2 };
static void show(const void*n){ if(!n)return; Ref r=request(n); if(!r.p)return; Shared c=content(r.p); if(!c.p)return; Shared b=inner(c.p); if(!b.p)return; const int k=kind(c.p); if(k==MEDIA)return; // what plays; Android shows that by itself
  Str id=key(n),of=bundle(n),t=title(b.p),x=text(b.p),m=more(b.p); if(!id.size()||(!t.size()&&!x.size()))return; const u64 h=name(id.c()); Shared want=wants(r.p),icon=big(r.p); const bool gone=dismiss(r.p); if(!of.size()){ Str o=owner(r.p); if(!o.size()){ Str m=maker(r.p); set(of,m.c()); } else set(of,o.c()); }
  List<Shared> press=buttons(r.p); Shared does[3]; Str says[3]; int count=0; for(Shared*i=press.b;i<press.e&&count<3;i++){ if(!i->p)continue; Shared in=input(i->p); if(in.p)continue; /* wants something typed */ Shared w=agent(i->p); Str s=label(i->p); if(!w.p||!s.size())continue; does[count].take(w); set(says[count++],s.c()); }
  pthread_mutex_lock(&M); Kept*e=kept(h); if(!e){ e=all; for(Kept&o:all)if(!o.id){ e=&o; break; } else if(o.age<e->age)e=&o; } e->id=h; e->age=++age; e->dismiss=gone; set(e->key,id.c()); e->want.take(want); int kinds[3]={}; for(int i=0;i<3;i++){ if(does[i].p)kinds[i]=sort(&does[i]); e->button[i].take(does[i]); } pthread_mutex_unlock(&M);
  const bool pic=icon.p&&picture(h,icon.p,"icon",512); bool art=false; if(k==PICTURE){ Shared a=large(b.p); art=a.p&&picture(h,a.p,"picture",2048); } char p[80],q[84]; snprintf(p,sizeof p,DIR_"/%016lx",h); snprintf(q,sizeof q,"%s.new",p); FILE*f=fopen(q,"w"); if(!f){ printf("msh_notes: %s: %s\n",q,strerror(errno)); return; }
  line(f,"app",of); line(f,"title",t); line(f,"text",x); line(f,"more",m); { Str s=named(r.p); line(f,"name",s); } if(k==LONG){ Str l=longer(b.p); line(f,"long",l); } if(k==LINES){ List<Str> l=lines(b.p); for(Str*i=l.b;i<l.e;i++)line(f,"line",*i); }
  for(int i=0;i<count;i++)line(f,kinds[i]==ABILITY||kinds[i]==ABILITIES?"goes":"does",says[i]);
  fprintf(f,"slot=%d\nkind=%d\nwhen=%ld\nfixed=%d\nonce=%d\nicon=%d\npicture=%d\n",slot(r.p),k,when_(n),fixed(n)||running(r.p),once(r.p),pic,art); unsigned a=most(r.p),v=value(r.p); if(!a){ Shared m=form(r.p); if(m.p){ Shared w=values(m.p); Str at,of; set(at,"progressValue"); set(of,"progressMaxValue"); if(w.p){ const int g=number(w.p,&at,-1),z=number(w.p,&of,100); if(g>=0&&z>0){ a=(unsigned)z; v=(unsigned)g; } } } } if(a)fprintf(f,"most=%u\nvalue=%u\n",a,v); if(fclose(f)||rename(q,p))unlink(q); }
static const char*const extra[]={"icon","picture"};
static void hide(const void*n){ if(!n)return; Str id=key(n); const u64 h=name(id.c()); char p[80]; snprintf(p,sizeof p,DIR_"/%016lx",h); unlink(p); for(const char*s:extra){ snprintf(p,sizeof p,DIR_"/%016lx.%s",h,s); unlink(p); } pthread_mutex_lock(&M); if(Kept*e=kept(h)){ e->id=e->age=0; e->want.drop(); for(Shared&s:e->button)s.drop(); } pthread_mutex_unlock(&M); }

// The subscriber: HarmonyOS' own object with its own table of functions, in which those are ours that say that a notification has come or gone. Their places are the same in 7.0.0.107 and 7.0.0.130; OPEN: which ones HarmonyOS leaves to its subscribers.
enum { CANCELED=2, CONSUMED=4, DIED=7, SLOTS=22, OPEN=0x703fc }; static bool again; static void*table[2+SLOTS]; alignas(16) static char me[1024];
static void nothing(){}
static void canceled(void*,const Shared*n,const void*,int){ hide(n->p); }
static void consumed(void*,const Shared*n,const void*){ show(n->p); }
static void died(void*){ __atomic_store_n(&again,true,__ATOMIC_RELEASE); }
static bool ready(){ if(!(ans=lib("libans_innerkits.z.so")))return false; void*l=dlopen("libc++.so",RTLD_NOW); weak=find<void(*)(void*)>("_ZNSt3__h19__shared_weak_count14__release_weakEv",l); unref=find<void(*)(const void*,const void*)>("_ZN4OHOS7RefBase12DecStrongRefEPKv");
  key=find<Text>(NC "12Notification6GetKeyEv"); bundle=find<Text>(NC "12Notification13GetBundleNameEv"); when_=find<Long>(NC "12Notification11GetPostTimeEv"); fixed=find<Is>(NC "12Notification13IsUnremovableEv"); request=find<Ref(*)(const void*)>(NC "12Notification27GetNotificationRequestPointEv");
  content=find<Part>(NC "19NotificationRequest10GetContentEv"); wants=find<Part>(NC "19NotificationRequest12GetWantAgentEv"); big=find<Part>(NC "19NotificationRequest10GetBigIconEv"); slot=find<Number>(NC "19NotificationRequest11GetSlotTypeEv"); once=find<Is>(NC "19NotificationRequest14IsAlertOneTimeEv"); running=find<Is>(NC "19NotificationRequest12IsInProgressEv"); dismiss=find<Is>(NC "19NotificationRequest14IsTapDismissedEv");
  most=find<unsigned(*)(const void*)>(NC "19NotificationRequest14GetProgressMaxEv"); value=find<unsigned(*)(const void*)>(NC "19NotificationRequest16GetProgressValueEv"); kind=find<Number>(NC "19NotificationContent14GetContentTypeEv"); inner=find<Part>(NC "19NotificationContent22GetNotificationContentEv");
  title=find<Text>(NC "24NotificationBasicContent8GetTitleEv"); text=find<Text>(NC "24NotificationBasicContent7GetTextEv"); more=find<Text>(NC "24NotificationBasicContent17GetAdditionalTextEv"); longer=find<Text>(NC "27NotificationLongTextContent11GetLongTextEv");
  large=find<Part>(NC "26NotificationPictureContent13GetBigPictureEv"); lines=find<List<Str>(*)(const void*)>(NC "28NotificationMultiLineContent11GetAllLinesEv"); form=find<Part>(NC "19NotificationRequest11GetTemplateEv"); values=find<Part>(NC "20NotificationTemplate15GetTemplateDataEv");
  owner=find<Text>(NC "19NotificationRequest18GetOwnerBundleNameEv"); maker=find<Text>(NC "19NotificationRequest20GetCreatorBundleNameEv"); named=find<Text>(NC "19NotificationRequest10GetAppNameEv"); buttons=find<List<Shared>(*)(const void*)>(NC "19NotificationRequest16GetActionButtonsEv"); label=find<Text>(NC "24NotificationActionButton8GetTitleEv"); agent=find<Part>(NC "24NotificationActionButton12GetWantAgentEv"); input=find<Part>(NC "24NotificationActionButton12GetUserInputEv");
  void*w=lib("libwant.z.so"),*g=lib("libwantagent_innerkits.z.so"); if(!w||!g)return false; number=find<int(*)(const void*,const Str*,int)>("_ZNK4OHOS5AAFwk10WantParams11GetIntParamERK" STRING "i",w); sort=find<int(*)(const Shared*)>("_ZN4OHOS14AbilityRuntime9WantAgent15WantAgentHelper7GetTypeENSt3__h10shared_ptrINS1_9WantAgentEEE",g);
  subscribe=find<int(*)(const void*)>(NS "18NotificationHelper21SubscribeNotificationERKNS0_22NotificationSubscriberE"); removed=find<int(*)(const Str*,int)>(NS "18NotificationHelper18RemoveNotificationERK" STRING "i"); listed=find<int(*)(void*)>(NS "18NotificationHelper25GetAllActiveNotificationsERNSt3__h6vectorINS_4sptrINS0_12NotificationEEENS2_9allocatorIS6_EEEE");
  auto make=find<void(*)(void*)>(NS "22NotificationSubscriberC2Ev"); void*pure=dlsym(l,"__cxa_pure_virtual"); void*const*theirs=find<void*const*>("_ZTVN4OHOS12Notification22NotificationSubscriberE");
  if(!weak||!unref||!key||!bundle||!when_||!fixed||!request||!content||!wants||!big||!slot||!once||!running||!dismiss||!most||!value||!kind||!inner||!title||!text||!more||!longer||!large||!lines||!form||!values||!owner||!maker||!named||!buttons||!label||!agent||!input||!number||!sort||!subscribe||!removed||!listed||!make||!theirs)return false;
  void**f=table+2; memcpy(table,theirs,sizeof table); unsigned open=0; for(int k=0;k<SLOTS;k++)if(f[k]==pure){ open|=1u<<k; f[k]=(void*)nothing; } if(open!=OPEN){ printf("msh_notes: another HarmonyOS, its subscriber looks different: %x\n",open); return false; }
  make(me); f[CANCELED]=(void*)canceled; f[CONSUMED]=(void*)consumed; f[DIED]=(void*)died; *(void**)me=f; return true; }

static void empty(){ mkdir(DIR_,0700); mkdir(DIR_"/do",0700); const char*const both[]={DIR_,DIR_"/do"}; for(const char*d:both)if(DIR*o=opendir(d)){ while(dirent*e=readdir(o))if(e->d_name[0]!='.'&&strcmp(e->d_name,"do")){ char p[340]; snprintf(p,sizeof p,"%s/%s",d,e->d_name); unlink(p); } closedir(o); } }
static int join(){ int e=subscribe(me); if(e)return e; List<Ref> v; if(!listed(&v))for(Ref*r=v.b;r<v.e;r++)show(r->p); return 0; }
static void*keep(void*){ for(int e=0,had=0;;sleep(1)){ if(!__atomic_exchange_n(&again,false,__ATOMIC_ACQ_REL))continue; if((e=join())){ if(e!=had)printf("msh_notes: not yet: %d\n",e); __atomic_store_n(&again,true,__ATOMIC_RELEASE); } else printf("msh_notes: at work\n"); had=e; } }

typedef int(*Trigger)(Shared*,const Shared*,const void*,Ref*,Ref*);
static void act(const char*n){ const bool open=!strncmp(n,"open-",5); const int but=!strncmp(n,"but",3)&&n[3]>='0'&&n[3]<'3'&&n[4]=='-'?n[3]-'0':-1; if(!open&&but<0&&strncmp(n,"drop-",5))return; const u64 id=strtoul(n+5,nullptr,16); Shared want; Str k; bool gone=true;
  pthread_mutex_lock(&M); Kept*e=kept(id); if(e){ set(k,e->key.c()); if(open||but>=0){ gone=open&&e->dismiss; const Shared&w=open?e->want:e->button[but]; if(w.c)__atomic_fetch_add((long*)w.c+1,1l,__ATOMIC_RELAXED); want.p=w.p; want.c=w.c; } } pthread_mutex_unlock(&M); if(!e)return;
  if(want.p){ static void*l=lib("libwantagent_innerkits.z.so"); static auto go=find<Trigger>("_ZN4OHOS14AbilityRuntime9WantAgent15WantAgentHelper16TriggerWantAgentENSt3__h10shared_ptrINS1_9WantAgentEEERKNS4_INS1_17CompletedCallbackEEERKNS1_11TriggerInfoERNS_4sptrINS1_19CompletedDispatcherEEENSE_INS_13IRemoteObjectEEE",l); static auto make=find<void(*)(void*)>("_ZN4OHOS14AbilityRuntime9WantAgent11TriggerInfoC1Ev",l);
    if(l&&go&&make){ alignas(16) static char info[1024]; static bool made=(make(info),true); (void)made; Shared none; Ref a,b; int r=go(&want,&none,info,&a,&b); if(r)printf("msh_notes: a tap: %d\n",r); } }
  if(gone)removed(&k,open?1:2); }
int main(){ freopen("/dev/kmsg","w",stdout); setvbuf(stdout,nullptr,_IOLBF,0); umask(077); empty(); if(!ready())for(;;)pause();
  int in=inotify_init1(IN_CLOEXEC); inotify_add_watch(in,DIR_"/do",IN_CREATE|IN_MOVED_TO); again=true; pthread_t t; pthread_create(&t,nullptr,keep,nullptr);
  for(;;){ alignas(8) char b[4096]; long n=read(in,b,sizeof b); if(n<=0){ sleep(1); continue; } for(char*p=b;p<b+n;){ auto*e=(inotify_event*)p; if(e->len){ char f[340]; snprintf(f,sizeof f,DIR_"/do/%s",e->name); act(e->name); unlink(f); } p+=sizeof *e+e->len; } } }
