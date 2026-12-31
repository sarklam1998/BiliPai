#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

case "${1:-}" in
  performance|style) tasks=(:app-tv:lintDebug "-Pbili.ciChecks=$1") ;;
  correctness)
    python3 -B scripts/check_tv_architecture.py
    tasks=(:app-tv:testDebugUnitTest)
    ;;
  *) echo 'Usage: scripts/ci_quality.sh {performance|correctness|style} [Gradle options...]' >&2; exit 2 ;;
esac
shift
if [[ -n "${CI_GRADLE_MAX_WORKERS:-}" ]]; then
  tasks+=("--max-workers=$CI_GRADLE_MAX_WORKERS")
fi
./gradlew --configure-on-demand -PtvArm64Only=true "${tasks[@]}" --console=plain "$@"
