#!/bin/sh
# Build JimVulkan's Xclipse RADV for HarmonyOS: build/vulkan.xclipse.so.
# Requires git, meson, ninja, clang/clang++, pkg-config, Python mako and
# pyyaml, bison, flex, glslangValidator, Rust's rust-lld/objcopy (or LLVM
# equivalents), an AArch64 libstdc++ archive, and tools/sysroot.sh's sysroot.
set -eu
cd "$(dirname "$0")"; H=$PWD; R=$(cd "$H/../.." && pwd); cd "$R"
. tools/env.sh
need sysroot "$SYSROOT"; need linker "$LLD"
S=$(cd "$SYSROOT" && pwd); mkdir -p build/xclipse; W=$R/build/xclipse
COMMIT=27c7d7cb80bbba45b195c83b0cf7065bb415f9f7
OC=${OBJCOPY:-$(dirname "$LLD")/rust-objcopy}; need objcopy "$OC"
mkdir -p "$W/bin" "$W/lib"; ln -sf "$LLD" "$W/bin/ld.lld"
cp drivers/mesa/gnuar "$W/bin/gnuar"; chmod 755 "$W/bin/gnuar"

# Never modify build/radv: export the exact commit into our private work area.
SOURCE=$R/build/radv
if ! git -C "$SOURCE" cat-file -e "$COMMIT^{commit}" 2>/dev/null; then
  SOURCE=$W/source.git
  if [ ! -d "$SOURCE" ]; then git init -q --bare "$SOURCE"; fi
  git -C "$SOURCE" fetch --depth 1 https://github.com/JimVulkan/radv-xclipse.git "$COMMIT"
fi
if [ ! -d "$W/mesa" ]; then
  rm -rf "$W/mesa.new"; mkdir "$W/mesa.new"
  git -C "$SOURCE" archive "$COMMIT" | tar -xf - -C "$W/mesa.new"
  awk '/^diff /{ on=0; next } /^--- /{ on=$2 ~ /^a\/(meson\.build|src\/compiler\/spirv\/spirv_to_nir\.c|src\/util\/(compress|disk_cache_os|log)\.c|src\/vulkan\/runtime\/vk_device\.c)$/ } on' drivers/mesa/mesa.patch > "$W/common.patch"
  [ "$(grep -c '^--- ' "$W/common.patch")" = 6 ] || { echo 'Expected six common Mesa patches' >&2; exit 1; }
  patch -s -p1 -d "$W/mesa.new" < "$W/common.patch"
  patch -s -p1 -d "$W/mesa.new" < "$H/enumeration.patch"
  patch -s -p1 -d "$W/mesa.new" < "$H/runtime.patch"
  patch -s -p1 -d "$W/mesa.new" < "$H/no-host-elf.patch"
  patch -s -p1 -d "$W/mesa.new" < "$H/memstat.patch"
  cp "$H/libdrm-node.patch" "$W/mesa.new/subprojects/packagefiles/libdrm-xclipse-node.patch"
  # Meson applies wrap diffs in order after unpacking the upstream tarball.
  awk '/^diff_files = / { $0 = $0 ", libdrm-xclipse-node.patch" } { print }' \
    "$W/mesa.new/subprojects/libdrm.wrap" > "$W/mesa.new/subprojects/libdrm.wrap.new"
  mv "$W/mesa.new/subprojects/libdrm.wrap.new" "$W/mesa.new/subprojects/libdrm.wrap"
  mv "$W/mesa.new" "$W/mesa"
