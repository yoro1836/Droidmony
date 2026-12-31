# How Droidmony works
State 2026-12-28. On a Galaxy S26 (SM8850, Adreno 840, Android 17, kernel 6.12, 4 KB pages) HarmonyOS of the Pura 70 Pro+ runs inside an ordinary app (target SDK 36): no root, no VM, no rights of `adb`. The setup guide has been gone through; the home screen, touch, sound, Wi-Fi, the SIM's state, web pages, the gallery and the camera (photos and films with sound) work. About 125-150 processes of HarmonyOS run in the app. On a Xiaomi 14 Ultra (SM8650, Adreno 750, Android 16, 1440x3200) the same build starts and shows the first page of the setup guide; nothing beyond that has been tried there.

## How it works
The method is the one iDroid (github.com/tiann/iDroid) made known for Android on Android: the system's programs run as ordinary processes on the phone's CPU, and a runtime inside each of them plays the parts of the kernel an app may not use.

| Part | File | What it does |
|---|---|---|
| Start of a program | `runtime/main.cc` | maps program and C library, builds the stack, enters it. Every `exec` starts the runtime again with the program as argument |
| Calls | `shared/.../Firmware.kt`, `runtime/entry.S`, `runtime/sys.cc` | system call sites in HarmonyOS' C library whose answer has to be ours are rewritten to call the runtime; the others stay as they are and cost nothing extra |
| Net under it | `runtime/filter.cc` | seccomp catches the same calls made from any other place and answers them in a signal handler |
| Binder, tokens | `runtime/binder.cc` | HarmonyOS' own service manager needs its own binder. Queues and buffers are in shared memory, a message is copied once, threads sleep on futexes, files travel over a socket, a dead process is noticed by a helper (`msh -d`) |
| Devices, SELinux | `runtime/dev.cc` | ashmem on memfd; SELinux answers "on" and refuses nothing, labels are kept but not enforced |
| Paths, users, sockets | `runtime/sys.cc` | "/" is a folder; every process has its own table of mounts, so an app of HarmonyOS sees its sandbox; uids are remembered, not real; socket files become names without files |
| Network | `runtime/net.cc`, `app/src/main/java/moe/n4tsu/ash/Net.java` | netlink and interface calls are played by the runtime from what Android reports. The packets are ordinary sockets of the app |
| Wi-Fi | `drivers/wifi/` | a chip and a `wpa_supplicant` of our own: one network is on the air, the one Android is on, and the login has been done already. HarmonyOS joins it by itself. The interfaces for Wi-Fi Direct (`p2p0`, `chba0`) can be set up but find nobody |
| SIM | `drivers/sim/ril.cc` | a modem library of our own: operator, strength and kind of network as Android reports them, the network's time zone; mobile data is `rmnet0` |
| Screen, touch, sound, video | `drivers/`, `native/`, `protocol/` | HarmonyOS' allocator, composer, sound and codec drivers are ours and talk to the app: pictures are handed to Android's compositor without a copy, sound goes to AAudio, video is decoded by MediaCodec |
| GPU | `drivers/vulkan/icd.cc`, `drivers/gpu.h`, `drivers/mesa/` | Turnip on `/dev/kgsl-3d0`, PanVK on `/dev/mali0`, or experimental Xclipse RADV on an amdgpu render node, behind a front that adds what HarmonyOS asks of Vulkan |

**Protection of the phone:** programs of HarmonyOS can signal only processes of this runtime; nothing is written to the real `/proc/sys` or `/sys`; `reboot` only ends or restarts HarmonyOS, mounts are kept per process inside the runtime, namespaces do nothing. `madvise` is called from a page that belongs to no file (`runtime/sys.cc`): Android kernels from before autumn 2025 crash, and restart the phone, when a library's last pages are given back by code from a file whose path is longer than 63 letters, as all in a container are. HarmonyOS 7.0.0.130 does that at its start.

**Permissions the app asks for:** INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE, READ_BASIC_PHONE_STATE, camera and microphone when they are used, and location, without which Android does not tell the name of the Wi-Fi. If location is refused, the network is shown under a stand-in name.

