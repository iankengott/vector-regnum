#!/usr/bin/env bash
# Run in a guarded test copy (scripts/lib/test-host.sh), outside the ordinary GameTest suite.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
# shellcheck source=lib/test-host.sh
source scripts/lib/test-host.sh
vr_require_test_host || { echo "Not a guarded test copy: $PWD" >&2; exit 1; }
scenario="${1:-paid}"
[[ "$scenario" =~ ^(paid|replaced|same_type|unpaid|crash_collapsed|crash_emitted)$ ]]
export JAVA_TOOL_OPTIONS=-Dneoforge.enabledGameTestNamespaces=vector_regnum_effect_restart_trial
unset VR_EFFECT_RECEIPT
mkdir -p build
logs=$(mktemp -d "$PWD/build/effect-restart.XXXXXXXX")
trial_id=$(</proc/sys/kernel/random/uuid)
[[ "$trial_id" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]
printf 'Effect restart logs in %s (id=%s scenario=%s)\n' "$logs" "$trial_id" "$scenario"
file=run/gametest/world/data/vector_regnum_persistent_effects.dat
run_phase() {
    local phase="$1" marker="$2" receipt="${3-}"
    local -a extra=()
    [[ -z "$receipt" ]] || extra=("VR_EFFECT_RECEIPT=$receipt")
    env VR_EFFECT_PHASE="$phase" VR_EFFECT_ID="$trial_id" VR_EFFECT_SCENARIO="$scenario" "${extra[@]}" \
        ./gradlew --no-daemon runGameTestServer > "$logs/$phase.log" 2>&1 || {
        tail -50 "$logs/$phase.log" >&2
        exit 1
    }
    { grep -E 'All 1 required tests? passed' "$logs/$phase.log" &&
        grep -F -- "$marker" "$logs/$phase.log"; } || {
        tail -50 "$logs/$phase.log" >&2
        exit 1
    }
}
# A crash write halts the JVM with status 86 after saving the collapsed record.
crash_phase() {
    local marker="EFFECT_CRASH id=$trial_id scenario=$scenario"
    if env VR_EFFECT_PHASE=write VR_EFFECT_ID="$trial_id" VR_EFFECT_SCENARIO="$scenario" \
        ./gradlew --no-daemon runGameTestServer > "$logs/write.log" 2>&1; then
        tail -50 "$logs/write.log" >&2
        echo "crash write unexpectedly exited cleanly" >&2
        exit 1
    fi
    { grep -F -- "$marker" "$logs/write.log" && grep -E 'exit value 86' "$logs/write.log" &&
        grep -F -- "EFFECT_WRITTEN id=$trial_id scenario=$scenario" "$logs/write.log"; } || {
        tail -50 "$logs/write.log" >&2
        exit 1
    }
}
check_file() {
    [[ -s "$file" && ! -L "$file" ]]
    cp -- "$file" "$logs/$1.dat"
}
if [[ "$scenario" == crash_* ]]; then
    crash_phase
else
    run_phase write "EFFECT_WRITTEN id=$trial_id scenario=$scenario"
fi
[[ "$(grep -c 'EFFECT_RECEIPT=' "$logs/write.log")" == 1 ]]
receipt=$(sed -n 's/^.*EFFECT_RECEIPT=//p' "$logs/write.log")
receipt_re="^${trial_id//-/\\-}(;[a-z_]+=[A-Za-z0-9_.:+-]+){1,40}\$"
[[ "$receipt" =~ $receipt_re ]]
check_file after-write
sha256sum "$logs/after-write.dat" > "$logs/after-write.sha256"
run_phase read "EFFECT_RESTORED id=$trial_id scenario=$scenario" "$receipt"
check_file after-read
effect=$(sed -n 's/^.*;effect=\([0-9a-f-]\{36\}\);.*$/\1/p' <<< "$receipt")
[[ "$effect" =~ ^[0-9a-f-]{36}$ ]]
grep -F -- "EFFECT_ENDED id=$effect" "$logs/read.log"
collapse=$(grep -cF -- "PERSISTENT_EFFECT_COLLAPSE id=$effect" "$logs/read.log" || true)
if [[ "$scenario" == unpaid || "$scenario" == crash_* ]]; then
    [[ "$collapse" == 1 ]]
    grep -F -- "PERSISTENT_EFFECT_COLLAPSE id=$effect" "$logs/read.log" | grep -F 'delivery=offline_world_trace'
    written=$(grep -cF -- "PERSISTENT_EFFECT_COLLAPSE id=$effect" "$logs/write.log" || true)
    case "$scenario" in
        unpaid|crash_collapsed) [[ "$written" == 0 ]] ;;
        crash_emitted)
            # The unrecorded emission replays once, with the same deterministic seed.
            [[ "$written" == 1 ]]
            seed() { grep -F -- "PERSISTENT_EFFECT_COLLAPSE id=$effect" "$1" | sed -n 's/^.* seed=\([-0-9]*\) .*$/\1/p'; }
            [[ -n "$(seed "$logs/write.log")" && "$(seed "$logs/write.log")" == "$(seed "$logs/read.log")" ]]
            ;;
    esac
else
    [[ "$collapse" == 0 ]]
fi
printf 'EFFECT_RESTART_OK id=%s scenario=%s logs=%s\n' "$trial_id" "$scenario" "$logs"
