#!/bin/sh
# Builds PanVK for Mali Job Manager GPUs (Huawei Kirin 990 / Mali-G76 on
# HarmonyOS 4.2, kbase JM 11.38). Output: build/vulkan.mali.jm.so, shipped
# beside build/vulkan.mali.so (CSF) and chosen at runtime by drivers/vulkan/icd.cc.
# Linux only; see docs/kirin990.md for the Docker invocation used on macOS.
#
# Sources (all fetched at fixed revisions):
#   Mesa a379b735 (27.0.0-devel)
#   soulexit/panvk-kirin990: zenithblue's JM series, patches 0001-0084
#   Droidmony's own Mesa 27 overlay: drivers/mali/kirin990.patch
set -eu
cd "$(dirname "$0")"; H=$PWD; R=$(cd "$H/../.." && pwd); cd "$R"
. tools/env.sh
S=$(cd "${SYSROOT:?set SYSROOT to the sysroot}" && pwd)
W=${MALI_KIRIN_DIR:-$R/build/mali-kirin}
mkdir -p "$W/bin" "$W/lib" "$R/build"

# Target compiler must match $SYSROOT/cl: tools/sysroot.sh copies host clang's
# resource headers on Linux (/usr/bin/clang), while Alpine containers on macOS
# may provide clang-20 headers.
if [ -z "${MALI_CLANG:-}" ]; then
  if [ -x /usr/bin/clang ]; then MALI_CLANG=/usr/bin/clang; MALI_CLANGXX=${MALI_CLANGXX:-/usr/bin/clang++}
  elif [ -x /usr/bin/clang-20 ]; then MALI_CLANG=/usr/bin/clang-20; MALI_CLANGXX=${MALI_CLANGXX:-/usr/bin/clang++-20}
  else MALI_CLANG=$(command -v clang || true); MALI_CLANGXX=${MALI_CLANGXX:-$(command -v clang++ || true)}; fi
fi
: "${MALI_CLANGXX:=${MALI_CLANG}++}"
[ -n "$MALI_CLANG" ] && [ -x "$MALI_CLANG" ] && [ -x "$MALI_CLANGXX" ] || {
  echo "missing clang: set MALI_CLANG and MALI_CLANGXX to compilers matching $S/cl" >&2; exit 1; }
export MALI_CLANG MALI_CLANGXX
if [ -z "${LLD:-}" ]; then LLD=$(command -v ld.lld || true); fi
[ -n "$LLD" ] || { echo "missing ld.lld: set LLD" >&2; exit 1; }
if [ -z "${OC:-}" ] && [ -x "$(dirname "$LLD")/rust-objcopy" ]; then OC="$(dirname "$LLD")/rust-objcopy"; fi
: "${OC:=$(command -v llvm-strip 2>/dev/null || ls /usr/lib/llvm*/bin/llvm-strip 2>/dev/null | tail -1 || true)}"
ln -sf "$LLD" "$W/bin/ld.lld"
cp "$R/drivers/mesa/gnuar" "$W/bin/gnuar"; chmod 755 "$W/bin/gnuar"
quiet() { L=$W/$1.log; shift; "$@" > "$L" 2>&1 || { echo "failed: $*" >&2; grep -E 'error|ERROR|FAILED|undefined' "$L" | head -40 >&2 || true; tail -30 "$L" >&2; exit 1; }; }
get() { for i in 1 2 3; do git -C "$1" fetch -q --depth 1 "$2" "$3" && return 0; sleep 15; done; return 1; }
fetch() {
  out=$1; url=$2
  [ -s "$out" ] && return 0
  if command -v curl >/dev/null 2>&1; then
    curl -fL --retry 3 --connect-timeout 20 -o "$out.part" "$url" && mv "$out.part" "$out"
  else
    wget -O "$out.part" "$url" && mv "$out.part" "$out"
  fi
}

SOUL_COMMIT=c754a04b12dbe1ba50f825192ed6a70746cd888f
MESA_COMMIT=a379b735aa859a628b6a88783d4eec07b22e061a
if [ ! -d "$W/soulexit/patches" ]; then
  fetch "$W/soulexit.tar.gz" "https://github.com/soulexit/panvk-kirin990/archive/$SOUL_COMMIT.tar.gz"
  rm -rf "$W/soulexit"; mkdir -p "$W/soulexit"
  tar -xzf "$W/soulexit.tar.gz" -C "$W/soulexit" --strip-components=1
fi
if [ ! -d "$W/mesa" ]; then
  rm -rf "$W/mesa.new"; git init -q "$W/mesa.new"
  get "$W/mesa.new" https://gitlab.freedesktop.org/mesa/mesa.git "$MESA_COMMIT"
  git -C "$W/mesa.new" checkout -q "$MESA_COMMIT"
  (cd "$W/mesa.new" && git apply --whitespace=nowarn \
     "$W/soulexit/patches/base/zenithblue-jm-v7-series-on-mesa-a379b735.patch")
  for p in "$W/soulexit"/patches/0*.patch; do
    (cd "$W/mesa.new" && git apply --whitespace=nowarn "$p")
  done
  (cd "$W/mesa.new" && git apply --whitespace=nowarn "$H/kirin990.patch")
  mv "$W/mesa.new" "$W/mesa"
fi

