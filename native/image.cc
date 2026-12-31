// Takes the files out of an image of a file system, as HarmonyOS' firmware has them: EROFS (lz4, blocks of 4 KB) and ext4 (extents). For Droidmony (Firmware.kt); with a main() for the computer.
// Every number comes out of a file the user brought: each is checked against the size of the image before it is used, and names can not lead out of the target folder.
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>
#include <atomic>
typedef uint8_t u8; typedef uint16_t u16; typedef uint32_t u32; typedef uint64_t u64;
struct Image;
struct Node{ u64 size; u32 mode; u32 links; u64 a,b; /* where its data is: by kind of file system */ u8 layout; };
struct Image{ int fd; u64 n; bool ext; u32 bs; u64 meta; u32 per,isz,dsz,first; bool wide;
  u8*win[2]; u64 win_at[2]; u32 win_len[2]; int next; /* the pieces of it held now, see ip() */ };
struct Job{ Image im; const char*skip; bool (*tell)(void*,u64 bytes,const char*name); void*arg; char err[200]; u64 bytes; u64 files; int rootlen;
  struct Seen{ u64 nid; char*path; }*seen; int nseen,cseen; };
#define BAD(...) do{ if(!j.err[0])snprintf(j.err,sizeof j.err,__VA_ARGS__); return false; }while(0)
// An image lies in the container as a file, and some are many gigabytes: held whole (mapped), its pages counted
// against the app, and on a phone that has just enough memory Android ended it while it unpacked one. Only two small
// windows are read at a time, with pread; a walk of the tree alternates between its tables and its files, so there are two.
static const u32 WINSZ=1u<<16;
/** `len` bytes of the image at `at`, in one of the windows; null when they cannot be read. */
static const u8* ip(Image&i,u64 at,u32 len){ if(at>i.n||i.n-at<len||len>WINSZ){ errno=EIO; return nullptr; }
  for(int s=0;s<2;s++)if(i.win[s]&&at>=i.win_at[s]&&at+len<=i.win_at[s]+(u64)i.win_len[s])return i.win[s]+(at-i.win_at[s]);
  int s=i.next; i.next^=1; if(!i.win[s]&&!(i.win[s]=(u8*)malloc(WINSZ)))return nullptr;
  u64 base=at&~(u64)(WINSZ-1); if(at-base+len>WINSZ)base=at;
  u32 want=(u32)(i.n-base<WINSZ?i.n-base:WINSZ),got=0;
  while(got<want){ ssize_t k=pread(i.fd,i.win[s]+got,want-got,(off_t)(base+got)); if(k<0){ if(errno==EINTR)continue; got=0; break; } if(!k){ errno=EIO; break; } got+=(u32)k; }
  i.win_at[s]=got?base:0; i.win_len[s]=got; if(at+len>i.win_at[s]+(u64)got){ if(!errno)errno=EIO; return nullptr; } return i.win[s]+(at-base); }
template<class T> static bool get(Image&i,u64 at,T&v){ if(at>i.n||i.n-at<sizeof v)return false; const u8*p=ip(i,at,sizeof v); if(!p)return false; memcpy(&v,p,sizeof v); return true; }

// ---- lz4: one block, exactly n bytes come out ----
static bool lz4(const u8*s,const u8*se,u8*o,u32 n){ u8*w=o,*we=o+n;
  while(s<se){ u8 t=*s++; u32 l=t>>4; if(l==15){ u8 c; do{ if(s>=se)return false; c=*s++; l+=c; if(l>1u<<28)return false; }while(c==255); }
    if(l>(u32)(se-s))return false; if(l>=(u32)(we-w)){ memcpy(w,s,we-w); return true; } memcpy(w,s,l); w+=l; s+=l;
    if(se-s<2)return false; u32 f=s[0]|s[1]<<8; s+=2; if(!f||f>(u32)(w-o))return false; u32 m=t&15; if(m==15){ u8 c; do{ if(s>=se)return false; c=*s++; m+=c; if(m>1u<<28)return false; }while(c==255); } m+=4;
    if(m>(u32)(we-w))m=we-w; const u8*r=w-f; if(f>=16&&(u32)(we-w)>=m+16){ u8*e=w+m; do{ memcpy(w,r,16); w+=16; r+=16; }while(w<e); w=e; } else while(m--)*w++=*r++; if(w==we)return true; } return w==we; }

