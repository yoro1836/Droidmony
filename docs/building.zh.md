# 构建

[English](building.md)

可以在Mac和Ubuntu 24.04上构建。GitHub也使用Ubuntu 24.04构建每次修改，所需的软件包写在`.github/actions/parts/action.yml`中。

**所需工具：** clang、LLVM的链接器（Rust的`rust-lld`或NDK的`ld.lld`）、`glslangValidator`、Python 3、JDK 21、Android SDK（平台37）和NDK、Docker。构建Mesa还需要meson、ninja、bison 3（macOS自带的版本太旧）、flex，以及安装了mako和pyyaml的Python 3.10或更高版本。如果路径不同，请写入`local.env`（不纳入git），具体见`tools/env.sh`开头。

首次构建时，依次执行：

1. `sh tools/sysroot.sh`：将HarmonyOS部分所需的头文件及匹配的AArch64 libstdc++静态库放入`build/sysroot`。再次运行可为缺少静态库的旧sysroot补充该文件，不替换头文件；如Alpine GCC版本已变化，则需要重新构建sysroot。
2. `MESA=git检出目录 sh drivers/mesa/mesa.sh`：构建Turnip和OpenGL ES（`build/vulkan.tu.so`、`build/gles`）。所用的提交写在脚本中。
3. `sh drivers/mali/mali.sh`：按脚本中写明的提交获取Mesa和针对Arm内核驱动的补丁，构建PanVK（`build/vulkan.mali.so`）。仅限Linux，所需软件包见`.github/actions/parts/action.yml`。麒麟990 / Mali-G76（HarmonyOS 4.2）改用`sh drivers/mali/kirin.sh`：它按固定提交获取Mesa 27和soulexit的PanVK补丁并生成同一个输出，需要与sysroot头文件匹配的clang 20（见[麒麟990说明](kirin990.md)，其中有macOS上的Docker命令）。在容器里构建、需要忽略宿主机的`local.env`时，设置`DROIDMONY_IGNORE_LOCAL_ENV=1`。
4. `sh drivers/xclipse/xclipse.sh`：下载固定版本的Xclipse RADV和libdrm，构建`build/vulkan.xclipse.so`。需要git、pkg-config、Rust的`rust-lld`和`rust-objcopy`（也可将`OBJCOPY`设为LLVM的objcopy）、上述Mesa构建工具、匹配的`build/sysroot/lib/libstdc++.a`，以及步骤1生成的`build/sysroot/vulkan/vulkan`中的HarmonyOS Vulkan扩展头文件；首次构建需要网络。
5. `sh chip/build.sh`：下载OpenHarmony的源代码，构建安全芯片（`build/chip`）。所用的提交写在`chip/sources.txt`中。不需要固件。

之后：

* `sh build.sh all`：构建运行时、驱动、Android部分和应用，运行测试，并生成`build/droidmony.apk`。
* 如果只修改了`app/`、`shared/`、`overlay/`或`tools/`，执行`sh build.sh`即可。

`VARIANT=debug sh build.sh`会生成调试版，可以用`adb shell run-as moe.n4tsu.ash`读取其中的文件。请不要分发调试版。

**签名密钥。** 首次构建时会生成`build/debug.jks`。要使用其他密钥，请设置`DROIDMONY_KEY`、`DROIDMONY_KEY_ALIAS`和`DROIDMONY_KEY_PASS_FILE`（只包含密码的文件）。Android只接受用同一密钥签名的更新；更换密钥后，必须先卸载应用，所有容器也会随之删除。

测试方法和各文件夹的说明，请参阅[英文版](building.md#tests)。