**Who goes first** (`runtime/sys.cc`). Huawei's kernel holds back what is not seen by groups and gives the sound real time. Android leaves an app only nice values. init gives -20 to a dozen services and to appspawn, from which every app inherits it, so during the start advertising and push went before the home screen. Now a service that asks for less than -15 gets -5, an app begins at 0 and keeps what it asks for itself, and a driver's thread that is refused real time gets -15. Some Androids hold an app that is just starting to the larger cores, and all it starts stays there (on the Xiaomi 14 Ultra five of eight); the runtime takes all of them back.

**Labels of files.** init labels everything in `/data` anew at each start unless a folder carries the hash of the rules it was labelled by (`security.sehash`). It is kept as `user.msh.sehash`; without it the start spent 20 seconds of one core on matching patterns.

**Sound** (`protocol/pcm.h`, `native/screen.cc`). HarmonyOS' driver writes parts of 20 ms into shared memory, AAudio's callback takes them out. The stream is opened for low latency: otherwise a phone may choose the way made for saving power, which on the Xiaomi 14 Ultra takes 80 ms at once and is 150 ms long. That was more than lay ready, so each callback ran dry. Three parts lie ready; each time it runs dry one more, after a quiet minute one less. The log says at the end of each stream how often it ran dry.

## Containers
Each container is a folder of its own in the app's files (`files/ID`: the firmware's files, HarmonyOS' data, its recovery program, its security chip's secrets) with its settings in `files/devices/ID.conf`. `Firmware.kt` makes it out of an update package: the images are read without mounting them (`native/image.cc`), Droidmony's own files (`tools/stage.sh`) are laid over them, the system calls of the C library are rewritten. The serial number is made up ("DRMY" and twelve characters); HarmonyOS makes its device number from it, so a change can end a login.

**What a container is made of, and upgrades** (`Upgrade.kt`, `Firmware.overlay`). `files/ID/container` records when, by which Droidmony, how and from which package a container was made, on which Android and kernel, and every upgrade since; the app shows it under "About this container". Beside it `laid` lists Droidmony's own files in the container, and `original/` keeps the firmware's files that they cover or that were changed.
Before a start two things are compared with the app:
* the hash of the archive with Droidmony's files (`msh.bin`). If it differs they are laid again, the C library is rewritten from its original for the runtime of today, files that are no longer brought give their place back. Nothing has to be written for this when a driver, a service or the runtime changes;
* the `level`: how a container is built. A change that the first point does not cover (another place for data, a conversion) becomes a new step at the end of `Upgrade.steps`. Steps run in order, each once, and must stand being repeated after a break; one that was in a release is never changed.
A container that shares another's system files is upgraded after that one. Files the user has changed stay; "back to the original" then gives the new file. If an upgrade fails HarmonyOS is not started, the reason is shown, and the next start tries again. A container of a newer Droidmony is refused. Apps, data and the security chip's secrets are not touched.
An upgrade begins five seconds after it is announced; a tap in that time calls it off, and then nothing is changed and HarmonyOS is not started. The sums of Droidmony's files in the container are taken before and after, and what differs is kept in `files/ID/changes/N` for the N-th upgrade: "About this container" shows it when an upgrade is tapped.

**The start, and why it fails** (`Startup.kt`, `Monitor.kt`). HarmonyOS' init writes to the kernel's log which services it starts, which have ended and how, and which of its milestones (`bootevent.*`, 19 on the Pura) are reached. From that come the percentage and the name of the service started last, in the overlay, the notification and the container's page. A start is given up only for an error, never for the time it takes:
* the GPU driver does not know the GPU (its log), or no supported GPU is detected;
* a service without which there is no picture has crashed, was started again and has crashed again;
* such a service was killed three times from outside, which is Android's limit on processes;
* init or the runtime's helper has ended.

