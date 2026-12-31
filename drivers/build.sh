#!/bin/sh
# HarmonyOS' side of everything Android provides: allocator, display, Vulkan front, sound, video, camera, Wi-Fi, SIM, the security chip's switch, recovery. Output build/vendor/lib64 and build/*.
# The names of HarmonyOS' libraries are enough for the linker, so none of its files is needed here.
set -e; cd "$(dirname "$0")/.."; . tools/env.sh; need "the headers" "$SYSROOT/include"; need "Vulkan's headers" "$SYSROOT/vulkan"
S=$SYSROOT; O=build/vendor/lib64; T=build/o/drivers; mkdir -p $O/passthrough/indirect $O/hw $T
H="-target aarch64-linux-musl -nostdinc -isystem $S/cl -isystem $S/include"; X="-target aarch64-linux-musl -nostdinc -nostdinc++ -isystem $S/cl -isystem $S/include"
F="clang++ $X -I$S/vulkan -Idrivers -Iprotocol -march=armv8.2-a -mno-outline-atomics -O2 -fPIC -fno-exceptions -fno-rtti -fno-stack-protector -fno-threadsafe-statics -fvisibility=hidden -std=c++20 -Wall -Wno-unused -Wno-missing-field-initializers -Wno-parentheses"
L="$LINK -shared -Bsymbolic --eh-frame-hdr -z max-page-size=16384"

# empty libraries with the names the drivers use
names() { l=$1; shift; { printf '.text\n'; for y in "$@"; do printf '.globl %s\n.type %s,%%function\n%s: ret\n' $y $y $y; done; } > $T/$l.s; clang -target aarch64-linux-musl -c $T/$l.s -o $T/$l.o; $L -soname $l $T/$l.o -o $T/$l; }
names libhilog.so HiLogPrint
names libc++.so _Znwm _ZdlPv
names libwpa_hdi_client.z.so WpaEventReport
names libhdf_host.z.so HdfDeviceObjectAlloc HdfDeviceObjectCheckInterfaceDesc HdfDeviceObjectPublishService HdfDeviceObjectRegister HdfDeviceObjectSetInterfaceDesc HdfDeviceSetClass
names libhdf_ipc_adapter.z.so HdfRemoteServiceCheckInterfaceToken HdfRemoteServiceObtain HdfRemoteServiceRecycle HdfRemoteServiceSetInterfaceDesc HdfRemoteServiceWriteInterfaceToken SbufToParcel
names libhdf_utils.z.so HdfSbufReadInt32 HdfSbufReadRemoteService HdfSbufReadString HdfSbufReadUint32 HdfSbufReadUint64 HdfSbufReadUnpadBuffer HdfSbufRecycle HdfSbufTypedObtain HdfSbufWriteInt32 HdfSbufWriteRemoteService HdfSbufWriteString HdfSbufWriteUint32 HdfSbufWriteUint64 HdfSbufWriteUnpadBuffer
names libhdi.z.so HDIDeviceManagerGet DevmgrLoadDevice
names libutils.z.so _ZN4OHOS7RefBaseC2Ev _ZN4OHOS7RefBase12IncStrongRefEPKv