HOST_OPTS="-Dbuildtype=release -Dplatforms= -Dgallium-drivers= -Dvulkan-drivers=panfrost -Dopengl=false -Dgles1=disabled -Dgles2=disabled -Degl=disabled -Dglx=disabled -Dgbm=disabled -Dzstd=disabled -Dpanfrost-rust=false -Dpanfrost-disassemble=false -Dgallium-rusticl=false"
JOBS=${JOBS:-$(nproc 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4)}
if [ ! -x "$W/host/src/panfrost/clc/panfrost_compile" ]; then
  rm -rf "$W/host"
  quiet host-setup meson setup "$W/host" "$W/mesa" $HOST_OPTS \
    -Dllvm=enabled -Dmesa-clc=enabled -Dinstall-mesa-clc=true \
    -Dprecomp-compiler=enabled -Dinstall-precomp-compiler=true
  quiet host ninja -C "$W/host" -j"$JOBS" src/compiler/clc/mesa_clc \
    src/compiler/spirv/vtn_bindgen2 src/panfrost/clc/panfrost_compile
fi
for x in src/compiler/clc/mesa_clc src/compiler/spirv/vtn_bindgen2 src/panfrost/clc/panfrost_compile; do
  ln -sf "$W/host/$x" "$W/bin/$(basename "$x")"
done
export PATH="$W/bin:$PATH"

PKG=pkg-config; PKGDIR=$W/drm/lib/pkgconfig
. "$R/drivers/mesa/cross.sh"
"$MALI_CLANG" -target aarch64-linux-musl -O2 -fPIC -ffreestanding -c "$H/libc.c" -o "$W/lib/libc_more.o"
"$W/bin/gnuar" csr "$W/lib/libcxxshim.a" "$W/lib/cxx.o" "$W/lib/libc_more.o"

DRM=libdrm-2.4.125
if [ ! -f "$PKGDIR/libdrm.pc" ]; then
  if [ ! -d "$W/libdrm" ]; then
    rm -rf "$W/libdrm"
    if [ -d "$R/build/mali/libdrm" ]; then cp -R "$R/build/mali/libdrm" "$W/libdrm"
    else for i in 1 2 3; do git clone -q --depth 1 -b "$DRM" https://gitlab.freedesktop.org/mesa/libdrm.git "$W/libdrm" && break; rm -rf "$W/libdrm"; sleep 15; done; fi
  fi
  rm -rf "$W/drmout" "$W/drm"
  quiet drm-setup meson setup "$W/drmout" "$W/libdrm" --cross-file "$W/cross.ini" \
    --prefix="$W/drm" --libdir=lib -Dbuildtype=release -Ddefault_library=static \
    -Dintel=disabled -Dradeon=disabled -Damdgpu=disabled -Dnouveau=disabled \
    -Dvmwgfx=disabled -Domap=disabled -Dexynos=disabled -Dfreedreno=disabled \
    -Dtegra=disabled -Dvc4=disabled -Detnaviv=disabled -Dcairo-tests=disabled \
    -Dman-pages=disabled -Dvalgrind=disabled -Dtests=false -Dudev=false
  quiet drm ninja -C "$W/drmout" -j"$JOBS" install
fi

NONE="-Dbuildtype=release -Dplatforms= -Dgallium-drivers= -Dvulkan-drivers=panfrost -Dopengl=false -Dgles1=disabled -Dgles2=disabled -Degl=disabled -Dglx=disabled -Dgbm=disabled -Dzstd=disabled"
if [ ! -f "$W/out/build.ninja" ]; then
  quiet setup meson setup "$W/out" "$W/mesa" --cross-file "$W/cross.ini" \
    --wrap-mode=nodownload $NONE -Db_ndebug=true -Dpanfrost-kmds=kbase \
    -Dpanfrost-rust=false -Dpanfrost-disassemble=false -Dgallium-rusticl=false \
    -Dmesa-clc=system -Dprecomp-compiler=system -Dllvm=disabled \
    -Dshader-cache=enabled -Dshader-cache-max-size=256M -Dzlib=disabled \
    -Dexpat=disabled -Dxmlconfig=disabled -Dlibunwind=disabled \
    -Dvalgrind=disabled -Dbuild-tests=false -Dvideo-codecs= -Dtools= \
    -Dvulkan-icd-dir=x
fi
quiet link ninja -C "$W/out" -j"$JOBS" src/panfrost/vulkan/libvulkan_panfrost.so
OUT="$R/build/vulkan.mali.jm.so"
if [ -n "$OC" ] && echo "$OC" | grep -q "rust-objcopy"; then
  DYLD_LIBRARY_PATH=${OC%/lib/rustlib*}/lib LD_LIBRARY_PATH=${OC%/lib/rustlib*}/lib "$OC" --strip-unneeded "$W/out/src/panfrost/vulkan/libvulkan_panfrost.so" "$OUT"
else
  cp "$W/out/src/panfrost/vulkan/libvulkan_panfrost.so" "$OUT"
  STRIP=$(command -v llvm-strip 2>/dev/null || ls /usr/lib/llvm*/bin/llvm-strip 2>/dev/null | tail -1 || true)
  [ -n "$STRIP" ] && "$STRIP" --strip-unneeded "$OUT"
fi
NM=$(command -v llvm-nm 2>/dev/null || ls /usr/lib/llvm*/bin/llvm-nm 2>/dev/null | tail -1 || true)
if [ -n "$NM" ] && "$NM" -D --undefined-only "$OUT" | grep -E ' pthread_(cancel|setcancel)'; then
  echo "error: HarmonyOS C library lacks pthread_cancel/pthread_setcancelstate" >&2
  rm -f "$OUT"; exit 1
fi
ls -l "$OUT"
echo "Kirin 990 / Mali JM PanVK build complete: $OUT"
