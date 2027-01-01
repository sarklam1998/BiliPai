#!/usr/bin/env bash
# Verify the signed TV release locally or on CI, without a device.
set -euo pipefail
apk="${1:?Usage: scripts/release_smoke_gate.sh SIGNED_TV_APK}"
bt="${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}/build-tools/37.0.0"

# Pin the public ABTV signing certificate used for TV beta.2. A different valid
# signer would pass Android verification but break upgrades for existing users.
abtv_cert=dc44635fab28203194c02ff7abbcf3d6ea8cdc079156102aa43ef7b26f8be092
verified=$("$bt/apksigner" verify --verbose --print-certs "$apk")
signer=$(awk '/certificate SHA-256 digest:/ {print tolower($NF)}' <<< "$verified")
if [[ "$signer" != "$abtv_cert" ]]; then
  echo 'TV release must use the ABTV signing certificate.' >&2
  exit 1
fi
echo 'Verified APK signature and ABTV signing certificate.'
"$bt/zipalign" -c -P 16 4 "$apk"
info=$("$bt/aapt2" dump badging "$apk")
grep -F "package: name='com.android.bilipai.tv'" <<< "$info"
grep -F "leanback-launchable-activity: name='com.android.bilipai.tv.TvActivity'" <<< "$info"
grep -Fx "uses-permission: name='android.permission.REQUEST_INSTALL_PACKAGES'" <<< "$info"
grep -Fx "minSdkVersion:'28'" <<< "$info"
case "${apk##*/}" in
  BiliPai-TV-arm64-v8a.apk) abi=arm64-v8a ;;
  BiliPai-TV-armeabi-v7a.apk) abi=armeabi-v7a ;;
  *) echo "Unexpected TV release filename: ${apk##*/}" >&2; exit 1 ;;
esac
grep -E "^native-code: +'$abi' *$" <<< "$info"
if grep -q '^application-debuggable' <<< "$info"; then
  echo 'Refusing a debuggable release APK.' >&2
  exit 1
fi
