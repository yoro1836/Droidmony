# Kirin 990 (Mali-G76) notes

State 2026-12-30: Droidmony starts Huawei's HarmonyOS 7 on an Honor 30 Pro (EBG-AN00, Kirin 990 5G, Mali-G76 MP16), goes through the setup guide and reaches the home screen. Touch, settings, WLAN, the browser, the camera app (photos are saved), Huawei Video, third-party HAP installs (including PiliNara and ZhihuPlus), Xiaoyi, sound playback and recording, the lock screen and the sleep/wake slider have been tested. Everyday physical rotation and other Kirin 990 models have not been tested yet.

The phone used: Honor 30 Pro (`EBG-AN00`, released before Honor spun off from Huawei, so `ro.product.manufacturer=HUAWEI`), HarmonyOS 4.2.0.121 (Android 12, API 31), Linux 5.10.43, kbase JM uAPI 11.38. The container's firmware is the Pura 70 Pro+ one (7.0.0.107 SP8, 6.5 GB).

![HarmonyOS 7 home screen on the Honor 30 Pro](mali-kirin990-home.jpg)

## What it needs

* `/dev/mali0` (no `/dev/kgsl-3d0`), kernel 4.19 or newer, 13 GB free space for the container, and enough RAM for 150-odd processes. The Honor 30 Pro has 8 GB and uses about 3 to 4 GB.
* Job-manager fences in `drivers/kbase.h`. The CSF path uses kernel CPU queues, which do not exist on this kernel (`CONFIG_MALI_CSF_SUPPORT=n`). The JM path queues two 72-byte jobs for every fence: `SOFT_EVENT_WAIT (0x205)` on a byte in a 4 KiB SAME_VA buffer, and `SOFT_FENCE_TRIGGER (0x202)` depending on it. The waiting job's `jc` points at the event byte; the trigger job's `jc` points at a `base_fence` with the `STREAM_CREATE` fd, and the kernel writes a real `sync_file` fd back. `kb_done(seq)` calls `SOFT_EVENT_UPDATE` (ioctl 28, 16-byte argument) to wake all events whose sequence is done. On this kernel `STREAM_CREATE` is ioctl 24; the code tries 24 and then 18 for older drivers. Completion records (two 24-byte events per fence) must be read from the kbase fd before an event byte or atom number is reused; otherwise the next `JOB_SUBMIT` blocks. `tests/kbase.cc` passes on the phone (5,000 pairs, 0 lost, about 68 µs a pair).
* PanVK from [soulexit/panvk-kirin990](https://github.com/soulexit/panvk-kirin990), commit `c754a04b12dbe1ba50f825192ed6a70746cd888f`: Mesa 27.0.0-devel `a379b735`, the zenithblue `panvk-kbase-android` base series, patches 0001–0084 and `PANVK_H42_G76_COMPAT=1`. The H42 profile selects full 72-byte job atoms **only** when the kernel's probe picked the 64-byte layout on GPU `0x72110000`, and hides `VK_KHR_swapchain_maintenance1` on that GPU to avoid the rotation crash. Both can be turned off with `PANVK_H42_ATOM72=0` and `PANVK_H42_ROTATION_COMPAT=0`.
* Droidmony's changes on top of that tree are in [`drivers/mali/kirin990.patch`](../drivers/mali/kirin990.patch): the shared `MSH_OHOS` hooks (shader cache under `/dev/msh_shaders`, compression without zlib/zstd, the `ArrayStride 0` tolerance, device-lost logging) and the Mali Bifrost v7 fixes (screen buffers imported without shared caches, intra-batch varying clobber fix for home-screen icon flicker and IME artifacts, JM sync-file fence export via ioctl 24, constant-table and CPU descriptor-copy bounds checks, promoting 2x MSAA to 4x on `arch < 12` to avoid GPU hangs such as in PiliNara, sleeping instead of spinning in `wait-any`, and enabling `PANVK_OVERLAP` by default). `drivers/mali/libc.c` also supplies `__udivti3`, `_Unwind_Backtrace` and `_Unwind_GetIP`, which the Bifrost diagnostics name but HarmonyOS' musl does not export.

## Build

```sh
sh drivers/mali/kirin.sh
```

The script fetches the two sources at the fixed revisions above, applies zenithblue's series, patches 0001–0084 and [`kirin990.patch`](../drivers/mali/kirin990.patch), then builds the shader compiler tools for the host, libdrm and the target driver into `build/vulkan.mali.jm.so`, which is packaged alongside `build/vulkan.mali.so` (CSF, from `drivers/mali/mali.sh`) and loaded automatically by `drivers/vulkan/icd.cc` whenever `/dev/mali0` uses Job Manager.

It needs a Linux build machine (or container) with git, Python 3, meson, ninja, bison, flex, pkg-config, clang and a host LLVM (>= 18) toolchain for `mesa_clc`, `vtn_bindgen2` and `panfrost_compile`. The target compiler **must match** the sysroot's C headers (`tools/sysroot.sh` copies host clang's headers on Linux; the Alpine container on macOS used clang 20 with Alpine clang 20 headers, as clang 23 against clang 20 headers fails in `arm_neon.h`). Set the tools with `SYSROOT`, `LLD`, `MALI_CLANG`, `MALI_CLANGXX` if they are not in the usual places. `MALI_KIRIN_DIR` selects the work directory (default `build/mali-kirin`); it caches downloads and build trees. Remove it to prepare the tree from scratch after changing a patch.

