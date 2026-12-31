// Sensor: replaces the vendor's libhdi_sensor_impl.z.so, loaded by libsensor_interface_service_3.1.z.so via HdfLoadVdi.
// Implements OpenHarmony's ISensorInterfaceVdi (drivers_peripheral/sensor, Apache 2.0) and bridges Android's SensorManager over MSHDISP (protocol/sen.h).
#include "link.h"
#include "ohos.h"
#include "sen.h"
#define LOG(l,...) HiLogPrint(3,l,0xD001400,"mshsen",__VA_ARGS__)
enum { OK=0, FAIL=-1 };

// libc++ std::string short-string layout (ABI v1, little-endian 64-bit, <= 22 bytes, no heap allocation).
struct Str {
  u8 b[24];
  void set(const char*s){
    memset(b,0,sizeof b);
    if(!s)return;
    size_t n=strlen(s);
    if(n>22)n=22;
    b[0]=(u8)(n<<1);
    memcpy(b+1,s,n);
    b[1+n]=0;
  }
};
static_assert(sizeof(Str)==24);

// OpenHarmony VDI structs (drivers_peripheral/sensor/interfaces/v1_0/isensor_interface_vdi.h + isensor_callback_vdi.h)
struct DeviceSensorInfo { int32_t deviceId,sensorType,sensorId,location; };
static_assert(sizeof(DeviceSensorInfo)==16);

struct HdfSensorInformationVdi {
  Str sensorName,vendorName,firmwareVersion,hardwareVersion;
  int32_t sensorTypeId,sensorId;
  DeviceSensorInfo sensorHandle;
  float maxRange,accuracy,power;
  int64_t minDelay,maxDelay;
  uint32_t fifoMaxEventCount,reserved;
};
static_assert(sizeof(HdfSensorInformationVdi)==160);

struct SdcSensorInfoVdi {
  uint64_t offset;
  int32_t sensorId;
  DeviceSensorInfo sensorHandle;
  int32_t ddrSize,minRateLevel,maxRateLevel;
  uint64_t memAddr;
  int32_t reserved;
};

struct HdfSensorEventsVdi {
  int32_t sensorId;
  int32_t sensorTypeId;
  DeviceSensorInfo deviceSensorInfo;
  int32_t version;
  int64_t timestamp;
  uint32_t option;
  int32_t mode;
  Vec<uint8_t> data;
  uint32_t dataLen;
};
static_assert(sizeof(HdfSensorEventsVdi)==80);
static_assert(offsetof(HdfSensorEventsVdi,deviceSensorInfo)==0x08);
static_assert(offsetof(HdfSensorEventsVdi,version)==0x18);
static_assert(offsetof(HdfSensorEventsVdi,timestamp)==0x20);
static_assert(offsetof(HdfSensorEventsVdi,option)==0x28);
static_assert(offsetof(HdfSensorEventsVdi,mode)==0x2c);
static_assert(offsetof(HdfSensorEventsVdi,data)==0x30);
static_assert(offsetof(HdfSensorEventsVdi,dataLen)==0x48);

// Exact RefBase -> HdiBase -> ISensorCallbackVdi hierarchy for Itanium C++ ABI vtable slot matching.
struct RefBase {
  virtual ~RefBase()=default;
  virtual void RefPtrCallback(){}
  virtual void OnFirstStrongRef(const void*){}
  virtual void OnLastStrongRef(const void*){}
  virtual void OnLastWeakRef(const void*){}
  virtual bool OnAttemptPromoted(const void*){ return true; }
  virtual bool CanPromote(){ return true; }
  void*refs_;
};
struct HdiBase : virtual public RefBase {
  virtual ~HdiBase()=default;
};
struct ISensorCallbackVdi : public HdiBase {
  virtual ~ISensorCallbackVdi()=default;
  virtual int32_t OnDataEventVdi(const HdfSensorEventsVdi&eventVdi)=0;
  virtual int32_t OnDataEvent(const void*event)=0;
  virtual void*HandleCallbackDeath()=0;
};
template<class T> struct Sptr { T*p; };

