#!/usr/bin/env bash
# Run in a guarded test copy (scripts/lib/test-host.sh), outside the ordinary GameTest suite.
# Two JVMs: the write phase places a real carved tablet, installs it with one paid activation and
# logs the owner out; the read phase reloads the saved world and checks that the tablet identity
# survived, nothing replays, a visitor's activation pays the visitor once, and the returning owner
# pays exactly one more write-equal debit with no duplicate payment.
# A second tablet is replaced before the restart. The primary is replaced after it.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
# shellcheck source=lib/test-host.sh
source scripts/lib/test-host.sh
vr_require_test_host || { echo "Not a guarded test copy: $PWD" >&2; exit 1; }
export JAVA_TOOL_OPTIONS=-Dneoforge.enabledGameTestNamespaces=vector_regnum_tablet_restart_trial
unset VR_TABLET_RECEIPT
mkdir -p build
logs=$(mktemp -d "$PWD/build/tablet-restart.XXXXXXXX")
trial_id=$(</proc/sys/kernel/random/uuid)
[[ "$trial_id" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]
printf 'Tablet restart logs in %s (id=%s)\n' "$logs" "$trial_id"
thermal=run/gametest/world/data/vector_regnum_thermal_v1.dat
run_phase() {
    local phase="$1" marker="$2" receipt="${3-}"
    local -a extra=()
    [[ -z "$receipt" ]] || extra=("VR_TABLET_RECEIPT=$receipt")
    env VR_TABLET_PHASE="$phase" VR_TABLET_ID="$trial_id" "${extra[@]}" \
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
check_file() {
    [[ -s "$thermal" && ! -L "$thermal" ]]
    cp -- "$thermal" "$logs/$1.dat"
}
require_stage() {
    grep -F -- "TABLET_STEP id=$trial_id stage=$1" "$logs/$2.log" > /dev/null || {
        printf 'missing stage %s in %s phase\n' "$1" "$2" >&2
        tail -50 "$logs/$2.log" >&2
        exit 1
    }
}
run_phase write "TABLET_WRITTEN id=$trial_id"
[[ "$(grep -c 'TABLET_RECEIPT=' "$logs/write.log")" == 1 ]]
receipt=$(sed -n 's/^.*TABLET_RECEIPT=//p' "$logs/write.log")
receipt_re="^${trial_id//-/\\-}(;[a-z_]+=[A-Za-z0-9_.:+-]+){1,40}\$"
[[ "$receipt" =~ $receipt_re ]]
for stage in write_placed write_paid write_replaced write_logged_out write_saved; do
    require_stage "$stage" write
done
check_file after-write
sha256sum "$logs/after-write.dat" > "$logs/after-write.sha256"
run_phase read "TABLET_RESTORED id=$trial_id" "$receipt"
for stage in read_start read_restored visitor_unchanged visitor_activated visitor_left owner_returned owner_settled no_duplicate \
        pre_replacement_activated post_tablet_replaced post_replacement_settled replacement_verified; do
    require_stage "$stage" read
done
check_file after-read
printf 'TABLET_RESTART_OK id=%s logs=%s\n' "$trial_id" "$logs"
