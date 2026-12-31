// preload.cc ZIP AT PACKED SIZE OUTDIR : for tools/preload.py. Unpacks the apps of a preload package below OUTDIR and prints, for each, which parts of the package are enough to get it.
// update.bin is one deflate stream, which can only be read from its beginning. But what it holds is packed already, so it hardly refers back: from a block that begins on a whole byte, read
// with an empty window, the output is right again after a short while. Each part begins at such a place, and is read here in just that way and compared before it is printed.
#include <zlib.h>
#include <dirent.h>
#include <sys/mman.h>
#include <unistd.h>
#include <algorithm>
#include <string>
#include <vector>
static ssize_t part(int,void*,size_t,off_t);
#define MAIN
#define main image_main
#define pread part
#include "../native/image.cc"
#undef pread
#undef main
struct Point{ u64 z,o; }; struct Range{ u64 a,b; };
static u8*out; static u64 at0,size_; static bool noting; static std::vector<Range> seen;
static ssize_t part(int,void*b,size_t n,off_t o){ if((u64)o>=size_-at0)return 0; n=std::min<u64>(n,size_-at0-o); memcpy(b,out+at0+o,n); if(noting)seen.push_back({at0+o,at0+o+n}); return n; }
static bool yes(void*,u64,const char*){ return true; }
static int die(const char*w){ fprintf(stderr,"%s\n",w); return 1; }
/** Reads from p with an empty window up to b: is [a,b) as it should be? */
static bool same(const u8*d,u64 packed,Point p,u64 a,u64 b){ static u8 buf[1<<20]; z_stream y{}; inflateInit2(&y,-15); static const u8 none[32768]={}; inflateSetDictionary(&y,none,sizeof none); u64 i=p.z,o=p.o; bool ok=true;
  while(ok&&o<b){ if(!y.avail_in){ if(i>=packed){ ok=false; break; } y.next_in=(u8*)d+i; y.avail_in=(uInt)std::min<u64>(packed-i,1u<<30); i+=y.avail_in; } y.next_out=buf; y.avail_out=(uInt)std::min<u64>(sizeof buf,b-o); int r=inflate(&y,Z_NO_FLUSH); u64 n=y.next_out-buf;
    if(r!=Z_OK&&r!=Z_STREAM_END){ ok=false; break; } u64 f=std::max(a,o),e=o+n; if(e>f&&memcmp(buf+(f-o),out+f,e-f))ok=false; o=e; if(r==Z_STREAM_END&&o<b)ok=false; } inflateEnd(&y); return ok; }
int main(int c,char**v){ if(c<6)return die("preload ZIP AT PACKED SIZE OUTDIR"); int fd=open(v[1],O_RDONLY); struct stat st; if(fd<0||fstat(fd,&st))return die("no zip"); u64 at=strtoull(v[2],0,10),packed=strtoull(v[3],0,10); size_=strtoull(v[4],0,10); std::string dir=v[5];
  auto*m=(u8*)mmap(0,st.st_size,PROT_READ,MAP_PRIVATE,fd,0); const u8*d=m+at; int hold=open((dir+"/image").c_str(),O_RDWR|O_CREAT|O_TRUNC,0600); if(m==MAP_FAILED||hold<0||ftruncate(hold,size_))return die("no room"); out=(u8*)mmap(0,size_,PROT_READ|PROT_WRITE,MAP_SHARED,hold,0);
  std::vector<Point> ps{{0,0}}; z_stream z{}; inflateInit2(&z,-15); u64 i=0,o=0; int r=Z_OK; while(r!=Z_STREAM_END){ if(!z.avail_in){ z.next_in=(u8*)d+i; z.avail_in=(uInt)std::min<u64>(packed-i,1u<<30); } uInt ai=z.avail_in; z.next_out=out+o; uInt ao=z.avail_out=(uInt)std::min<u64>(size_-o,1u<<30);
    r=inflate(&z,Z_BLOCK); i+=ai-z.avail_in; o+=ao-z.avail_out; if(r!=Z_OK&&r!=Z_STREAM_END)return die("a damaged package"); if((z.data_type&128)&&!(z.data_type&71))ps.push_back({i,o}); } inflateEnd(&z); if(o!=size_)return die("another size");
  const u8 magic[4]={0xe2,0xe1,0xf5,0xe0}; const u8*h=std::search(out+1024,out+(1<<20),magic,magic+4); if(h==out+(1<<20))return die("no file system"); at0=h-out-1024;
  std::string f=dir+"/size"; int im=open(f.c_str(),O_RDWR|O_CREAT|O_TRUNC,0600); if(im<0||ftruncate(im,size_-at0))return die("no room"); char err[200]={}; u64 n; const char skip[2]={}; unpack(im,"app","",dir.c_str(),skip,yes,nullptr,err,&n); if(*err)return die(err);
  printf("image %llu\n",(unsigned long long)at0); std::vector<std::string> names; DIR*q=opendir((dir+"/app").c_str()); while(auto*e=readdir(q))if(e->d_name[0]!='.')names.push_back(e->d_name); closedir(q); std::sort(names.begin(),names.end());
  std::string again=dir+"/again"; mkdir(again.c_str(),0700); noting=true;
  for(auto&w:names){ seen.clear(); unpack(im,("app/"+w).c_str(),"",again.c_str(),skip,yes,nullptr,err,&n); if(*err)return die(err); std::sort(seen.begin(),seen.end(),[](Range a,Range b){ return a.a<b.a; }); std::vector<Range> rs; for(auto&s:seen)if(!rs.empty()&&s.a<=rs.back().b+(512u<<10))rs.back().b=std::max(rs.back().b,s.b); else rs.push_back(s);
    printf("app %s\n",w.c_str()); for(auto&s:rs){ size_t k=std::upper_bound(ps.begin(),ps.end(),s.a,[](u64 a,const Point&p){ return a<p.o; })-ps.begin(); bool ok=false; while(k&&!ok){ k--; ok=same(d,packed,ps[k],s.a,std::min(s.b,s.a+(1u<<20)))&&same(d,packed,ps[k],s.a,s.b); } if(!ok)return die("a part that can not be read alone");
      size_t e=std::lower_bound(ps.begin(),ps.end(),s.b,[](const Point&p,u64 b){ return p.o<b; })-ps.begin(); printf("part %llu %llu %llu %llu %llu\n",(unsigned long long)(at+ps[k].z),(unsigned long long)(at+(e<ps.size()?ps[e].z:packed)),(unsigned long long)ps[k].o,(unsigned long long)s.a,(unsigned long long)s.b); } }
  return 0; }