static const char*sensor_name(int type){
  switch(type){
    case 1: return "Accelerometer";
    case 2: return "Gyroscope";
    case 5: return "Ambient Light";
    case 6: return "Magnetic Field";
    case 8: return "Barometer";
    case 12: return "Proximity";
    case 17: return "Hall";
    case 256: return "Orientation";
    case 257: return "Gravity";
    case 258: return "Linear Accel";
    case 259: return "Rotation Vector";
    case 262: return "Game Rotation";
    case 267: return "Posture";
    case 277: return "Geomagnetic Rot";
  }
  return "Sensor";
}

// ---- Android bridge over MSHDISP ----
static pthread_mutex_t io_m=PTHREAD_MUTEX_INITIALIZER;
static pthread_mutex_t cb_m=PTHREAD_MUTEX_INITIALIZER;
static int sen_fd=-1;
static SenInfo cat[SEN_MAX];
static int ncat=0;
static ISensorCallbackVdi*cbs[2]={nullptr,nullptr};
static pthread_t reader_t;
static bool reader_on=false;
static volatile bool stopping=false;

static int sen_connect(){
  int s=socket(AF_UNIX,SOCK_SEQPACKET|SOCK_CLOEXEC,0);
  if(s<0)return -1;
  sockaddr_un u; memset(&u,0,sizeof u);
  u.sun_family=AF_UNIX; strcpy(u.sun_path,MSHDISP);
  int cr;
  do cr=connect(s,(sockaddr*)&u,offsetof(sockaddr_un,sun_path)+strlen(MSHDISP)+1); while(cr<0&&errno==EINTR);
  if(cr){ close(s); return -1; }
  DMsg m; memset(&m,0,D_HEAD); m.type=D_SENSOR;
  ssize_t sr;
  do sr=send(s,&m,D_HEAD,MSG_NOSIGNAL); while(sr<0&&errno==EINTR);
  if(sr!=(ssize_t)D_HEAD){ close(s); return -1; }
  return s;
}

static void dispatch_ev(const SenEv&e,Vec<uint8_t>&buf){
  if(!e.count||e.count>SEN_MAX_VALS)return;
  u32 nbytes=e.count*4;
  buf.resize(nbytes);
  memcpy(buf.b,e.v,nbytes);
  HdfSensorEventsVdi out;
  memset(&out,0,sizeof out);
  out.sensorId=e.type;
  out.sensorTypeId=e.type;
  out.deviceSensorInfo={-1,e.type,0,1};
  out.version=1;
  out.timestamp=e.timestamp;
  out.option=(uint32_t)e.accuracy;
  out.mode=1;
  out.data=buf;
  out.dataLen=nbytes;
  int gi=(e.type>=128&&e.type<=160)?1:0;
  pthread_mutex_lock(&cb_m);
  ISensorCallbackVdi*cb=cbs[gi];
  if(cb)cb->OnDataEventVdi(out);
  pthread_mutex_unlock(&cb_m);
}

static void*reader(void*){
  Vec<uint8_t> buf={nullptr,nullptr,nullptr};
  while(!stopping){
    int fd;
    pthread_mutex_lock(&io_m);
    fd=sen_fd;
    pthread_mutex_unlock(&io_m);
    if(fd<0){ usleep(100000); continue; }
    SenEv ev;
    ssize_t r;
    do r=recv(fd,&ev,sizeof ev,0); while(r<0&&errno==EINTR);
    if(r==(ssize_t)sizeof ev){
      dispatch_ev(ev,buf);
    } else if(r<=0){
      pthread_mutex_lock(&io_m);
      if(sen_fd==fd){ close(sen_fd); sen_fd=-1; }
      pthread_mutex_unlock(&io_m);
      if(!stopping)usleep(100000);
    }
  }
  if(buf.b)::operator delete(buf.b);
  return nullptr;
}

