// Camera: what HarmonyOS' camera host (drivers/camera/camera.cc) and the Android app (native/camera.cc) say to each other. One connection is one open camera; closing it closes the camera.
#pragma once
#include "exif.h"
// C_LIST -> CamInfo[]; C_OPEN: cam, w h (pictures), what turn (photos: width, height; the nearest the camera has), f[0] zoom -> one CMsg (len, err) with the memory; C_TORCH: what=1 -> cam is Android camera id (0 -> auto back flash), f[0]=level (0 off, >0 on/strength) -> one CMsg (err); the others have no answer
enum { C_LIST, C_OPEN, C_SET, C_SHOT, C_CLOSE, C_TORCH };             // CMsg.op
enum { CS_ZOOM, CS_FLASH, CS_EV, CS_FOCUS, CS_POINT, CS_FPS, CS_N };   // C_SET: what, f[]: zoom | 0 off 1 on 2 auto 3 torch | steps | 0 manual 1 continuous 2 once 3 locked | x y (0..1) | min max
enum { C_FRAMES=4, C_HEAD=4096, C_JPEG=24<<20 };
struct CamInfo { int id,front,folds,turn,flash,evmin,evmax,w,h; float evstep,zmin,zmax,focal; int nsize,size[24][2],nshot,shot[12][2]; }; // folds: on HarmonyOS for folding phones the camera for the unfolded (1) or the folded phone (2), else 0; w, h: the sensor; size: preview and film, shot: photos
struct CMsg { u32 op,cam; int w,h,what,turn,quality,err; float f[2]; u32 id; u32 pad; u64 len; };                // C_OPEN -> the memory's file; C_SHOT id: comes back in CShm.jpeg_id, what: 1 = the photo as NV21 (pw, ph, pstride), not JPEG
struct CShm { u32 magic,w,h,stride,frame,cap; struct { u32 seq,busy; i64_ time; } f[C_FRAMES]; u32 newest,tick,dead; u32 jpeg_id,jpeg_len,jpeg_err,jpeg_shutter; i64_ jpeg_time; u32 pw,ph,pstride; Taken taken; }; // pictures are NV21, the first at C_HEAD; busy: HarmonyOS reads it, do not overwrite
