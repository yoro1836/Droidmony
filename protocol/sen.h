// Sensors: what HarmonyOS' sensor VDI (drivers/sensor/sensor.cc) and Android (native/screen.cc -> Main.java) exchange over MSHDISP after a D_SENSOR header.
#pragma once
#include "disp.h"
enum { SEN_MAX=16, SEN_MAX_VALS=16 };
enum { SEN_LIST=1, SEN_ENABLE=2, SEN_DISABLE=3, SEN_BATCH=4, SEN_RESET=5 };
struct SenCmd { u32 op; int type; int period_us; int pad; };
struct SenInfo { int type; float max_range,resolution,power; int min_us,max_us; };
struct SenEv { int type; int accuracy; i64_ timestamp; u32 count; float v[SEN_MAX_VALS]; };
