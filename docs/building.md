# Building

[简体中文](building.zh.md)

Works on a Mac, and on Ubuntu 24.04: that is how GitHub builds every change (`.github/actions/parts/action.yml` has the packages it needs).

**Needed:** clang, LLVM's linker (Rust's `rust-lld` or the NDK's `ld.lld`), `glslangValidator`, Python 3, JDK 21, the Android SDK (platform 37) and NDK, Docker. For Mesa also meson, ninja, bison 3 (macOS' own is too old), flex, and Python 3.10 or later with mako and pyyaml (without them meson says that Python itself is missing). Paths that differ go into `local.env` (not in git), see the head of `tools/env.sh`.

Once:

1. `sh tools/sysroot.sh` puts the headers and matching AArch64 libstdc++ archive for HarmonyOS' side into `build/sysroot`. Running it again upgrades an older sysroot missing the archive without replacing the headers; if the Alpine GCC version has changed it asks for a fresh sysroot instead.
2. `MESA=GIT_CHECKOUT sh drivers/mesa/mesa.sh` builds Turnip and OpenGL ES (`build/vulkan.tu.so`, `build/gles`). The commit is named in the script.
3. `sh drivers/mali/mali.sh` and `sh drivers/mali/kirin.sh` fetch Mesa and the patches for Arm's kernel driver at fixed commits and build both PanVK drivers (`build/vulkan.mali.so` for CSF GPUs and `build/vulkan.mali.jm.so` for Job Manager GPUs such as Kirin 990 / Mali-G76 on HarmonyOS 4.2). On Linux only; the packages they need are in `.github/actions/parts/action.yml` (see [Kirin 990 notes](kirin990.md) for a Docker invocation on macOS). Inside a container that should ignore a workstation's `local.env`, set `DROIDMONY_IGNORE_LOCAL_ENV=1`.
4. `sh drivers/xclipse/xclipse.sh` fetches the pinned Xclipse RADV fork and libdrm and builds `build/vulkan.xclipse.so`. It needs git, pkg-config, Rust's `rust-lld` and `rust-objcopy` (or set `OBJCOPY` to LLVM's objcopy), the Mesa build tools above, the matching AArch64 `build/sysroot/lib/libstdc++.a`, and the HarmonyOS Vulkan extension headers under `build/sysroot/vulkan/vulkan` from step 1. Network access is needed on the first build.
5. `sh chip/build.sh` fetches OpenHarmony's sources and builds the security chip (`build/chip`). The commits are in `chip/sources.txt`; `REF=master` takes the newest instead. No firmware is needed: the names of HarmonyOS' functions in `chip/names.txt` are enough for the linker.

Then:

* `sh build.sh all` builds runtime, drivers, Android's side and the app, runs the tests, and leaves `build/droidmony.apk`.
* `sh build.sh` is enough when only `app/`, `shared/`, `overlay/` or `tools/` changed.

`VARIANT=debug sh build.sh` makes one whose files `adb shell run-as moe.n4tsu.ash` can read. Do not give that one to others.

**The key.** The first build makes `build/debug.jks`. Another one is named by `DROIDMONY_KEY`, `DROIDMONY_KEY_ALIAS` and `DROIDMONY_KEY_PASS_FILE`, a file with nothing but the passphrase; `VARIANT=debug` never uses it. Android accepts an update only with the same key; with another one the app has to be removed first, and every container goes with it. How a release is made: [releasing.md](releasing.md).

**Droidmony Tools**, the app for HarmonyOS in `harmony/`, is compiled by DevEco Studio, which GitHub does not have. So what it compiles lies in the repository, as `tools/inside.zip`, and `build.sh` makes the package from it, with the version name and code of Droidmony itself. After a change in `harmony/` run `sh harmony/build.sh` and commit `tools/inside.zip` with it. Until then GitHub builds the app without Droidmony Tools and says so; a release stops.

The same sources give the same file with the same DevEco Studio, so everybody can check it. In a pull request of somebody else the file is not taken over but compiled anew.

## Tests
* `sh tests/display.sh` uses the NDK and adb to test display registration, buffer allocation and frame fences on an Android phone. It needs no firmware or installed app. The Android handler acknowledges the frame without a visible surface, so this checks the display protocol only.
* `./gradlew :shared:jvmTest` (part of `build.sh`). `DROIDMONY_SIGNER=hap-sign-tool.jar` also checks signed HAPs with OpenHarmony's own tool, `DROIDMONY_HAP=FILE` with a real package.
* `sh tools/try.sh UPDATE.zip DIR` makes a HarmonyOS out of an update package on the computer, with the code that runs on the phone.
* `sh tools/licenses.sh` after changing a dependency: is every library on the app's page of licences?
* `tests/` holds small programs for the runtime, each with its use in its head.
* After `sh drivers/build.sh`, run `sh tests/blur.sh` and copy `build/tests/blur` into the running guest. Run it there to check the HPS descriptor set limit, scaling, both blur axes and reuse of larger work images. The timings include queue submission and waiting for the GPU, excluding upload and readback.
* Xclipse is experimental and needs on-device validation: check that Android exposes an accessible SGPU amdgpu render node at `/dev/dri/renderD128`, start a guest, inspect logs for RADV selection and Vulkan errors, and exercise the home screen, rotation and GPU apps. Display presentation is synchronous; check responsiveness and frame pacing as well as rendering. Build the phone test from `tests/mali.cc` as described in its header, naming the output `phone-test`. With it and its musl loader on the device, place `vulkan.xclipse.so` alongside and run `LD_LIBRARY_PATH=. ./ld-musl-aarch64.so.1 ./phone-test --xclipse [N]` (omit `[N]` or replace it with a frame count). A successful build alone does not establish device support.

## Folders
| Folder | What |
|---|---|
| `app/` | the Android app: pages, the screen HarmonyOS runs in, recovery |
| `shared/` | the app's logic without Android (firmware, containers, HAP signing), with tests |
| `native/` | Android's side of screen, sound, video, camera and terminal; reader of firmware images |
| `runtime/` | the kernel's parts: system calls, binder, paths, devices, network |
| `drivers/` | HarmonyOS' side of the hardware, and the patch for Mesa |
| `protocol/` | what `native/` and `drivers/` say to each other |
| `chip/` | the security chip as software |
| `harmony/` | Droidmony Tools, the app for HarmonyOS |
| `overlay/` | files laid over a firmware's |
