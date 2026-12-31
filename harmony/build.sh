#!/bin/sh
# build.sh: compiles Droidmony's app for HarmonyOS, into tools/inside.zip, which belongs into the same commit; tools/inside.py puts it into the app, with the app's version. Needs DevEco Studio (DEVECO: its folder Contents)
cd "$(dirname "$0")"; C=${DEVECO:-/Applications/DevEco-Studio.app/Contents}; [ -d "$C/tools/hvigor" ] || { echo "DevEco Studio is not there: tools/inside.zip stays as it is" >&2; exit 0; }
export DEVECO_SDK_HOME="$C/sdk" JAVA_HOME="$C/jbr/Contents/Home" NODE_HOME="$C/tools/node" PATH="$C/tools/node/bin:$C/tools/hvigor/bin:$C/jbr/Contents/Home/bin:$PATH"; W=../build/harmony; mkdir -p $W
# hvigor puts its results beside the sources: work on a copy
rsync -a --delete --exclude build --exclude .hvigor --exclude oh_modules ./ $W/; cd $W; rm -f entry/build/default/outputs/default/*.hap
hvigorw assembleHap --mode module -p product=default -p buildMode=release --no-daemon --analyze=false > build.log 2>&1; F=entry/build/default/outputs/default/entry-default-unsigned.hap; [ -f $F ] || { grep -E "ERROR|error|Error Message" build.log | head -40 >&2; exit 1; }; python3 ../../tools/inside.py keep "$PWD/$F"
