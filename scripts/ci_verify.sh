#!/usr/bin/env bash
# Local equivalent of the TV build job. Only tag builds get release signing in CI.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

case "${1:-Debug}" in
  Debug|Release) variant="${1:-Debug}" ;;
  *) echo 'Usage: scripts/ci_verify.sh [Debug|Release]' >&2; exit 2 ;;
esac

python3 -B scripts/check_tv_architecture.py
./gradlew --configure-on-demand \
  :app-tv:testDebugUnitTest ":app-tv:assemble$variant"

for abi in arm64-v8a armeabi-v7a; do
  apk="app-tv/build/outputs/apk/debug/app-tv-$abi-debug.apk"
  if [[ "$variant" == Release ]]; then
    apk="app-tv/build/outputs/apk/release/app-tv-$abi-release-unsigned.apk"
  fi
  [[ -s "$apk" ]] || { echo "Missing TV APK: $apk" >&2; exit 1; }
done