fi
PKG=pkg-config; PKGDIR=$W/no-system-pkgconfig; . "$R/drivers/mesa/cross.sh"
# ACO uses std::map: link only the dependency-free tree.o from an AArch64
# libstdc++ archive matching the sysroot's libstdc++ headers (not host libc).
LIBSTDCXX=${LIBSTDCXX:-$S/lib/libstdc++.a}
need 'AArch64 libstdc++.a (set LIBSTDCXX)' "$LIBSTDCXX"
ar p "$LIBSTDCXX" tree.o > "$W/lib/tree.o"; [ -s "$W/lib/tree.o" ] || { echo 'libstdc++ has no tree.o' >&2; exit 1; }
"${MALI_CLANGXX:-/usr/bin/clang++}" -target aarch64-linux-musl -nostdinc -nostdinc++ \
  -isystem "$CXXDIR" -isystem "$CXXARCH" -isystem "$S/cl" -isystem "$S/include" \
  -mno-outline-atomics -O2 -fPIC -fno-exceptions -fno-rtti -fvisibility=hidden \
  -std=c++20 -Wno-everything -D_GNU_SOURCE -c "$H/cxx.cc" -o "$W/lib/cxx_more.o"
"${MALI_CLANG:-/usr/bin/clang}" -target aarch64-linux-musl -O2 -fPIC -ffreestanding \
  -fvisibility=hidden -c "$R/drivers/mali/libc.c" -o "$W/lib/libc_more.o"
"$W/bin/gnuar" csr "$W/lib/libcxxshim.a" "$W/lib/cxx.o" "$W/lib/cxx_more.o" "$W/lib/tree.o" "$W/lib/libc_more.o"
# The fork's bundled vulkan.h includes the HarmonyOS extension from the sysroot.
awk -v inc="'$S/vulkan/vulkan'" '/^(c_args|cpp_args) = \[/ { sub(/]$/, ",\047-isystem\047," inc "]") } { print }' \
  "$W/cross.ini" > "$W/cross.ini.new"
mv "$W/cross.ini.new" "$W/cross.ini"
export PATH="$W/bin:$PATH"
# Use the fork's libdrm.wrap (including both Xclipse patches), never host libdrm.
if [ ! -f "$W/out/build.ninja" ]; then
  meson setup "$W/out" "$W/mesa" --cross-file "$W/cross.ini" \
    --wrap-mode=forcefallback -Dallow-fallback-for=libdrm -Ddefault_library=static \
    -Dbuildtype=release -Db_ndebug=true -Dplatforms= -Dgallium-drivers= \
    -Dvulkan-drivers=amd -Dopengl=false -Dgles1=disabled -Dgles2=disabled \
    -Degl=disabled -Dglx=disabled -Dgbm=disabled -Dllvm=disabled \
    -Dshader-cache=enabled -Dshader-cache-max-size=256M -Dzstd=disabled \
    -Dzlib=disabled -Dexpat=disabled -Dxmlconfig=disabled -Dlibunwind=disabled \
    -Dvalgrind=disabled -Dbuild-tests=false -Dvideo-codecs= -Dtools= -Dvulkan-icd-dir=x
fi
# The shim archive is supplied through -l and is not tracked by Ninja.
rm -f "$W/out/src/amd/vulkan/libvulkan_radeon.so"
ninja -j "${NINJA_JOBS:-2}" -C "$W/out" src/amd/vulkan/libvulkan_radeon.so
DYLD_LIBRARY_PATH=${OC%/lib/rustlib*}/lib LD_LIBRARY_PATH=${OC%/lib/rustlib*}/lib \
  "$OC" --strip-unneeded "$W/out/src/amd/vulkan/libvulkan_radeon.so" "$W/vulkan.xclipse.so"
if [ -z "${NM:-}" ]; then
  if command -v llvm-nm >/dev/null 2>&1; then NM=llvm-nm; else NM=nm; fi
fi
"$NM" -D --undefined-only "$W/vulkan.xclipse.so" > "$W/undefined-symbols.txt"
if grep -E ' pthread_(cancel|setcancel)' "$W/undefined-symbols.txt"; then
  echo 'HarmonyOS libc lacks pthread cancellation symbols' >&2; exit 1
fi
mv "$W/vulkan.xclipse.so" "$R/build/vulkan.xclipse.so"
ls -l "$R/build/vulkan.xclipse.so"
