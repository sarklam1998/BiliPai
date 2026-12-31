#!/usr/bin/env bash
# Local equivalent of the TV build job. Only tag builds get release signing in CI.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

case "${1:-Debug}" in
  Debug|Release) variant="${1:-Debug}" ;;
  *) echo 'Usage: scripts/ci_verify.sh [Debug|Release]' >&2; exit 2 ;;
esac

python3 -B scripts/check_tv_architecture.py
./gradlew --configure-on-demand -PtvArm64Only=true \
  :app-tv:testDebugUnitTest ":app-tv:assemble$variant"
