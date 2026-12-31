# Work of others

Droidmony itself is under the [AGPL-3.0](LICENSE). What is listed here keeps its own licence, and so do the changes to it: `chip/msh.patch` is Apache 2.0, `drivers/mesa/mesa.patch` MIT.

The app shows the full list with all texts under Settings › Licenses, from `app/src/main/assets/licenses/`.

| What | Where | Licence |
|---|---|---|
| OpenHarmony: interface headers of the audio driver | `drivers/audio/audio_vdi/` | Apache 2.0, Copyright (c) Huawei Device Co., Ltd. |
| OpenHarmony: declarations of the vibrator driver's interface | `drivers/vibrator/vibrator.cc` | Apache 2.0, Copyright (c) Huawei Device Co., Ltd. |
| OpenHarmony: HUKS, PIN and user authentication drivers. Fetched when building, changed by `chip/msh.patch`; the results are in the app | `chip/` | Apache 2.0 |
| OpenHarmony: HDF's `hdi-gen` and the bounds checking functions, fetched when building; a tool and headers for the row above | `chip/gen.sh` | BSD 3-Clause; Mulan PSL v2 |
| OpenHarmony: how fast the pointer moves (`etc/pointer_motion_acceleration_config.json` of `multimodalinput_input`, commit `765943786`); `MouseDynamic` is changed | `overlay/multimodalinput/` | Apache 2.0, Copyright (c) Huawei Device Co., Ltd. |
| LLVM's libc++ 15.0.7, headers, fetched when building | `chip/fetch.sh` | Apache 2.0 with LLVM exceptions |
| Mesa 27.0.0-devel (Turnip, zink, EGL). Built from a checkout, changed by `drivers/mesa/mesa.patch`; the results are in the app | `drivers/mesa/` | MIT; some files BSD, Boost or CC0: `app/src/main/assets/licenses/mesa.txt` |
| [radv-xclipse](https://github.com/JimVulkan/radv-xclipse) v2.0.0, commit `27c7d7cb80bbba45b195c83b0cf7065bb415f9f7`, Mesa RADV with JimVulkan's changes; libdrm 2.4.133 fetched and linked statically | `drivers/xclipse/` | MIT and other Mesa component licences; notices and copyright: `app/src/main/assets/licenses/radv-xclipse.txt` |
| Mesa 26.3.0-devel (PanVK), with the patches of panvk-kbase-android, both fetched when building; the result is in the app | `drivers/mali/` | MIT, Copyright (c) Abhay Byte, XclipseTools and the contributors of panvk-kbase-android; the declarations of Arm's kernel driver in them GPL 2.0 with the syscall note, Copyright (c) ARM Limited: `app/src/main/assets/licenses/mesa.txt` |
| Mesa 27.0.0-devel (`a379b735`) with [soulexit's PanVK patches for Mali-G76 / Kirin 990](https://github.com/soulexit/panvk-kirin990), fetched when building the Job Manager Mali driver (`drivers/mali/kirin.sh`, `build/vulkan.mali.jm.so`); changed by `drivers/mali/kirin990.patch`; the result is in the app | `drivers/mali/` | MIT, Copyright (c) soulexit, Abhay Byte, XclipseTools and the contributors of panvk-kbase-android; some files BSD; declarations of Arm's kernel driver GPL 2.0 with the syscall note, Copyright (c) ARM Limited: `app/src/main/assets/licenses/mesa.txt` |
| Material Symbols, the icons | `app/src/main/res/drawable/` | Apache 2.0, Google |
| The Android robot, changed: the app's icon | `app/src/main/res/drawable/front.xml`, `docs/header.svg`, `docs/social.svg` and `.png` | CC BY 3.0, Google |
| HarmonyOS Sans, the lettering in the header and the preview (outlines; the font itself is not included) | `docs/header.svg`, `docs/social.svg` and `.png` | HarmonyOS Sans Fonts License Agreement, Huawei Device Co., Ltd. |
| Headers of musl, Linux (Adreno's and Mali's drivers among them), Vulkan, GCC's libstdc++, zlib and zstd | `tools/sysroot.sh` | MIT; GPL 2.0 with the syscall note; Apache 2.0; GPL 3.0 with the runtime library exception; Zlib; BSD 3-Clause |
| GCC libstdc++ runtime object used by Xclipse RADV | `drivers/xclipse/` | GPL 3.0 with the GCC runtime library exception: `app/src/main/assets/licenses/gpl-3.0-gcc-exception.txt` |
| Jetpack Compose, AndroidX, Kotlin and what they bring | Gradle | Apache 2.0 |
| Shizuku-API 13.1.5 | Gradle | MIT, Copyright (c) 2021 RikkaApps: `app/src/main/assets/licenses/shizuku-api.txt` |
| Gradle Wrapper | `gradle/wrapper/` | Apache 2.0 |

Nothing in this repository comes from a HUAWEI firmware.