static void ensure_connected_locked(){
  if(sen_fd>=0)return;
  int s=sen_connect();
  if(s<0)return;
  SenCmd q={SEN_LIST,0,0,0};
  ssize_t sr;
  do sr=send(s,&q,sizeof q,MSG_NOSIGNAL); while(sr<0&&errno==EINTR);
  if(sr==(ssize_t)sizeof q){
    SenInfo tmp[SEN_MAX];
    ssize_t r;
    do r=recv(s,tmp,sizeof tmp,0); while(r<0&&errno==EINTR);
    if(r>=(ssize_t)sizeof(SenInfo)){
      int n=(int)(r/(ssize_t)sizeof(SenInfo));
      if(n>SEN_MAX)n=SEN_MAX;
      memcpy(cat,tmp,(size_t)n*sizeof(SenInfo));
      ncat=n;
      LOG(4,"Android has %{public}d sensors",ncat);
    }
  }
  sen_fd=s;
  if(!reader_on){
    stopping=false;
    if(!pthread_create(&reader_t,nullptr,reader,nullptr)){
      pthread_detach(reader_t);
      reader_on=true;
    }
  }
}

static int send_cmd(u32 op,int type,int period_us){
  pthread_mutex_lock(&io_m);
  ensure_connected_locked();
  int ok=FAIL;
  if(sen_fd>=0){
    SenCmd q={op,type,period_us,0};
    ssize_t r;
    do r=send(sen_fd,&q,sizeof q,MSG_NOSIGNAL); while(r<0&&errno==EINTR);
    if(r==(ssize_t)sizeof q)ok=OK;
    else { close(sen_fd); sen_fd=-1; }
  }
  pthread_mutex_unlock(&io_m);
  return ok;
}

// OpenHarmony ISensorInterfaceVdi (exact virtual declaration order matching isensor_interface_vdi.h)
class SensorVdi {
public:
  virtual ~SensorVdi()=default;
  virtual int32_t Init(){
    pthread_mutex_lock(&io_m);
    ensure_connected_locked();
    pthread_mutex_unlock(&io_m);
    return OK;
  }
  virtual int32_t GetAllSensorInfo(Vec<HdfSensorInformationVdi>&info){
    pthread_mutex_lock(&io_m);
    if(!ncat)ensure_connected_locked();
    int n=ncat;
    SenInfo local[SEN_MAX];
    if(n>0)memcpy(local,cat,(size_t)n*sizeof(SenInfo));
    pthread_mutex_unlock(&io_m);
    info.resize((size_t)n);
    for(int i=0;i<n;i++){
      HdfSensorInformationVdi&d=info.b[i];
      memset(&d,0,sizeof d);
      d.sensorName.set(sensor_name(local[i].type));
      d.vendorName.set("Droidmony");
      d.firmwareVersion.set("1.0");
      d.hardwareVersion.set("1.0");
      d.sensorTypeId=local[i].type;
      d.sensorId=local[i].type;
      d.sensorHandle={-1,local[i].type,0,1};
      d.maxRange=local[i].max_range;
      d.accuracy=local[i].resolution;
      d.power=local[i].power;
      d.minDelay=(int64_t)(local[i].min_us>0?local[i].min_us:10000)*1000ll;
      d.maxDelay=(int64_t)(local[i].max_us>0?local[i].max_us:200000)*1000ll;
      d.fifoMaxEventCount=0;
      d.reserved=0;
    }
    return OK;
  }
  virtual int32_t Enable(int32_t sensorId){
    LOG(4,"enable sensor %{public}d",sensorId);
    return send_cmd(SEN_ENABLE,sensorId,0);
  }
  virtual int32_t Disable(int32_t sensorId){
    LOG(4,"disable sensor %{public}d",sensorId);
    return send_cmd(SEN_DISABLE,sensorId,0);
  }
  virtual int32_t SetBatch(int32_t sensorId,int64_t samplingInterval,int64_t){
    int us=samplingInterval>0?(int)(samplingInterval/1000ll):20000;
    if(us<5000)us=5000;
    if(us>1000000)us=1000000;
    return send_cmd(SEN_BATCH,sensorId,us);
  }
  virtual int32_t SetMode(int32_t,int32_t){ return OK; }
  virtual int32_t SetOption(int32_t,uint32_t){ return OK; }
  virtual int32_t Register(int32_t groupId,const Sptr<ISensorCallbackVdi>&cb){
    if(groupId<0||groupId>1)return FAIL;
    pthread_mutex_lock(&cb_m);
    cbs[groupId]=cb.p;
    pthread_mutex_unlock(&cb_m);
    LOG(4,"register callback group %{public}d: %{public}d",groupId,cb.p!=nullptr);
    return OK;
  }
  virtual int32_t Unregister(int32_t groupId,const Sptr<ISensorCallbackVdi>&cb){
    if(groupId<0||groupId>1)return FAIL;
    pthread_mutex_lock(&cb_m);
    if(cbs[groupId]==cb.p)cbs[groupId]=nullptr;
    pthread_mutex_unlock(&cb_m);
    return OK;
  }
  virtual int32_t SetSaBatch(int32_t sensorId,int64_t samplingInterval,int64_t reportInterval){
    return SetBatch(sensorId,samplingInterval,reportInterval);
  }

