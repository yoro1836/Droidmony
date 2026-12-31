<p align="center">
  <img src="docs/header.svg" alt="Droidmony" width="880">
</p>

<p align="center">
  在 Android 手机上运行 HarmonyOS 的应用，无需 root，也不使用虚拟机。
</p>

<p align="center">
  <a href="#开始使用">开始使用</a> ·
  <a href="#工作原理">工作原理</a> ·
  <a href="docs/building.zh.md">构建</a> ·
  <a href="README.md">English</a> ·
  <a href="README.ja.md">日本語</a>
</p>

---

Droidmony 可以在 Android 手机上启动 HUAWEI 原版的 HarmonyOS。程序直接在手机的 CPU 上运行，内核的工作由 Droidmony 的运行时承担。它可以运行 Pura 70 Pro+、MateBook Pro、MatePad Air 和 Mate X7 的固件。

> **仍在开发中。** 部分功能还无法使用，显示也存在一些问题。目前支持搭载 Snapdragon 芯片的手机；Mali 和 Immortalis GPU 正在试验中（[列表](docs/mali.md)）。

## 功能

- **多个容器。** 手机版和桌面版 HarmonyOS 可以并存，应用和数据各自独立。
- **GPU 渲染。** 画面、玻璃效果和 WebGL 都由手机的 GPU 绘制，并支持 120 Hz 屏幕。
- **声音、相机、传感器与定位。** HarmonyOS 可以使用 Android 的扬声器、麦克风、相机、手电筒、振动、运动传感器和定位。
- **与 Android 同步。** 网络、SIM 卡状态、电量、屏幕亮度、时间和时区会随 Android 变化。
- **安装 `.hap`。** 未签名的包也可以安装，Droidmony 会在手机上为它签名。
- **编辑系统。** 可以更改型号和序列号，打开 root Shell、日志以及 HUAWEI 原装的恢复模式。
- **三指菜单。** 从屏幕顶部向下滑动，可以打开电脑布局的键盘、性能显示和电源菜单。也可以改用屏幕上的按钮打开。

## 尚未支持

以下是接下来想要实现的内容，没有固定的先后顺序，也欢迎参与。

- **其他 GPU。** Xclipse 为实验性支持，尚未在实机验证；PowerVR 和 G57、G68、G77、G78 等较旧的 Mali GPU 尚不支持（[列表](docs/mali.md)）。
- **从 AppGallery 下载应用，以及花瓣地图与卓易通。** AppGallery 和花瓣地图的在线底图／搜索都要求提供只有 HUAWEI 真机才有的硬件证明证书，因此无法使用（[原因说明](docs/appgallery.zh.md)）。HUAWEI ID 可以登录，应用可以通过 Droidmony 安装未加密 `.hap` 文件，地图可使用网页版或第三方地图 `.hap`。**卓易通**除了同样的云端校验外，底层还依赖华为内核级 `anco_hmos` Android 兼容容器，无法在 Android 里的无 root 容器中继续套娃运行 Android（卓易蒙已经尽力去优化体验了，请直接在宿主机 Android 上安装 APK）。
- **通话和短信。** 可以显示 SIM 卡状态，但无法在 HarmonyOS 中打电话或收发短信。
- **蓝牙和 NFC。**
- **指纹识别。**
- **USB。** HarmonyOS 无法识别连接到 USB 接口的设备，只有键盘和鼠标可以通过 Android 使用。调试只能通过 Wi-Fi 进行，且尚未充分测试。
- **休眠时的闹钟。** HarmonyOS 无法唤醒休眠中的 Android。
- **在 HarmonyOS 中更新系统。** 尚未确认能否正常更新。
- **相机拍摄模式。** 人像、夜景和专业模式拍出的照片与普通拍照模式相同。
- **HDR。** 可以开启，但仍在试验阶段。
- **同时运行多个容器。** 可以创建多个容器，但同一时间只能运行一个。
- **其他机型的固件。** 除 Pura 70 Pro+、MateBook Pro、MatePad Air 和 Mate X7 外，其他机型尚未测试。

## 工作原理

HarmonyOS 的每个进程都作为应用内的普通 Linux 进程运行。Android 内核没有的功能，以及应用无权使用的系统调用，都由 Droidmony 的运行时代为处理。

图形部分使用 Mesa 的 Turnip（Adreno）、PanVK（Mali）或实验性的 RADV（Xclipse），加上为 HarmonyOS 编写的适配层，交给手机的 GPU 绘制。画面、触摸、声音、视频、相机、传感器、振动、Wi-Fi 和 SIM 卡通过专用驱动与 Android 连接。

详情请参阅 [docs/how-it-works.md](docs/how-it-works.md)（英文）。

## 开始使用

1. 从[发布页面](https://github.com/NarYuki/Droidmony/releases/latest)下载 APK 并安装，也可以[自行构建](docs/building.zh.md)。
2. 打开 Droidmony，在初次设置中解除电池和进程数的限制。HarmonyOS 会使用 100 多个进程。
3. 创建容器。应用会从 HUAWEI 的服务器下载固件（7 GB，桌面版为 12 GB），也可以使用已有的更新包。
4. 启动容器，完成初始设置。

需要 Android 12 或更高版本，以及 4.19 或更高版本的内核。创建容器需要 13 GB 可用空间，桌面版需要 22 GB。

## 参与项目

问题、建议和机型测试结果请提交到 [issue](https://github.com/NarYuki/Droidmony/issues/new/choose)，使用上的疑问请发到 [Discussions](https://github.com/NarYuki/Droidmony/discussions)。提交 Pull Request 的方法见 [CONTRIBUTING.zh.md](CONTRIBUTING.zh.md)。也欢迎翻译应用（[翻译方法](docs/translating.zh.md)）。安全漏洞请[私下报告](SECURITY.md#安全)。

## 权利声明

Droidmony 是独立项目，与 Huawei 和 Google 没有关联。HarmonyOS、HUAWEI、Pura、MateBook 和 AppGallery 是 Huawei 的商标，Android 是 Google LLC 的商标。本仓库不包含 HUAWEI 的固件。

图标中的机器人由 Google 创建并共享的 Android 机器人修改而成，依照[知识共享 署名 3.0](https://creativecommons.org/licenses/by/3.0/)许可证使用。

## 许可证

[AGPL-3.0](LICENSE)。他人的成果适用各自的许可证（[THIRD_PARTY.md](THIRD_PARTY.md)）。

## 致谢

Droidmony 的灵感来自 [iDroid](https://github.com/tiann/iDroid)，在此衷心感谢。

Mali GPU 的移植由 [adamk324](https://github.com/adamk324) 完成，基于 Mesa 的 PanVK 以及 [panvk-kbase-android](https://github.com/zenithblue-oss/panvk-kbase-android) 针对 Arm 内核驱动的补丁。

可选的系统级桥接能力（如 WLAN 扫描与切换）使用 RikkaApps 的 [Shizuku-API](https://github.com/RikkaApps/Shizuku-API)，并以 [HSSkyBoy/Shizuku](https://github.com/HSSkyBoy/Shizuku) 作为设计标准和推荐版本。

## Star历史

<a href="https://www.star-history.com/?repos=NarYuki%2FDroidmony&type=date&legend=top-left">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=NarYuki/Droidmony&type=date&legend=top-left&theme=dark">
    <img alt="Droidmony的Star历史" src="https://api.star-history.com/chart?repos=NarYuki/Droidmony&type=date&legend=top-left" width="640">
  </picture>
</a>
