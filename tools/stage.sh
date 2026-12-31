#!/bin/sh
# stage.sh OUT phone|pc: everything of Droidmony's own that is laid over a firmware's files, as a tree OUT/root. Nothing in it comes from a firmware. Used by pack.sh, which packs it into the app.
set -e; cd "$(dirname "$0")/.."; X=$1; O=build; V=$X/root/vendor; mkdir -p $V/etc $X/root/.fake/proc/sys $X/root/.fake/proc/dsmm
cp overlay/vendor_etc/* $V/etc/; cp overlay/cmdline $X/root/.fake/proc/cmdline
# services for hardware that is not there
M2=; [ $2 = phone ] || M2='/chip_prod/etc/init/CameraDaemon.cfg /chip_prod/etc/init/hdf_devhost.cfg'; for f in $(grep '\.cfg$' overlay/masked) $M2; do mkdir -p $X/root$(dirname $f); cp overlay/empty.cfg $X/root$f; done
# no copy protection drivers: they never start here, and the browser stood still for two seconds whenever a page asked for them
mkdir -p $X/root/system/etc/drm; printf '{"plugin_services":{"lazy_load_service":[]}}\n' > $X/root/system/etc/drm/drm_plugin_lazyloding.cfg
# one USB port with nothing in it: without it Developer options end the Settings app
[ $2 = phone ] || { G=devices/virtual/gadget_usb/gadget0; mkdir -p $X/root/sys/bus/usb/devices $X/root/sys/class/gadget_usb $X/root/sys/$G; echo DISCONNECTED > $X/root/sys/$G/state; ln -s ../../$G $X/root/sys/class/gadget_usb/gadget0; G=devices/virtual/dual_role_pd/port0; mkdir -p $X/root/dev/bus/usb/001 $X/root/sys/class/dual_role_pd $X/root/sys/$G; (cd $X/root/sys/$G; printf 'ufp dfp' > supported_modes; printf ufp > mode; printf device > data_role; printf sink > power_role); ln -s ../../$G $X/root/sys/class/dual_role_pd/port0; }
# without the service that asks HUAWEI whether the device is locked as lost: from 7.0.0.130 on it never answers here, and nothing could be installed
mkdir -p $X/root/system/profile; printf '{"process":"activation_lock","systemability":[]}\n' > $X/root/system/profile/activation_lock.json
# the drivers (drivers/build.sh); Turnip and OpenGL ES, PanVK CSF and JM, and Xclipse RADV
mkdir -p $V/bin $V/lib64/passthrough/indirect $V/lib64/chipsetsdk $V/etc/vulkan/icd.d; cp $O/hdfload $O/msh_zone $O/msh_follow $O/msh_notes $V/bin/; cp -R $O/vendor/lib64/* $V/lib64/; cp $O/vulkan.tu.so $O/vulkan.mali.so $O/vulkan.mali.jm.so $O/vulkan.xclipse.so $V/lib64/passthrough/
for f in $O/gles/*_impl.so $O/gles/libgallium*.so; do cp $f $V/lib64/passthrough/; ln -sf ../passthrough/${f##*/} $V/lib64/chipsetsdk/; done
printf '{"file_format_version":"1.0","ICD":{"library_path":"/vendor/lib64/passthrough/vulkan.msh.so","api_version":"1.3.231"}}\n' > $V/etc/vulkan/icd.d/vulkan_driver_v2$([ $2 = phone ] && echo 00 || echo 10).json
# the security chip as software (chip/)
cp $O/chip/libpin_auth_interface_service_3.0.z.so $O/chip/libuser_auth_interface_service_4.1.z.so $V/lib64/; cp $O/chip/libhuks_ca_hdi.z.so $V/lib64/passthrough/indirect/
mkdir -p $X/root/system/lib64/ndk; cp $O/libteec.so $O/chip/libuser_auth_tee.z.so $X/root/system/lib64/ndk/ # the developer mode, and user authentication from 7.0.0.130 on (chip/teec.c)
if [ "$2" = phone ]; then mkdir -p "$X/root/system/lib64/platformsdk"; cp "$O/libmsh_rotation.z.so" "$X/root/system/lib64/platformsdk/"; fi
mkdir -p $X/root/system/etc/multimodalinput; cp overlay/multimodalinput/*.json $X/root/system/etc/multimodalinput/ # the mouse goes as far as Android's