// ---- EROFS ----
static bool e_node(Image&i,u64 nid,Node&o){ u64 at=i.meta+nid*32; if(nid>i.n/32)return false; u16 f,x,m; if(!get(i,at,f)||!get(i,at+2,x)||!get(i,at+4,m))return false; o.mode=m; o.layout=f>>1&7; u32 raw,v; u64 hd=f&1?64:32; if(f&1){ if(!get(i,at+8,o.size)||!get(i,at+16,raw)||!get(i,at+44,v))return false; o.links=v; } else { u16 l; if(!get(i,at+8,v)||!get(i,at+6,l)||!get(i,at+16,raw))return false; o.size=v; o.links=l; }
  o.a=raw; o.b=at+hd+(x?12+4*(u64)(x-1):0); return true; }
struct Out{ int fd; u8*buf; u64 cap,len; }; // into a file, or into memory
static bool put(Out&o,const u8*p,u64 n){ if(o.fd<0){ if(o.cap-o.len<n)return false; memcpy(o.buf+o.len,p,n); o.len+=n; return true; } while(n){ ssize_t k=write(o.fd,p,n>1<<20?1<<20:n); if(k<0){ if(errno==EINTR)continue; return false; } p+=k; n-=k; o.len+=k; } return true; }
/** `len` bytes of the image at `at` to the output, in pieces no larger than a window. */
static bool put_image(Out&o,Image&i,u64 at,u64 len){ if(at>i.n||i.n-at<len){ errno=EIO; return false; } while(len){ u64 rest=(u64)WINSZ-(at&(WINSZ-1)); u32 n=(u32)(len<rest?len:rest); const u8*p=ip(i,at,n); if(!p)return false; if(!put(o,p,n))return false; at+=n; len-=n; } return true; }
static bool e_packed(Job&j,const Node&n,Out&o){ Image&i=j.im; u64 h=(n.b+7)&~7ull; u16 adv; u8 alg,cl; if(!get(i,h+4,adv)||!get(i,h+6,alg)||!get(i,h+7,cl)||alg||cl&7||adv&~1u)BAD("a kind of compression that is not known here (%x %x %x)",adv,alg,cl);
  u64 total=(n.size+4095)>>12; bool full=n.layout==1; u64 base=full?h+16:h+8; u64 c4=0,c2=0; if(!full){ c4=(32-base%32)/4; if(c4==8)c4=0; if(c4>total)c4=total; if(adv&1)c2=(total-c4)&~15ull; }
  static thread_local u8 out[1<<20]; bool have=false,plain=false; u64 start=0; u32 blk=0;
  auto flush=[&](u64 end)->bool{ if(!have)return true; if(end>n.size)end=n.size; if(end<=start)return true; u64 len=end-start; if(len>sizeof out)BAD("a piece of %llu bytes",(unsigned long long)len); u64 at=(u64)blk<<12; if(at>i.n||i.n-at<4096)BAD("a block outside of the image");
    const u8*s=ip(i,at,4096),*se=s?s+4096:nullptr; if(!s)BAD("a block outside of the image"); if(plain){ if(len>4096)BAD("a plain piece of %llu bytes",(unsigned long long)len); return put(o,s,len)||(snprintf(j.err,sizeof j.err,"%s",strerror(errno)),false); }
    while(s<se&&!*s)s++; if(!lz4(s,se,out,len))BAD("a damaged piece"); return put(o,out,len)||(snprintf(j.err,sizeof j.err,"%s",strerror(errno)),false); };
  for(u64 k=0;k<total;k++){ u32 type,ofs,b=0; if(full){ u64 p=base+k*8; u16 a,c; if(!get(i,p,a)||!get(i,p+2,c)||!get(i,p+4,b))BAD("cut off"); type=a&3; ofs=c; }
    else { u64 p=base,l=k; u32 sh=2; if(l>=c4){ p+=c4*4; l-=c4; if(l<c2)sh=1; else { p+=c2*2; l-=c2; } } p+=l<<sh; u32 cnt=sh==2?2:16,bits=sh==2?16:14; u64 pack=p&~(u64)((cnt<<sh)-1); int at=(p-pack)>>sh; if(pack>i.n||i.n-pack<(cnt<<sh))BAD("cut off");
      const u8*idx=ip(i,pack,cnt<<sh); if(!idx)BAD("cut off");
      auto one=[&](int q,u32&t){ u32 pos=bits*q,v=0; u32 left=(cnt<<sh)-pos/8; memcpy(&v,idx+pos/8,left<4?left:4); v>>=pos&7; t=v>>12&3; return v&4095; };
      ofs=one(at,type); if(type!=2){ memcpy(&b,idx+(cnt<<sh)-4,4); u32 nb=1; int q=at; while(q>0){ --q; u32 t,lo=one(q,t); if(t==2)q-=lo; if(q>=0)++nb; } b+=nb; } }
    if(type==2)continue; if(type==3||ofs>=4096)BAD("a kind of piece that is not known here"); u64 at=(k<<12)+ofs; if(!have&&at)BAD("the start is missing"); if(!flush(at))return false; have=true; start=at; blk=b; plain=type==0; }
  if(n.size&&!have)BAD("no pieces"); return flush(n.size); }