Then all of it is stopped, and the screen shows the cause with what the system wrote about it. Once the lock screen or the home screen stands, the start is over and none of this applies.
HarmonyOS draws only when it is told that the screen begins a new picture. During the start it is told so 30 times a second even if nobody looks at its screen; without that the start stood still at the first picture until the screen was opened. Afterwards an unseen HarmonyOS gets no beat and draws nothing.

**The frame rate** (`Rate.kt`, `Overlay.kt`). With every picture `screen.cc` stores one number, the time and the count of the picture. The plate over HarmonyOS reads it ten times a second and reckons from picture to picture; it draws only when the number has changed, and does not read at all while it is hidden. Everything else on it is measured once a second.

**Three fingers** (`Swipe.kt`, `Main.java`). Whether a touch is the gesture for the menu is decided for the whole window, before HarmonyOS or any view has it. HarmonyOS' input service takes only fingers that come, move and go; a cancelled touch (libinput's `TOUCH_CANCEL`, which a palm gives) is dropped there, and the finger then counts as pressed for good. So the fingers are kept first: in the upper part of the screen (on its side: the left part) one that comes down waits up to 90 ms for the next. As soon as it moves, is lifted or stays alone, HarmonyOS gets it with everything that was kept. If three come and swipe, HarmonyOS never hears of them; if they do something else, they are given as they came. Fingers that were put down so slowly that HarmonyOS already has them leave it by a step away, back to where they came down, a short rest and up: no tap, no long press, and nothing stays scrolled.

**Logs** (`Journal.kt`, `LogsPage.kt`). Each start writes the kernel's, init's, the runtime's and its helper's log to `run/`; the eight starts before are in `run/before.N`, with what Android's log had of Droidmony then. HarmonyOS' own log (hilog) is read from it while it runs and saved when it is switched off from Droidmony; written to a file all the time only on request, as that costs power. "Save all logs" puts all of it, the crash reports and the container's record into one zip, without settings or data.

**Updates of the app** (`Updates.kt`, `Release.kt`). At each start of the app, unless that is switched off in the settings, GitHub is asked for the list of releases; the question says nothing about the phone or the user. A newer version is told of once in a notification, and its text is shown in the app. Droidmony does not install it: the button opens the APK's address in the browser.

**Drivers.** Each of HarmonyOS' driver hosts has a number, and every firmware counts them differently. `Firmware.kt` reads the numbers from the firmware's list into Droidmony's own (`init.msh.cfg`); a host the firmware does not know is left out. The files that name the Vulkan drivers for HUAWEI's GPUs are put aside, so that only Droidmony's is loaded.

## What HarmonyOS takes the machine for
One firmware is for several models; each has a folder in `sys_prod/variant/hw_oem` with its name, number, themes and wallpaper. A Huawei boot loader names the model, the country and the serial number on the kernel's command line (`devmodel`, `certifiedModel`, `vendorcountry`, `oemSn`, `ohos.boot.sn`), and so does Droidmony (`Identity.cmdline`); without them HarmonyOS falls back to a "factory" model called `ohos`. The line must not end with one of these values: init takes the line's end for a part of it and throws the value away.
What the user changes goes into `/proc/dsmm/dsl`, a file of parameters that init reads before the firmware's own: of a `const.` parameter the first value counts. The firmware's file is no longer touched. The build number has parts for two packages that are not in the firmware's file; `compose_package_content.xml` says that they are not there.

## The app's pages
Written in Compose (Material 3 Expressive) with the shared logic in `shared/`. The texts are Android's own string resources, one file for each language (`res/values*/strings.xml`, [translating.md](translating.md)); `shared/` holds none, and `Words.kt` says what its things are called. Beside starting and stopping they show:
* **the live picture** in the device's frame: the page's surface is handed to HarmonyOS' process, which draws into it directly, at most 30 pictures a second and only while HarmonyOS' own window is not seen. Asleep or switched off: the last picture, in grey (`devices/ID.jpg`);
* **the chip's temperature and the power** taken from Android's sensors and battery; while the phone is charged the consumption cannot be known and is not shown;
* **the sleep screen** (`Asleep.kt`): a slider that presses HarmonyOS' power button.
Unsigned HAPs are signed on the phone (`Signer.kt`: HAP signature version 3 and the code signature with its fs-verity tree).

