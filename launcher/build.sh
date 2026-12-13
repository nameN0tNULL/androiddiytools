#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
TOOLS="$(pwd)/../tools"
SDK="${ANDROID_SDK_ROOT:-$TOOLS/android-sdk}"
if [[ -z ${JAVA_HOME:-} ]]; then
  J=$(find "$TOOLS/jdk" -type f -path '*/bin/java' | head -1)
  export JAVA_HOME="${J%/bin/java}"
fi
export PATH="$JAVA_HOME/bin:$PATH"
BT="$SDK/build-tools/34.0.0"; JAR="$SDK/platforms/android-34/android.jar"
[[ -x "$BT/aapt2" && -f "$JAR" ]] || { echo 'Missing Android SDK platform 34/build-tools 34.0.0'; exit 1; }
mkdir -p build/classes build/dex
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o build/base.apk
javac -source 8 -target 8 -classpath "$JAR" -d build/classes $(find src -name '*.java')
"$BT/d8" --min-api 26 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../base.apk classes.dex)
if [[ -f native/lib/armeabi-v7a/libhev-socks5-tunnel.so ]]; then
  (cd native && zip -q ../build/base.apk lib/armeabi-v7a/libhev-socks5-tunnel.so assets/hev-LICENSE.txt)
else
  echo "Missing ARMv7 proxy core"; exit 1
fi
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk
if [[ ! -f build/dev.keystore ]]; then keytool -genkeypair -keystore build/dev.keystore -storepass android -keypass android -alias tvlite-dev -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=TV Lite local development' >/dev/null 2>&1; fi
"$BT/apksigner" sign --ks build/dev.keystore --ks-pass pass:android --key-pass pass:android --out build/tv-lite-home.apk build/aligned.apk
"$BT/apksigner" verify --verbose build/tv-lite-home.apk
ls -lh build/tv-lite-home.apk