static bool e_data(Job&j,const Node&n,Out&o){ Image&i=j.im; if(n.layout==1||n.layout==3)return e_packed(j,n,o); if(n.layout!=0&&n.layout!=2)BAD("a layout that is not known here (%d)",n.layout); u64 tail=n.layout==2?n.size&4095:0,main=n.size-tail,at=n.a<<12;
  if(main&&(at>i.n||i.n-at<main)||tail&&(n.b>i.n||i.n-n.b<tail))BAD("data outside of the image"); return (!main||put_image(o,i,at,main))&&(!tail||put_image(o,i,n.b,tail))||(snprintf(j.err,sizeof j.err,"%s",strerror(errno)),false); }

// ---- ext4 ----
static bool x_node(Image&i,u64 no,Node&o){ if(!no)return false; u64 g=(no-1)/i.per,k=(no-1)%i.per; u32 lo,hi=0; u64 d=(u64)(i.first+1)*i.bs+g*i.dsz; if(!get(i,d+8,lo)||i.wide&&!get(i,d+40,hi))return false; u64 at=((u64)hi<<32|lo)*i.bs+k*i.isz; u16 m,l; u32 s,sh,fl; if(!get(i,at,m)||!get(i,at+26,l)||!get(i,at+4,s)||!get(i,at+108,sh)||!get(i,at+32,fl)||at+100>i.n)return false; o.mode=m; o.links=l; o.size=(m&0170000)==0100000||(m&0170000)==040000?(u64)sh<<32|s:s; o.a=at+40; o.b=fl; o.layout=0; return true; }
static bool x_tree(Job&j,u64 at,u64 room,u64 size,u64&pos,Out&o,int depth){ Image&i=j.im; u16 mg,n,mx,dp; if(!get(i,at,mg)||!get(i,at+2,n)||!get(i,at+4,mx)||!get(i,at+6,dp)||mg!=0xf30a||n>mx||12+12*(u64)n>room||depth>5||dp>5)BAD("a damaged list of extents"); static const u8 zero[65536]={};
  for(u32 k=0;k<n;k++){ u64 e=at+12+12*k; u32 l; if(!get(i,e,l))BAD("cut off"); if(dp){ u32 lo; u16 hi; if(!get(i,e+4,lo)||!get(i,e+8,hi))BAD("cut off"); if(!x_tree(j,((u64)hi<<32|lo)*i.bs,i.bs,size,pos,o,depth+1))return false; continue; }
    u16 len,hi; u32 lo; if(!get(i,e+4,len)||!get(i,e+6,hi)||!get(i,e+8,lo))BAD("cut off"); bool none=len>32768; if(none)len-=32768; u64 from=(u64)l*i.bs,b=((u64)hi<<32|lo)*i.bs,c=(u64)len*i.bs; if(from<pos)BAD("extents out of order"); if(from>=size)return true; if(from+c>size)c=size-from; if(!none&&(b>i.n||i.n-b<c))BAD("data outside of the image");
    auto gap=[&](u64 to){ while(pos<to){ u64 q=to-pos>sizeof zero?sizeof zero:to-pos; if(!put(o,zero,q))return false; pos+=q; } return true; };
    if(!gap(from)||(none?!gap(from+c):!put_image(o,i,b,c)))BAD("%s",strerror(errno)); pos=from+c; }
  if(!depth&&pos<size){ while(pos<size){ u64 q=size-pos>sizeof zero?sizeof zero:size-pos; if(!put(o,zero,q))BAD("%s",strerror(errno)); pos+=q; } } return true; }