## The computer's HarmonyOS on the phone
The same runtime also runs the firmware of the MateBook Pro. It logs in to the desktop with its windows, HiShell, browser (WebGL included), camera and sound. What it needed beside the phone's:
* device hosts without hardware are left out (`Firmware.kt`), libraries for OpenCL are stubs;
* the 4.7 GB language model under `/sys_prod/variant/region_comm/china/ai_model/llm` is not copied;
* **desktop scaling** (`Panel.kt`, `Main.java`, `SystemPage.kt`): the default desktop space (`pc.size=auto`) keeps the 600 dp height on phones and scales proportionally to physical PPI on large high-resolution tablets so HarmonyOS PC renders at native physical proportions instead of clamping at 640 dpi.
* **Droidmony's own keyboard** (`Board.kt` says what the keys do, `Keys.kt` draws them) comes from the three-finger menu, for the setup guide and wherever HarmonyOS shows none, as on a computer, where its input app (Celia Keyboard) has only a bar for outside keyboards: a computer's keys with Esc, Ctrl, Alt, Win, Fn and arrows, a smaller one on an upright screen. HarmonyOS takes it for a keyboard by cable, so while it is there HarmonyOS keeps its own off the screen. Its bar moves it, its frame and corners change its size (`Pane.kt`); both are kept, for the upright screen and for the one on its side. Tried in an emulator without HarmonyOS only;
* An outside keyboard and mouse were tried with made-up input only.

## What follows the phone
Time and time zone, battery and charging, Wi-Fi and mobile network with the arrows for traffic and the speed, both SIMs. All of it is read from Android's ordinary interfaces and changes while HarmonyOS runs; a second SIM needs no further permission.

**Volume.** The volume keys go to HarmonyOS, which shows its own bar and keeps its own volume; Android's media volume is only the upper limit. The switch in Droidmony gives the keys back to Android.

**Brightness.** HarmonyOS always takes over Android's: the app writes it to `/dev/msh/brightness`, and `msh_follow` sets it in HarmonyOS. HarmonyOS' own slider changes only the brightness of Droidmony's window, so Android's setting stays as it is and no permission is needed; that lasts until Android's brightness changes again. What HarmonyOS asks of its panel comes through the composer (`D_LIGHT`), also while it follows Android; `Glow.kt` tells the two apart.

## Power, recovery, developer options
* Restart and power off in HarmonyOS' menu work. "Power off" would first try to hibernate, which takes 10 s and fails, so both hibernation settings are switched off.
* **Recovery** is the firmware's own program (`/bin/updater`), as an ordinary process: `app/src/main/java/moe/n4tsu/ash/Recovery.java` starts it, `drivers/recovery/shim.cc` is what it finds instead of screen, touch panel and partitions. Ways in: hold volume up for a second while HarmonyOS starts, "Start recovery" in Droidmony, or HarmonyOS itself (its note in misc: the command at 0, options from byte 64). A factory reset wants "yes" typed.
* Genuine, from the firmware: logo, boot video, recovery, progress of a reset, the page of an update. Ours: the page shown while HarmonyOS' screen sleeps, a plain menu if the recovery program is not installed, error texts, Droidmony's own pages.
* An update applied from inside ends on the genuine page "Update failed" (tried with a made-up package); a real one has not been tried, and the recovery's online buttons do not work.
* Developer options: the mode is kept by `chip/teec.c`. Use wireless debugging, there is no USB for HarmonyOS here; a session of `hdc` has not been tried.

