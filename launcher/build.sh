#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
gradle --no-daemon testDebugUnitTest assembleDebug --stacktrace
mkdir -p build
cp build/outputs/apk/debug/launcher-debug.apk build/tv-lite-home.apk
"$ANDROID_SDK_ROOT/build-tools/34.0.0/apksigner" verify --verbose build/tv-lite-home.apk
ls -lh build/tv-lite-home.apk
