#!/usr/bin/env bash
# Write only the tv-build JSON to stdout. Verification logs go to stderr.
set -euo pipefail
ks="${1:?Usage: scripts/sign_tv_release.sh KEYSTORE OUTPUT_DIR}"
out="${2:?Missing output directory}"
bt="${ANDROID_HOME:?Missing Android SDK}/build-tools/37.0.0"
dir=app-tv/build/outputs/apk/release
metadata="$dir/output-metadata.json"

build=$(jq -ce '
  select(.applicationId == "com.android.bilipai.tv" and .variantName == "release")
  | select((.elements | length) == 2)
  | select(([.elements[].versionCode] | unique | length) == 1)
  | select(([.elements[].versionName] | unique | length) == 1)
  | {appId:.applicationId, versionName:.elements[0].versionName,
     versionCode:.elements[0].versionCode, artifacts:[]}
' "$metadata")
mkdir -p "$out"
stage=$(mktemp -d "$out/.tv-sign.XXXXXX")
trap 'rm -rf "$stage"' EXIT
for abi in arm64-v8a armeabi-v7a; do
  file=$(jq -er --arg abi "$abi" '
    .elements[] | select((.filters | length) == 1 and
      .filters[0].filterType == "ABI" and .filters[0].value == $abi)
    | .outputFile | select(test("^[a-zA-Z0-9_.-]+\\.apk$"))
  ' "$metadata")
  name="BiliPai-TV-$abi.apk"
  "$bt/apksigner" sign --ks "$ks" --ks-key-alias "${KEY_ALIAS:?}" \
    --ks-pass env:STORE_PASSWORD --key-pass env:KEY_PASSWORD --v4-signing-enabled false \
    --out "$stage/$name" "$dir/$file" >&2
  bash scripts/release_smoke_gate.sh "$stage/$name" >&2
  digest=$(sha256sum "$stage/$name" | cut -d' ' -f1)
  build=$(jq -ce --arg name "$name" --arg sha "$digest" \
    '.artifacts += [{name:$name, sha256:$sha}]' <<< "$build")
done
mv "$stage"/*.apk "$out/"
printf '%s\n' "$build"