static bool x_data(Job&j,const Node&n,Out&o){ if((n.mode&0170000)==0120000&&n.size<60)return put_image(o,j.im,n.a,n.size); if(n.b&0x10000000){ if(n.size>60)BAD("a file inside its own description"); return put_image(o,j.im,n.a,n.size); } if(!(n.b&0x80000))BAD("a file without extents"); u64 pos=0; return x_tree(j,n.a,60,n.size,pos,o,0); }

static bool node(Image&i,u64 n,Node&o){ return i.ext?x_node(i,n,o):e_node(i,n,o); }
static bool data(Job&j,const Node&n,Out&o){ return j.im.ext?x_data(j,n,o):e_data(j,n,o); }

// ---- the tree ----
static bool fine(const char*s,int n){ if(n<1||n>255||n==1&&s[0]=='.'||n==2&&s[0]=='.'&&s[1]=='.')return false; for(int k=0;k<n;k++)if(s[k]=='/'||!s[k])return false; return true; }
static bool folder(Job&j,u64 nid,char*path,int len,char*in,int il,int depth);
static bool entry(Job&j,u64 nid,const char*s,int sl,char*path,int len,char*in,int il,int depth){ if(!fine(s,sl))BAD("a name that can not be"); if(len+sl+2>1000||il+sl+2>1000)BAD("a path that is too long"); path[len]='/'; memcpy(path+len+1,s,sl); int l=len+1+sl; path[l]=0; in[il]='/'; memcpy(in+il+1,s,sl); int m=il+1+sl; in[m]=0;
  for(const char*k=j.skip;*k;k+=strlen(k)+1)if(!strcmp(k,in))return true; Node n; if(!node(j.im,nid,n))BAD("%s: no description",in); u32 t=n.mode&0170000;
  if(t==040000)return folder(j,nid,path,l,in,m,depth+1); j.files++; if(!j.tell(j.arg,j.bytes,in))BAD("stopped");
  if(t==0120000){ char to[4100],rel[4600]; if(n.size>4096)BAD("%s: a link that is too long",in); Out o{-1,(u8*)to,4096,0}; if(!data(j,n,o))return false; to[o.len]=0; const char*w=to; if(to[0]=='/'){ // links from the top would leave HarmonyOS' folder: the same place, told from here
      int q=0; for(const char*c=in+1;*c;c++)if(*c=='/'){ if(q>300)break; memcpy(rel+q,"../",3); q+=3; } const char*c=to; while(*c=='/')c++; snprintf(rel+q,sizeof rel-q,"%s",*c?c:"."); w=rel; }
    unlink(path); if(symlink(w,path))BAD("%s: %s",in,strerror(errno)); return true; }
  if(t!=0100000)return true; if(n.links>1){ for(int k=0;k<j.nseen;k++)if(j.seen[k].nid==nid){ unlink(path); if(!link(j.seen[k].path,path))return true; break; } } // where Android allows no second name, it becomes a second file
  int f=open(path,O_WRONLY|O_CREAT|O_TRUNC|O_NOFOLLOW|O_CLOEXEC,0600); if(f<0)BAD("%s: %s",in,strerror(errno)); Out o{f,nullptr,0,0}; bool ok=data(j,n,o); if(ok&&o.len!=n.size){ snprintf(j.err,sizeof j.err,"%s: %llu bytes instead of %llu",in,(unsigned long long)o.len,(unsigned long long)n.size); ok=false; } fchmod(f,(n.mode&0777)|0600); if(close(f)&&ok){ snprintf(j.err,sizeof j.err,"%s: %s",in,strerror(errno)); ok=false; } if(!ok){ char e[200]; snprintf(e,sizeof e,"%.100s: %.90s",in,j.err); if(!strstr(j.err,in))strcpy(j.err,e); return false; } j.bytes+=n.size;
  if(n.links>1){ if(j.nseen==j.cseen){ j.cseen=j.cseen*2+64; j.seen=(Job::Seen*)realloc(j.seen,j.cseen*sizeof *j.seen); } j.seen[j.nseen++]={nid,strdup(path)}; } return true; }
