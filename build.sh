#!/bin/sh
# build.sh [all]: the app, build/droidmony.apk. VARIANT=debug: one that adb's run-as may look into, never to be given to others. all: the runtime, the drivers and Android's side first; without it only the app is made from what is there. TOOLS=must: not without Droidmony Tools. Mesa and the security chip are built by hand once: docs/building.md
set -e; cd "$(dirname "$0")"; . tools/env.sh
if [ "$1" = all ]; then sh runtime/build.sh; sh drivers/build.sh; sh native/build.sh; sh harmony/build.sh; fi
need "Turnip, drivers/mesa/mesa.sh" build/vulkan.tu.so; need "PanVK (CSF), drivers/mali/mali.sh" build/vulkan.mali.so; need "PanVK (JM), drivers/mali/kirin.sh" build/vulkan.mali.jm.so; need "Xclipse RADV, drivers/xclipse/xclipse.sh" build/vulkan.xclipse.so; need "the security chip, chip/build.sh" build/chip/libhuks_ca_hdi.z.so; need "the runtime, build.sh all" build/msh
# Android takes a new build only with the key of the one before; with another it wants the app removed first, and every container's data with it. Keep the key.
# DROIDMONY_KEY, DROIDMONY_KEY_ALIAS and the passphrase in the file DROIDMONY_KEY_PASS_FILE (or in DROIDMONY_KEY_PASS) name the real one; without them, and for VARIANT=debug, it is build/debug.jks, made here
V=${VARIANT:-release}; [ "$V" != debug ] || unset DROIDMONY_KEY DROIDMONY_KEY_ALIAS DROIDMONY_KEY_PASS DROIDMONY_KEY_PASS_FILE
if [ -n "$DROIDMONY_KEY" ]; then need "the key" "$DROIDMONY_KEY"; [ -z "$DROIDMONY_KEY_PASS_FILE" ] || { need "the key's passphrase" "$DROIDMONY_KEY_PASS_FILE"; DROIDMONY_KEY_PASS=$(cat "$DROIDMONY_KEY_PASS_FILE"); }; export DROIDMONY_KEY DROIDMONY_KEY_ALIAS=${DROIDMONY_KEY_ALIAS:-droidmony} DROIDMONY_KEY_PASS; fi
[ -n "$DROIDMONY_KEY" ] || export DROIDMONY_KEY=$PWD/build/debug.jks; [ -f "$DROIDMONY_KEY" ] || "${JAVA_HOME:+$JAVA_HOME/bin/}keytool" -genkeypair -keystore "$DROIDMONY_KEY" -storepass android -keypass android -alias msh -keyalg RSA -keysize 2048 -validity 9000 -dname CN=Droidmony > /dev/null 2>&1
case $V in release) T=Release;; debug) T=Debug;; *) echo "VARIANT is release or debug"; exit 1;; esac
J=build/jni/arm64-v8a; mkdir -p $J build/assets; sh tools/pack.sh build/assets/msh.bin; cp build/msh $J/libmsh.so; cp build/lib/lib*.so $J/
python3 tools/inside.py pack ${TOOLS:+--must}
rm -rf build/gradle/app/outputs/apk build/gradle/app/intermediates/incremental/package$T # Gradle otherwise puts changed parts into the old file and leaves holes of many megabytes
./gradlew --console=plain -q :shared:jvmTest :app:assemble$T; cp build/gradle/app/outputs/apk/$V/app-$V.apk build/droidmony.apk; python3 tools/inside.py same build/gradle/app/outputs/apk/$V/output-metadata.json; ls -la build/droidmony.apk
