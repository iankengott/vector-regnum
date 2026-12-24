#!/usr/bin/env bash
# Run in a guarded test copy (scripts/lib/test-host.sh), outside the ordinary GameTest suite.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
# shellcheck source=lib/test-host.sh
source scripts/lib/test-host.sh
vr_require_test_host || { echo "Not a guarded test copy: $PWD" >&2; exit 1; }
export JAVA_TOOL_OPTIONS=-Dneoforge.enabledGameTestNamespaces=vector_regnum_carrier_linked_trial
mkdir -p build
logs=$(mktemp -d "$PWD/build/carrier-restart.XXXXXXXX")
printf 'Carrier restart logs in %s\n' "$logs"
run_phase() {
    VR_CARRIER_CHECKPOINT="$1" ./gradlew --no-daemon runGameTestServer > "$logs/$2.log" 2>&1 || {
        tail -50 "$logs/$2.log" >&2
        exit 1
    }
    grep -E 'All 1 required tests? passed' "$logs/$2.log"
}
run_phase write write
receipt=$(sed -n 's/^.*CARRIER_PROVISION=//p' "$logs/write.log")
[[ "$receipt" =~ ^([0-9a-f-]{36},){3}(-?[0-9]+,){5}-?[0-9]+$ ]]
IFS=, read -r owner token generation sites <<< "$receipt"
file="run/gametest/world/data/vector_regnum_trial_$generation.dat"
[[ -s "$file" && ! -L "$file" ]]
sha256sum "$file" > "$logs/checkpoint.sha256"
run_phase "$receipt" read
grep -F "CARRIER_SUSPENDED=$generation revision=3 quanta=4608" "$logs/read.log"
sha256sum -c "$logs/checkpoint.sha256"