static bool folder(Job&j,u64 nid,char*path,int len,char*in,int il,int depth){ if(depth>40)BAD("folders without end"); Node n; if(!node(j.im,nid,n)||(n.mode&0170000)!=040000||n.size>64<<20)BAD("%s: not a folder",in); if(mkdir(path,0700)&&errno!=EEXIST)BAD("%s: %s",in,strerror(errno)); u8*b=(u8*)malloc(n.size+1); Out o{-1,b,n.size,0}; bool ok=data(j,n,o); u32 bs=j.im.bs;
  for(u64 at=0;ok&&at<o.len;at+=bs){ u8*p=b+at; u32 room=o.len-at<bs?o.len-at:bs; if(j.im.ext){ for(u32 q=0;q+8<=room;){ u32 no; u16 rl; memcpy(&no,p+q,4); memcpy(&rl,p+q+4,2); u8 nl=p[q+6]; if(rl<8||q+rl>room||nl+8u>rl)break; if(no&&!(nl==1&&p[q+8]=='.')&&!(nl==2&&p[q+8]=='.'&&p[q+9]=='.')&&!(ok=entry(j,no,(char*)p+q+8,nl,path,len,in,il,depth)))break; q+=rl; } continue; }
    u16 fo; if(room<12){ ok=false; break; } memcpy(&fo,p+8,2); u32 c=fo/12; if(!c||fo>room){ ok=false; snprintf(j.err,sizeof j.err,"%s: a damaged folder",in); break; }
    for(u32 k=0;k<c;k++){ u64 id; u16 no,nx; memcpy(&id,p+12*k,8); memcpy(&no,p+12*k+8,2); if(k+1<c)memcpy(&nx,p+12*k+20,2); else nx=room; if(no>=nx||nx>room){ ok=false; snprintf(j.err,sizeof j.err,"%s: a damaged folder",in); break; } int nl=strnlen((char*)p+no,nx-no); if(nl==1&&p[no]=='.'||nl==2&&p[no]=='.'&&p[no+1]=='.')continue; if(!(ok=entry(j,id,(char*)p+no,nl,path,len,in,il,depth)))break; } }
  free(b); path[len]=0; in[il]=0; chmod(path,(n.mode&0777)|0700); return ok; }

/** `from`: the folder in the image to begin with ("" or "system"); `as`: where it lies in HarmonyOS ("", "/vendor"), which the links need; skip: paths in HarmonyOS, each ending with 0, one more 0 at the end. "" or what went wrong. */
static void unpack(int fd,const char*from,const char*as,const char*out,const char*skip,bool (*tell)(void*,u64,const char*),void*arg,char*err,u64*bytes){ struct stat st; Job*jp=new Job{}; Job&j=*jp; j.skip=skip; j.tell=tell; j.arg=arg; Image&i=j.im;
  if(fstat(fd,&st)||st.st_size<4096){ strcpy(err,"no image"); delete jp; return; } i.fd=fd; i.n=st.st_size;
  const u8*h=ip(i,1024,512); if(!h){ snprintf(err,200,"read: %s",strerror(errno)); delete jp; return; }
  u32 m; u16 x; u64 root=0; memcpy(&m,h,4); memcpy(&x,h+56,2); bool ok=false;
  if(m==0xe0f5e1e2){ u16 r; u32 mb,inc; memcpy(&r,h+14,2); memcpy(&mb,h+40,4); memcpy(&inc,h+80,4); if(h[12]!=12||inc&~1u)snprintf(j.err,sizeof j.err,"a newer kind of EROFS (%x)",inc); else { i.bs=4096; i.meta=(u64)mb<<12; root=r; ok=true; } }
  else if(x==0xef53){ u32 lg,inc; memcpy(&lg,h+24,4); memcpy(&i.per,h+40,4); memcpy(&i.first,h+20,4); u16 is,ds; memcpy(&is,h+88,2); memcpy(&ds,h+254,2); memcpy(&inc,h+96,4); i.ext=true; i.bs=lg<7?1024u<<lg:0; i.isz=is; i.wide=inc&0x80; i.dsz=i.wide?ds:32; root=2; if(!i.bs||!i.per||is<128||i.dsz<32||inc&~(u32)(0x2|0x40|0x80|0x200|0x8000|0x2000))snprintf(j.err,sizeof j.err,"a newer kind of ext4 (%x)",inc); else ok=true; }
  else snprintf(j.err,sizeof j.err,"not a file system that is known here");
  char path[1100],in[1100]; if(strlen(out)+strlen(from)+strlen(as)>300){ ok=false; } if(ok){ int len=snprintf(path,sizeof path,"%s%s",out,as),il=snprintf(in,sizeof in,"%s",as);
    for(const char*f=from;ok&&*f;){ // one folder of the image only, "system" or "app/Name"
      char w[300]; u32 wl=strcspn(f,"/"); memcpy(w,f,wl); w[wl]=0; f+=wl; while(*f=='/')f++;
      Node n; if(!node(i,root,n)||n.size>=1<<20)n.size=0; u8*b=(u8*)malloc(n.size+1); Out o{-1,b,n.size,0}; ok=false; if(n.size<1<<20&&data(j,n,o)&&!i.ext)for(u64 at=0;at<o.len&&!ok;at+=4096){ u8*p=b+at; u32 room=o.len-at<4096?o.len-at:4096; u16 fo; memcpy(&fo,p+8,2); for(u32 k=0;k<fo/12u&&fo<=room;k++){ u64 id; u16 no; memcpy(&id,p+12*k,8); memcpy(&no,p+12*k+8,2); if(no<room&&wl<=room-no&&!strncmp((char*)p+no,w,wl)&&(no+wl==room||!p[no+wl]||k+1<fo/12u&&[&]{ u16 q; memcpy(&q,p+12*k+20,2); return q==no+wl; }())){ root=id; ok=true; break; } } } free(b);
      if(!ok)snprintf(j.err,sizeof j.err,"no folder %s",from); }
    if(ok&&*from){ len+=snprintf(path+len,sizeof path-len,"/%s",from); il+=snprintf(in+il,sizeof in-il,"/%s",from); }
    if(ok){ for(char*q=path+strlen(out)+1;*q;q++)if(*q=='/'){ *q=0; mkdir(path,0700); *q='/'; } folder(j,root,path,len,in,il,0); } }
#ifdef POSIX_FADV_DONTNEED
  posix_fadvise(fd,0,0,POSIX_FADV_DONTNEED);
#endif
  free(i.win[0]); free(i.win[1]); strcpy(err,j.err); *bytes=j.bytes; for(int k=0;k<j.nseen;k++)free(j.seen[k].path); free(j.seen); delete jp; }

