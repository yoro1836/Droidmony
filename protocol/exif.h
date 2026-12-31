// What a photo says about itself (EXIF, big-endian): which way is up and, if the camera told it, how it was taken. HarmonyOS writes this under photos with a watermark
#pragma once
#include <time.h>
#include <stdio.h>
struct Taken { long long ns,when; float f,mm; int iso,mm35; }; // exposure time; seconds since 1970; aperture; focal length, as it is and as on 35 mm film; all 0: not known
enum { EXIF_MOST=256 };
static int exif(unsigned char*o,int turn,const Taken&t){
  auto w2=[](unsigned char*p,unsigned v){ p[0]=(unsigned char)(v>>8); p[1]=(unsigned char)v; }; auto w4=[&](unsigned char*p,unsigned v){ w2(p,v>>16); w2(p+2,v&0xffff); };
  __builtin_memset(o,0,EXIF_MOST); static const unsigned char head[]={'E','x','i','f',0,0,'M','M',0,42,0,0,0,8}; __builtin_memcpy(o,head,sizeof head);
  unsigned char*b=o+6; const bool known=t.ns>0&&t.iso>0&&t.when>0; const unsigned up=turn==90?6:turn==180?3:turn==270?8:1;
  w2(b+8,known?2:1); w2(b+10,0x0112); w2(b+12,3); w4(b+14,1); w2(b+18,up); if(!known)return 6+26;
  w2(b+22,0x8769); w2(b+24,4); w4(b+26,1); w4(b+30,38);
  unsigned n=0,more=38+2+10*12+4; auto entry=[&](unsigned tag,unsigned type,unsigned count){ unsigned char*p=b+40+12*n++; w2(p,tag); w2(p+2,type); w4(p+4,count); return p+8; };
  auto ratio=[&](unsigned tag,unsigned a,unsigned c){ w4(entry(tag,5,1),more); w4(b+more,a); w4(b+more+4,c); more+=8; };
  if(t.ns<300000000)ratio(0x829a,1,(unsigned)((1000000000+t.ns/2)/t.ns)); else ratio(0x829a,(unsigned)(t.ns/1000000),1000);
  ratio(0x829d,(unsigned)(t.f*100+.5f),100); w2(entry(0x8827,3,1),t.iso>65535?65535u:(unsigned)t.iso); w2(entry(0x8830,3,1),2); w4(entry(0x8832,4,1),(unsigned)t.iso); __builtin_memcpy(entry(0x9000,7,4),"0232",4);
  time_t at=(time_t)t.when; struct tm d; localtime_r(&at,&d); char s[64]; const int z=(int)(d.tm_gmtoff/60),a=z<0?-z:z; auto text=[&](unsigned tag,unsigned count){ w4(entry(tag,2,count),more); __builtin_memcpy(b+more,s,count); more+=(count+1)&~1u; };
  snprintf(s,sizeof s,"%04d:%02d:%02d %02d:%02d:%02d",d.tm_year+1900,d.tm_mon+1,d.tm_mday,d.tm_hour,d.tm_min,d.tm_sec); text(0x9003,20); snprintf(s,sizeof s,"%c%02d:%02d",z<0?'-':'+',a/60,a%60); text(0x9011,7);
  ratio(0x920a,(unsigned)(t.mm*100+.5f),100); w2(entry(0xa405,3,1),(unsigned)t.mm35); w2(b+38,n); return 6+(int)more; }
