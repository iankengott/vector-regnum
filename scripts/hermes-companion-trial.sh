#!/usr/bin/env bash
# Run in a guarded test copy (scripts/lib/test-host.sh): scripts/hermes-companion-trial.sh <regnum-progression.jar>
# Loads one real companion JAR beside this build in its own game directory and world, so the
# ordinary GameTest world never sees the companion's items or player data.
set -euo pipefail
jar=$(readlink -f -- "${1:?path to the regnum-progression JAR}")
cd -- "$(dirname -- "$0")/.."
# shellcheck source=lib/test-host.sh
source scripts/lib/test-host.sh
vr_require_test_host || { echo "Not a guarded test copy: $PWD" >&2; exit 1; }
[[ -f "$jar" && "$(basename -- "$jar")" == regnum-progression-*.jar ]]
export JAVA_TOOL_OPTIONS=-Dneoforge.enabledGameTestNamespaces=vector_regnum_companion_trial
mkdir -p build
trial=$(mktemp -d "$PWD/build/companion-trial.XXXXXXXX")
mkdir -p "$trial/game/mods"
cp -- "$jar" "$trial/game/mods/"
sha256sum "$trial/game/mods/"*.jar
./gradlew --no-daemon runGameTestServer -Pvector_regnum_gametest_game_dir="$trial/game" > "$trial/run.log" 2>&1 || {
    grep -nE 'failed at|error:' "$trial/run.log" | head -20 >&2
    printf 'Full log: %s\n' "$trial/run.log" >&2
    exit 1
}
grep -E 'All 1 required tests? passed' "$trial/run.log"
grep -oE 'Regnum Progression linked to .*|COMPANION_PROGRESSION.*' "$trial/run.log"
grep -q COMPANION_PROGRESSION_OK "$trial/run.log"
printf 'COMPANION_TRIAL_OK log=%s\n' "$trial/run.log"
