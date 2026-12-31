# Which Mali GPUs can run it

**[adamk324](https://github.com/adamk324) tested the Immortalis-G925 on a Xiaomi 15T Pro.** A Pixel 9 Pro with a Mali-G715 has also reached the setup guide, and an Honor 30 Pro (Kirin 990 5G, Mali-G76 MP16) reaches the home screen on HarmonyOS 4.2 (Linux 5.10). If you try another phone, please report how far it gets.

![HarmonyOS 7 on the Xiaomi 15T Pro: setup guide, home screen, editing it, a panel over it, settings](mali-g925.jpg)

*Taken on that phone on 2026-12-28. The name of the Wi-Fi is painted over.*

![HarmonyOS 7 setup guide on an Honor 30 Pro: choose language](mali-kirin990.jpg)

*Taken on an Honor 30 Pro (EBG-AN00, Kirin 990 5G) on 2026-12-29. The round button on the right is Droidmony's own menu.*

![HarmonyOS 7 home screen on an Honor 30 Pro](mali-kirin990-home.jpg)

To find your GPU: Android's settings name the chip under "About phone", and Droidmony shows it on the page "Requirements".

## Works, tested

| GPU | Phone | What works | Not tried yet |
|---|---|---|---|
| **Immortalis-G925 MC12** | **Xiaomi 15T Pro**, Dimensity 9400+, 12 GB, Android 17, kernel 6.6 | Start, setup guide, lock screen, home screen, settings, sound of the start | Browser, camera, films, a long run |
| **Mali-G720** | **POCO X7 Pro**, Dimensity 8400-Ultra, Android 17, kernel 6.1 | Start, home screen (60–120 FPS), camera (Pura 70 Pro+ 7.0.0.107 SP8) | Sound, microphone, network, a long run |
| **Mali-G715 MC7** | **Pixel 9 Pro** (Tensor G4) / **Pixel 8 Pro** (Tensor G3), Mali-G715, kbase 1.38 | Start, setup guide, home screen, settings, WLAN (Pura 70 Pro+ 7.0.0.107 SP8) | Apps, camera, a long run |
| **Mali-G76 MP16** | **Honor 30 Pro** (EBG-AN00, pre-spin-off Huawei/HONOR), Kirin 990 5G, 8 GB, HarmonyOS 4.2.0.121 / Android 12, Linux 5.10.43, kbase JM 11.38 | Start, boot logo, setup guide, home screen, settings, WLAN, browser, camera app (photos saved), Huawei Video, HAP installs (PiliNara, ZhihuPlus), lock/sleep/wake, touch, 7-hour idle run | Everyday physical rotation, other Kirin 990 models |

On these Pixels, PanVK times out on the second command stream when three share a queue group. Droidmony asks PanVK for a group per stream on Tensor G3 and G4. This also turns off incremental rendering, so a scene that fills the tiler heap may still fail. See [panvk-kbase-android #46](https://github.com/zenithblue-oss/panvk-kbase-android/issues/46).

## May work, by phone

These GPUs take their work the same way as the G925 (a "command stream frontend"), which is what Droidmony's fences for Mali need (`drivers/kbase.h`), and the driver, PanVK, knows them. For those marked with * the makers of the [patches for Arm's kernel driver](https://github.com/zenithblue-oss/panvk-kbase-android) report that their own driver tests passed; that was with Android, not with HarmonyOS.

| Mali GPU | Chips | Phones and tablets, for example |
|---|---|---|
| G1-Ultra*, G1-Premium, G1-Pro | Dimensity 9500 | vivo X300, OPPO Find X9 |
| G925*, G725, G625 | Dimensity 9400, 9400+ | vivo X200, OPPO Find X8, Galaxy Tab S11 |
| G720*, G620 | Dimensity 9300, 9300+, 8400 | Xiaomi 14T Pro, vivo X100, POCO X7 Pro, Galaxy Tab S10+ |
| G715*, G615* | Dimensity 9200, 9200+, 8300, 7300; Tensor G3, G4 | Xiaomi 13T Pro, Xiaomi 14T, POCO X6 Pro, Pixel 8, Pixel 9 |
| G710*, G610 | Dimensity 9000, 8000, 8100, 8200, 7200; Tensor G2 | Xiaomi 13T, Redmi Note 13 Pro+, Pixel 7 |
| G310 | few phones | |

### Older Mali: job manager

Older Bifrost GPUs take their work through a job manager instead of a command stream frontend. Droidmony has a fence path for them too: two small software jobs wait on a byte in shared memory and turn that wait into a real `sync_file`, and `KBASE_IOCTL_SOFT_EVENT_UPDATE` wakes it when Android has displayed the frame (`drivers/kbase.h`). This needs kbase uAPI 11.x; `tests/kbase.cc` passes on the Honor 30 Pro.

For Job Manager GPUs such as the Mali-G76 in Kirin 990, Droidmony bundles `vulkan.mali.jm.so` (built by [`drivers/mali/kirin.sh`](../drivers/mali/kirin.sh) and selected automatically at runtime) with [soulexit's PanVK patches](https://github.com/soulexit/panvk-kirin990) and `drivers/mali/kirin990.patch` (72-byte job atoms, intra-batch varying fix, 2x→4x MSAA promotion on `arch < 12`, JM fence export via ioctl 24, default `PANVK_OVERLAP`, and hiding `VK_KHR_swapchain_maintenance1` while the rotation crash is not root-caused). See [Kirin 990 notes](kirin990.md) for build and test details.

| Mali GPU | Chips | Notes |
|---|---|---|
| G76 MP16 | Kirin 990 4G/5G | Honor 30 Pro (EBG-AN00) reaches the home screen and runs apps on HarmonyOS 4.2 / Android 12 / kernel 5.10.43 / kbase 11.38 (HarmonyOS 4.2 upgrades Kirin 990 to Linux 5.10; EMUI's older Linux 4.14 kernel is not supported). P40, Mate 30 and other Kirin 990 phones run the same GPU and kbase family and are likely to work, but have not been tested with Droidmony. |
| G78, G77, G68, G57, G72, G71, G52, G51, G31 | Pixel 6, Galaxy S21 (Exynos), Helio G99 and many cheaper phones | PanVK knows them and the job-manager fences may work on kernels with the same ioctls, but Droidmony has not been tested on them. Some are slow for HarmonyOS' glass effects. |

The same model can be sold with different chips: look at the chip, not only at the name. Phones with little memory or a small GPU (7200, 7300) may start and still be too slow to use.

What decides beside the GPU: Android 12, Linux 4.19 or newer, 13 GB of free storage, and enough memory: about 150 processes run, they took some 3 to 4 GB on the phone above. Another maker's memory allocator can bring surprises of its own; MediaTek's did ([how it works](how-it-works.md)).

**A first start on another Mali phone can restart the phone.** That happened here once, before the fault was found. Save what is open in other apps.

## Does not work

| Mali | Why |
|---|---|
| G510 | Not in the driver's table of models |
| T series | Too old: no Vulkan driver for them |

The app only looks whether there is a Mali. On a chip that is not supported it says that the chip is fine, and HarmonyOS then stops at the logo.