`drivers/mesa/cross.sh` honours `MALI_CLANG` and `MALI_CLANGXX`. On macOS the build was run in an aarch64 Alpine 3.25 container with clang 20 and the same musl/Vulkan sysroot (the container image is not maintained by the project):

```sh
docker run --rm \
  -e DROIDMONY_IGNORE_LOCAL_ENV=1 \
  -e SYSROOT=/tools/sysroot \
  -e MALI_CLANG=/usr/bin/clang-20 -e MALI_CLANGXX=/usr/bin/clang++-20 \
  -e LLD=/usr/bin/ld.lld -e MALI_KIRIN_DIR=/tools/mali-kirin \
  -v "$HOME/droidmony-tools:/tools" -v "$PWD:/repo" \
  alpine-build:3.25-lld \
  sh /repo/drivers/mali/kirin.sh
```

The result is about 24 MB and its only `DT_NEEDED` is `libc.musl-aarch64.so.1`.

## What was tested on 2026-12-29 / 2026-12-30

* Setup guide: language, region, Quick Start skipped, agreements, privacy, WLAN, device protection skipped, HUAWEI ID sign-in, cloud space, wallet skipped, location skipped, enhanced services left off, data import skipped, and "Experience now" led to the home screen.
* Home screen, app icons, widgets, status bar and settings screens render cleanly after fixing the intra-batch varying clobber (which previously caused flickering home-screen icons and IME rendering artifacts); WLAN is connected as `Android Wi-Fi`.
* Browser loads its home content and images; its connection test reports that the network is normal.
* Third-party HAP installs and apps: PiliNara no longer hangs the GPU after promoting 2x MSAA to 4x on `arch < 12`; ZhihuPlus and Xiaoyi open and render normally.
* Camera app starts, opens Android camera device 0 (confirmed with `dumpsys media.camera`) and saves 3072×4096 JPEG photos (two files about 378 KB each in `/storage/media/100/local/files/Photo`). The scene was dark/covered: host camera logs reported `Light: 0` and the test photo had a mean luminance of about 2/255, so the black preview does not show whether rendering the preview works.
* Huawei Video loads its home page and a detail/player page. The audio stream opens at 48000 Hz, 2 channels with zero underruns (`ran dry 0 times, Android 0 times`).
* Lock screen and sleep screen work. After the guest screen sleeps, Droidmony shows its own sleep screen with a slider; dragging it wakes HarmonyOS to the lock screen, and an upward swipe unlocks to the home screen. The guest's screen timeout was left at 30 seconds.
* Rotation by actually turning the phone was not tested. A first check under 0.2.0 that forced only Android's display rotation while the phone stood still drew the browser page sideways in landscape and landed on another home page after returning to portrait; the accelerometer still reported the upright posture, so that is not a valid test of Droidmony's sensor-driven turning. Hiding `VK_KHR_swapchain_maintenance1` remains in place to avoid the old rotation crash.
* Long run: a guest left running without interaction for about 7 hours stayed alive (its hilog archives kept being written until it was stopped by hand; the Android process had not been killed). The 0 FPS and unresponsive-looking screen seen at the end were the asleep screen and Droidmony's wake slider, not dead guest processes.

## Installing on a Huawei phone

Installing an APK through ADB on HarmonyOS 4.2 triggers Huawei's ICP / AppGallery password check. For test builds the working route was: in Developer options turn off "Monitor ADB installs" (`监控 ADB 安装应用`), then `adb install -r -d -t app.apk`. Then enable Droidmony's two limits in Setup (`无限制` for battery and child processes) — through ADB, `dumpsys deviceidle whitelist +moe.n4tsu.ash`, `settings put global settings_enable_monitor_phantom_procs false`, and `device_config put activity_manager max_phantom_processes 2147483647` (with `device_config set_sync_disabled_for_tests persistent`).

## Still to try

* Sound heard by ear, real video playback, HAP installs and other apps.
* Rotation with the phone physically turned under Droidmony 0.2.0; root-cause the `VK_KHR_swapchain_maintenance1`/WSI issue instead of hiding the extension.
* Other Kirin 990 models (P40, Mate 30, ...) and other kbase JM phones; other Mali generations (G57/G72/G78, ...) with the new soft-event fences.
* Keep the shared `drivers/kbase.h` tests running on CSF phones.
