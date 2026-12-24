#!/usr/bin/env bash
# Run in a guarded test copy (scripts/lib/test-host.sh), outside the ordinary GameTest suite.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
# shellcheck source=lib/test-host.sh
source scripts/lib/test-host.sh
vr_require_test_host || { echo "Not a guarded test copy: $PWD" >&2; exit 1; }
export JAVA_TOOL_OPTIONS=-Dneoforge.enabledGameTestNamespaces=vector_regnum_multiplayer_restart_trial
mkdir -p build
logs=$(mktemp -d "$PWD/build/multiplayer-restart.XXXXXXXX")
trial_id=$(</proc/sys/kernel/random/uuid)
[[ "$trial_id" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]
printf 'Multiplayer restart logs in %s (id=%s)\n' "$logs" "$trial_id"
run_phase() {
    local phase="$1"
    local marker="$2"
    VR_MULTIPLAYER_PHASE="$phase" VR_MULTIPLAYER_ID="$trial_id" ./gradlew --no-daemon runGameTestServer > "$logs/$phase.log" 2>&1 || {
        tail -50 "$logs/$phase.log" >&2
        exit 1
    }
    grep -E 'All 1 required tests? passed' "$logs/$phase.log"
    grep -F -- "$marker" "$logs/$phase.log"
}
run_phase write "MULTIPLAYER_WRITTEN id=$trial_id"
run_phase read "MULTIPLAYER_RESTORED id=$trial_id"