#ifdef MAIN
int main(int c,char**v){ char skip[2000]={},err[200]={}; int n=0; for(int k=5;k<c;k++)n+=snprintf(skip+n,sizeof skip-n-1,"%s",v[k])+1; int fd=open(v[1],O_RDONLY); u64 b=0; unpack(fd,v[2],v[3],v[4],skip,[](void*,u64,const char*){ return true; },nullptr,err,&b); printf("%llu bytes %s\n",(unsigned long long)b,err); return err[0]!=0; }
#else
#include <jni.h>
void*operator new(size_t n){ void*p=malloc(n); if(!p)abort(); return p; } void operator delete(void*p) noexcept { free(p); } void operator delete(void*p,size_t) noexcept { free(p); } // without the C++ library
struct Ear{ JNIEnv*e; jobject o; jmethodID m; u64 last; };
extern "C" __attribute__((visibility("default"))) jstring Java_moe_n4tsu_ash_Image_unpack(JNIEnv*e,jclass,jint fd,jstring from,jstring as,jstring out,jstring skip,jobject ear){ char p[4][400]={}; jstring s[4]={from,as,out,skip}; char err[200]={}; for(int k=0;k<4;k++){ if(e->GetStringUTFLength(s[k])>390)return e->NewStringUTF("too long"); e->GetStringUTFRegion(s[k],0,e->GetStringLength(s[k]),p[k]); } for(char*q=p[3];*q;q++)if(*q=='\n')*q=0; // one path a line
  Ear a{e,ear,e->GetMethodID(e->GetObjectClass(ear),"at","(JLjava/lang/String;)Z"),0}; u64 b=0;
  unpack(fd,p[0],p[1],p[2],p[3],[](void*x,u64 bytes,const char*name){ Ear&a=*(Ear*)x; if(bytes-a.last<8<<20)return true; a.last=bytes; jstring n=a.e->NewStringUTF(name); bool r=a.e->CallBooleanMethod(a.o,a.m,(jlong)bytes,n); a.e->DeleteLocalRef(n); return r&&!a.e->ExceptionCheck(); },&a,err,&b); if(e->ExceptionCheck())return nullptr; return e->NewStringUTF(err); }
#endif