  // V3_0 overloads (exact vtable order from isensor_interface_vdi.h)
  virtual int32_t GetDeviceSensorInfo(int32_t,Vec<HdfSensorInformationVdi>&info){ return GetAllSensorInfo(info); }
  virtual int32_t GetSdcSensorInfo(Vec<SdcSensorInfoVdi>&sdc){ sdc.resize(0); return OK; }
  virtual int32_t Enable(DeviceSensorInfo h){ return Enable(h.sensorType); }
  virtual int32_t Disable(DeviceSensorInfo h){ return Disable(h.sensorType); }
  virtual int32_t SetBatch(DeviceSensorInfo h,int64_t s,int64_t r){ return SetBatch(h.sensorType,s,r); }
  virtual int32_t SetMode(DeviceSensorInfo h,int32_t m){ return SetMode(h.sensorType,m); }
  virtual int32_t SetOption(DeviceSensorInfo h,uint32_t o){ return SetOption(h.sensorType,o); }
  virtual int32_t RegSensorPlugCallBack(const Sptr<void>&){ return OK; }
  virtual int32_t UnRegSensorPlugCallBack(const Sptr<void>&){ return OK; }
  virtual int32_t SetSaBatch(DeviceSensorInfo h,int64_t s,int64_t r){ return SetSaBatch(h.sensorType,s,r); }
};

struct HdfVdiBase {
  uint32_t moduleVersion;
  const char*moduleName;
  int (*CreateVdiInstance)(HdfVdiBase*);
  int (*DestoryVdiInstance)(HdfVdiBase*);
};
struct WrapperSensorVdi {
  HdfVdiBase base;
  SensorVdi*sensorModule;
};

static int vdi_create(HdfVdiBase*b){
  if(!b)return FAIL;
  auto*w=(WrapperSensorVdi*)b;
  if(!w->sensorModule)w->sensorModule=new SensorVdi;
  return w->sensorModule?OK:FAIL;
}
static int vdi_destroy(HdfVdiBase*b){
  if(!b)return FAIL;
  auto*w=(WrapperSensorVdi*)b;
  delete w->sensorModule;
  w->sensorModule=nullptr;
  return OK;
}

static WrapperSensorVdi g_vdi={{1,"sensor_Service",vdi_create,vdi_destroy},nullptr};
EXPORT HdfVdiBase*hdfVdiDesc=&g_vdi.base;
