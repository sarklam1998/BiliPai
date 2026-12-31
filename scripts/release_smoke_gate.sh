#!/usr/bin/env bash
# Verify the signed TV release locally or on CI, without a device.
set -euo pipefail
apk="${1:?Usage: scripts/release_smoke_gate.sh SIGNED_TV_APK}"
bt="${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}/build-tools/37.0.0"

"$bt/apksigner" verify --verbose "$apk"
"$bt/zipalign" -c -P 16 4 "$apk"
info=$("$bt/aapt2" dump badging "$apk")
grep -F "package: name='com.android.bilipai.tv'" <<< "$info"
grep -F "leanback-launchable-activity: name='com.android.bilipai.tv.TvActivity'" <<< "$info"
grep -Fx "uses-permission: name='android.permission.REQUEST_INSTALL_PACKAGES'" <<< "$info"
grep -Fx "minSdkVersion:'26'" <<< "$info"
grep -E "^native-code: +'arm64-v8a' *$" <<< "$info"
if grep -q '^application-debuggable' <<< "$info"; then
  echo 'Refusing a debuggable release APK.' >&2
  exit 1
fi