# screen, sound, video
driver() { $F -DSYSTEM_NEW -fno-sized-deallocation -c drivers/$1.cc -o $T/${1##*/}.o; $L -soname ${2##*/} --no-undefined $T/${1##*/}.o $T/libhilog.so $T/libc++.so $S/lib/libc.so -o $O/$2; }
driver display/gralloc passthrough/indirect/libdisplay_buffer_vdi_impl.z.so
driver display/composer libdisplay_composer_vdi_impl.z.so
$F -c drivers/display/motion.cc -o $T/motion.o; $L -soname libmsh_rotation.z.so --no-undefined $T/motion.o $S/lib/libc.so -o build/libmsh_rotation.z.so
driver audio/audio libaudio_primary_impl.z.so
driver vibrator/vibrator libhdi_vibrator_impl.z.so
driver sensor/sensor libhdi_sensor_impl.z.so
$F -c drivers/gps/gnss.cc -o $T/gnss.o; $L -soname vendorGnssAdapter.so --no-undefined $T/gnss.o $T/libhilog.so $S/lib/libc.so -o $O/hw/vendorGnssAdapter.so
driver video/omx passthrough/indirect/libOMX_Core.z.so
# Keep the descriptor set in the SPIR-V and the pipeline layout in agreement.
for f in shrink.comp across.comp down.frag; do
  for set in 3 5; do
    glslangValidator -DHPS_SET=$set -V --target-env vulkan1.1 -Os drivers/vulkan/blur/$f --vn sh_${f%.*}_$set -o $T/$f.$set.h > /dev/null
  done
done
glslangValidator -V --target-env vulkan1.1 -Os drivers/vulkan/blur/all.vert --vn sh_all -o $T/all.vert.h > /dev/null
$F -I$T -c drivers/vulkan/icd.cc -o $T/icd.o; $L -soname vulkan.msh.so --no-undefined $T/icd.o $T/libhilog.so $S/lib/libc.so -o $O/passthrough/vulkan.msh.so

# the radio and the modem that Android already runs, Android's cameras
for x in hal:libwifi_hal_hw wpa:libwpa; do s=${x%%:*}; d=${x#*:}.z.so; $F -c drivers/wifi/$s.cc -o $T/wifi_$s.o; $L -soname $d --no-undefined $T/wifi_$s.o $T/libhilog.so $T/libc++.so $T/libwpa_hdi_client.z.so $S/lib/libc.so -o $O/$d; done
$F -c drivers/sim/ril.cc -o $T/ril.o; $L -soname libmsh_ril.z.so --no-undefined $T/ril.o $T/libhilog.so $S/lib/libc.so -o $O/libmsh_ril.z.so
$F -c drivers/camera/camera.cc -o $T/camera.o; $L -soname libdistributed_camera_host_config.z.so --no-undefined $T/camera.o $T/libhdf_host.z.so $T/libhdf_ipc_adapter.z.so $T/libhdf_utils.z.so $T/libhilog.so $S/lib/libc.so -o $O/libdistributed_camera_host_config.z.so

# small programs: hdfload asks for the camera host at every start, msh_zone keeps time zone and battery, msh_follow the network, msh_notes the notifications
printf '.text\n.globl _start\n_start: mov x29,#0\nmov x30,#0\nldr x1,[sp]\nadd x2,sp,#8\nadrp x0,main\nadd x0,x0,:lo12:main\nmov x3,#0\nmov x4,#0\nmov x5,#0\nbl __libc_start_main\n' > $T/start.s; clang -target aarch64-linux-musl -c $T/start.s -o $T/start.o
program() { clang $H -O1 -fPIC -Wall -Wno-empty-body -c drivers/helpers/$1.c -o $T/$1.o; $LINK -pie -dynamic-linker /lib/ld-musl-aarch64.so.1 $T/start.o $T/$1.o $3 $S/lib/libc.so -o build/$2; }
program hdfload hdfload $T/libhdi.z.so; program zone msh_zone; program follow msh_follow
$F -c drivers/helpers/notes.cc -o $T/notes.o; $LINK -pie -dynamic-linker /lib/ld-musl-aarch64.so.1 $T/start.o $T/notes.o $S/lib/libc.so -o build/msh_notes

# the developer mode's switch, and what the firmware's own recovery program finds instead of a device
clang $H -O1 -fPIC -fvisibility=hidden -Wall -c chip/teec.c -o $T/teec.o; $LINK -shared -z max-page-size=16384 -soname libteec.so --no-undefined $T/teec.o $S/lib/libc.so -o build/libteec.so
$F -c drivers/recovery/shim.cc -o $T/recovery.o; $LINK -shared -z max-page-size=16384 -soname libmsh_recovery.so --no-undefined $T/recovery.o $T/libutils.z.so $T/libc++.so $S/lib/libc.so -o build/libmsh_recovery.so
find $O build/hdfload build/msh_* build/lib*.so -type f | wc -l | xargs echo "files built:"