## The GPU
* **Selection** (`drivers/gpu.h`): the front tries accessible KGSL, then Mali; only when both legacy nodes are absent does an accessible `/dev/dri/renderD128` reporting `amdgpu` select experimental Xclipse RADV. Xclipse presentation is synchronous and still needs on-device validation.
* **Mali** (`drivers/mali/`): PanVK on `/dev/mali0`. Tried on a Xiaomi 15T Pro (MT6991, Immortalis-G925, Android 17, kernel 6.6) and on an Honor 30 Pro (EBG-AN00, Kirin 990 5G, Mali-G76 MP16, HarmonyOS 4.2 / Android 12, kernel 5.10.43, kbase JM 11.38). What was different there:
  * On the G925 the display's fences come from the driver's kernel queues (`drivers/kbase.h`), 0.14 ms for a pair (`tests/kbase.cc`). The G76's kernel has no such queues: each fence queues a soft-event wait and a soft-fence trigger as two 72-byte jobs, and `KBASE_IOCTL_SOFT_EVENT_UPDATE` wakes them when Android has shown the frame. `tests/kbase.cc` passes on both phones.
  * Huawei's kbase on the Honor 30 Pro rejects 64-byte job atoms for real work; it needs 72-byte atoms (with `seq_nr`). It also crashed when rotating HarmonyOS while `VK_KHR_swapchain_maintenance1` was offered. Both workarounds are limited to this GPU (`0x72110000`) and come from [soulexit's PanVK work](https://github.com/soulexit/panvk-kirin990). `drivers/mali/kirin990.patch` adds Bifrost v7 fixes on top (intra-batch varying clobber, 2x→4x MSAA promotion on `arch < 12`, JM fence export via ioctl 24, sleep in wait-any, and `PANVK_OVERLAP`). See [Kirin 990 notes](kirin990.md).
  * MediaTek's allocator puts two files of its own before the picture's memory; the first one is not it (`native/screen.cc`).
  * Its memory may be uncached, and one atomic operation in it (the lock of the table behind a picture) ended in an SError and a kernel panic: the whole phone restarted. No atomics in the memory of pictures, and Mali phones ask for cached buffers.
  * HarmonyOS' C library has no `pthread_cancel`; a driver that names it is not loaded (`drivers/mali/libc.c`).
  * A shader of HarmonyOS reads a constant table out of range; `drivers/mali/mali.patch` keeps the read inside.
  * What moved showed pieces of the picture before, 16 pixels wide: a line of a cache, 64 bytes. The kernel driver lets every import share caches with the CPU, and the display reads memory only. Buffers for the screen are imported without that. In 60 pictures of a panel being dragged a count found 14088 such places before and 195 after, up to 3473 and 5 in one picture; the rest are letters that the count takes for them.
  * PanVK waits for fences from outside in `vkQueueSubmit`, on the CPU. Pictures a second while scrolling: 119 in the settings, 101 between the pages of the home screen, on a screen of 120 Hz.
* `vulkan.msh.so` (the front): buffers and fences of HarmonyOS as dma-bufs and sync files, swapchain images, formats.
* **Order of overlapping triangles.** DDGR (HarmonyOS' renderer) counts the edges of its paths by reading the pixel it draws over. Huawei's GPU keeps their order by itself; Turnip is asked for it by the front, for every shader that reads its target.
* **Copies without a width.** For the small versions of a picture DDGR halves the sides until both are 0, where Vulkan stops at 1: 150 x 1250 becomes 0 x 4 at the ninth step. Turnip counts the last column as 0 - 1, and the GPU writes 16384 pixels a row far behind the picture, hangs and takes HarmonyOS' screen with it. Moving the list of alarms in the clock did it, with old and new Mesa alike. The front makes such a side 1 (`vkCmdBlitImage` in `drivers/vulkan/icd.cc`).
* **Display fences.** When a KGSL kernel rejects timeline creation as unsupported, `drivers/link.h` uses a sync source. Layers of the same frame share a fence. Android's `D_DONE` signals that frame and any earlier ones still waiting. This works on a Xiaomi Mi 10 (Adreno 650, kernel 4.19).
* **Frosted glass** is drawn with a blur built into Huawei's GPU (HPS). `drivers/vulkan/blur.h` does it with four small shaders. They use descriptor set 5 to stay clear of HarmonyOS’ own sets, or set 3 when the driver exposes only four or five sets. Using set 5 on the Adreno 650 left repeated tiles in blurred panels. HarmonyOS may have bound something of its own to set 3, so the front binds it again after each blur (`drivers/vulkan/sets.h`).
* The glass material library is looked up by a name without a leading slash; such names count from the root of HarmonyOS.
* **Clock floor**: interface work is short bursts and the kernel's governor left the GPU at its lowest clock. While there is work, Turnip asks for at least 45 % of the highest one (`/vendor/etc/gpu_floor`).
* **Pace**: every picture gets a refresh of its own; fences handed out are closed again (without that the display driver ran out of file numbers after some minutes).
* `TU_DEBUG_FILE` in the environment (`overlay/vendor_etc/init.msh.cfg`) names a file whose words switch Turnip's debug flags while HarmonyOS runs.

* **Flicker of what moves** (glass of a pressed button, sliders): with tiles in the GPU's own memory, a drawing that reads what the drawing before it wrote got old pixels now and then. Turnip's light barrier for this (`SUBPASS_SLICE_FENCE`) is not enough on the Adreno 840; the patch waits for idle and cleans the caches instead.
* **Missing blocks on the Adreno 740.** A register of the whole GPU (`TPL1_DBG_ECO_CNTL1`) has a bit that says how compressed pictures are read. Turnip leaves it off on the 740, but Android's driver for this GPU sets it on some phones (seen: V@0676.71 on a Sony SOG10). The two then changed it under each other, and windows and icons lost blocks for single frames. Before HarmonyOS starts, `native/gpu.cc` lets Android's driver draw once, reads the value from the commands it wrote, and `Gpu.kt` passes it to Turnip in `FD_DEV_FEATURES`.
* **Black screen in Flutter's apps.** Flutter's renderer, Impeller, waits twice for the semaphore of a picture it has got from the window: before it draws, and again before it shows the picture. Vulkan allows only the first wait; Huawei's driver lets the second pass. Turnip gave the kernel a wait without a target, the kernel refused it (`VK_ERROR_DEVICE_LOST`), no picture was handed back, and soon the window had none left (`RequestBuffer failed: 40601000`). A semaphore that is used up now counts as nothing to wait for; the work before it on the same queue has waited already. The front leaves out the second wait too, before any driver sees it, so PanVK is spared it as well (not tried on a Mali yet).

  How sure that is: with tiles forced and the light barrier, 365 to 538 pictures of 7 s were counted as flicker; with each of three stronger waits, none, at the same 118 pictures a second. That counter also took scrolling for flicker (corrected since, the films were not kept), so the numbers alone prove little; frame by frame the old films showed the glass of the pressed button alternating between right, white and missing. With the fix the user of the phone saw the control centre without flicker. A film of old against new way with the corrected counter is missing, and so is a test whether waiting for idle alone (`slice_wait`) would do.

* **Missing backgrounds.** Two causes. The front's blur put its own push constants over those of the drawing around it: they are put back now. And on the Adreno 840 a texture picked out of a bindless array by a push constant was the wrong one now and then if the shader's preamble had prefetched its descriptor; a button of the gallery lost its background in anything from a few per cent to all of the pictures (408 of 408 in one start). Without the prefetch: 0 of about 3300, over two starts. Turnip no longer prefetches descriptors on a8xx.
* **Pixel formats** from 34 on: 34 is RGBA_1010102, 35 and 36 are P010, 37 RAW10, 38 a blob, 39 RGBA16F, 40 and 41 Y8 and Y16 (`buffer_common.h`). msh had all of them one too high; the screen stood still as soon as a photo was opened, because HarmonyOS changes to 34 for HDR.
* **HDR** (a switch of the container, off at first: on the panel it has not been judged by eye yet). For HDR HarmonyOS draws everything ordinary darker and tells the composer by how much with every picture (`SDRBrightnessRatio`); `drivers/display/composer.cc` hands that to the app, which gives it to Android as extended range brightness (Android 14 on). Without that the whole screen looked grey.
* **Compressed pictures (ASTC)** are allocated as one row of bytes, millions of them "wide" (format 38). The allocator refused more than 65536, and the animated wallpaper stayed black.
* **Glass**: Huawei gives every model a level (`const.hds.immersive_material_level`, 0 is the full one, the Pura 70 has 1). The container's setting puts another in its place; full is the default. Speed on the Galaxy S26 was the same (115 to 120 pictures a second while dragging).
* **OpenGL ES** for the web engine is Mesa's zink on top of the same Vulkan driver.

## Camera and films
* `drivers/camera/camera.cc` is HarmonyOS' camera driver, `native/camera.cc` takes the pictures with Android's Camera2: ultra wide, wide, telephoto and front, 10x to 100x by cutting out the middle.
* The colours are Droidmony's own look in the style of XMAGE, not Huawei's processing. Portrait, night and pro mode take the same pictures as photo mode; sizes the phone does not have are scaled.
* **Colour styles** (`drivers/camera/style.h`): the styles of HUAWEI's camera app (original, vivid, bright, black and white, nature, film, cinema, anime) with their sliders for warmth, saturation and tone. Tables, networks and rules are read from the firmware (`/chip_prod/etc/camera/cnnmodel/xtcode`, `libXTcode.so`) when a style is chosen. The CPU runs the networks, about 35 ms every three seconds on a Snapdragon 8 Gen 3. Not told to them: how bright the scene is and where faces are.
* Films are encoded by the phone's chip (`drivers/video/omx.cc`, MediaCodec), sound comes from AAudio's microphone. HDR films are ordinary pictures placed in HLG (BT.2408), not more light. HarmonyOS gives the times of the pictures in nanoseconds from the start of the film; taken for microseconds they made the encoder spend 220 instead of 34 Mbit/s.

## What is not real
* **Security chip**: software (`chip/`). The attestation is signed by our own CA, "msh software attestation (not a Huawei device)". Its secrets are in `root/dev/msh_tee`; whoever can read the app's files can read them. Until 7.0.0.107 HarmonyOS asks a driver about PINs (`user_auth_host`); from 7.0.0.130 on its service `useriam` asks the chip's program directly, through `libteec.so`. Both reach the same engine: `chip/teec.c` passes the service's requests on to `chip/user_auth_tee.cpp`.
* **AppGallery** asks the security chip for a certificate that Huawei puts into its own devices. There is none here, so its downloads fail ([details](appgallery.md)); signing in with a HUAWEI ID and Cloud work.
* **Checks on files** (fs-verity, code signatures, labels) are answered, not enforced.
* **SIM**: the numbers of the card (IMSI, ICCID) are made up, zeros behind the operator's code. Calls and SMS do not work.
* Activation and the recovery page of the setup guide are left out.
* Alarms do not wake the phone while Android sleeps. While HarmonyOS' screen is off, the app shows a button that wakes it.

## Measured on the S26 (`tests/bench.cc`, best of 5)
| | direct | through the signal |
|---|---|---|
| getuid | 2 ns | 448 ns |
| access(file) | 479 ns | 952 ns |

A plain system call takes 96 ns there. Binder there and back between two processes: 40 us (64 bytes, one run), 66 us (64 KB). The signal column is this runtime's own fallback, not a measurement of iDroid.

## Missing
1. Android limits child processes of apps ("phantom processes", 32). On the test phone the limit was already switched off (`settings_enable_monitor_phantom_procs` = false); with the limit on it is untested.
2. Services that do not run or start over and over: bluetooth, location, `msdp`, `nearlink_service`, `chipset_vsync_service`, voice and wiseplay hosts.
3. Not tested: leaving and joining Wi-Fi while HarmonyOS runs, mobile data without Wi-Fi, another SIM, a second sound stream, a long run without touching it.
4. Known gaps: a bad pointer given to an answered call ends the program instead of returning EFAULT; binder scatter-gather objects; file owners are not stored.
