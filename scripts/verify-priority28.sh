#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd -P)"

die() { printf 'priority 28 verification failed: %s\n' "$*" >&2; exit 1; }
require_symbol() {
    local description="$1" pattern="$2"; shift 2
    rg -q -- "$pattern" "$@" || die "$description is missing"
}

cd -- "$REPO_ROOT"
[[ "$(hostname)" == "ian-kengott-GF63-Thin-11SC" \
        && "$(whoami)" == "ian-kengott" ]] \
    || die 'the focused verifier must run on the documented Hermes host'
command -v jq >/dev/null 2>&1 || die 'jq is required'
command -v rg >/dev/null 2>&1 || die 'rg is required'

readonly GAME_TEST="src/main/java/vectorregnum/neoforge/gametest/Priority28GameTests.java"
readonly TUNING="src/main/java/vectorregnum/core/balance/BalanceTuning.java"
readonly CAST_GUARD="src/main/java/vectorregnum/neoforge/multiplayer/CastAbuseGuard.java"
readonly REQUEST_GUARD="src/main/java/vectorregnum/neoforge/multiplayer/PlayerRequestRateLimiter.java"
readonly SEMANTIC="src/main/java/vectorregnum/neoforge/SemanticSpellExecutor.java"
readonly VM_SERVICE="src/main/java/vectorregnum/neoforge/NeoForgeVmService.java"
readonly GEOLOGY="src/main/resources/data/vector_regnum/worldgen/placed_feature/natural_crystal.json"

for required in "$GAME_TEST" "$TUNING" "$CAST_GUARD" "$REQUEST_GUARD" \
        "$SEMANTIC" "$VM_SERVICE" "$GEOLOGY" \
        docs/PRIORITY_28_IMPLEMENTATION_CONTRACT.md \
        docs/PRIORITY_28_DECISIONS.tsv \
        scripts/profile-priority28.sh scripts/report-priority28-balance.sh \
        scripts/priority28-pack-gate.sh; do
    [[ -f "$required" ]] || die "required artifact is missing: $required"
done

require_symbol 'canonical floor tuning' \
    'new CastCost\(1\.0, 5\.0, 0\.25, 0\.25\)' "$TUNING"
require_symbol 'canonical reagent potency' \
    'ReagentKind\.CASTING_TIME, CastCost\.forKind\(ReagentKind\.CASTING_TIME, 4\.0\)' "$TUNING"
require_symbol 'global active-cast cap' 'MAX_ACTIVE_GLOBAL[[:space:]]*=[[:space:]]*32' "$CAST_GUARD"
require_symbol 'global cast-start cap' \
    'MAX_STARTS_GLOBAL_PER_WINDOW[[:space:]]*=[[:space:]]*128' "$CAST_GUARD"
require_symbol 'bounded request actor map' \
    'MAX_TRACKED_PLAYERS[[:space:]]*=[[:space:]]*1_024' "$REQUEST_GUARD"
require_symbol 'bounded semantic entity query' \
    'MAX_ENTITY_CANDIDATES[[:space:]]*=[[:space:]]*256' "$SEMANTIC"
require_symbol 'bounded mature-crop scan' \
    'MAX_MATURE_CROP_BLOCKS_EXAMINED[[:space:]]*=[[:space:]]*4_096' "$SEMANTIC"
require_symbol 'single-cast disruption selection' 'oldestUncancelledCast' "$VM_SERVICE"
require_symbol 'priority 28 visual checkpoint' 'milestone=priority_28' \
    src/main/java/vectorregnum/neoforge/DevShowcaseController.java

jq -e '
  .placement[] |
  select(.type == "minecraft:height_range") |
  .height.min_inclusive.absolute == -56 and
  .height.max_inclusive.absolute == 20
' "$GEOLOGY" >/dev/null || die 'natural-crystal placed-feature height is not -56..20'

game_test_count="$(rg -c '@GameTest\b' "$GAME_TEST" || true)"
[[ "$game_test_count" == 6 ]] \
    || die "expected 6 Priority 28 GameTests, found $game_test_count"

export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:/usr/bin:/bin"
java_major="$(java -version 2>&1 | sed -nE '1s/.*version "([0-9]+).*/\1/p')"
[[ "$java_major" == 21 ]] || die 'Hermes JDK 21 is required'

./gradlew --no-daemon test \
    --tests vectorregnum.core.balance.BalanceTuningTest \
    --tests vectorregnum.neoforge.CastingConfigTest \
    --tests vectorregnum.neoforge.multiplayer.CastAbuseGuardTest \
    --tests vectorregnum.neoforge.multiplayer.PlayerRequestRateLimiterTest \
    --tests vectorregnum.neoforge.Priority28SafetySourceTest \
    --tests vectorregnum.neoforge.progression.Priority28BalanceReportTest \
    --tests vectorregnum.neoforge.profiling.Priority28ProfileReportTest

find src -type f -name '*.json' -print0 | xargs -0 -r -n1 jq empty
find scripts -type f -name '*.sh' -print0 | xargs -0 -r -n1 bash -n
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    git diff --check
fi

printf 'PRIORITY28_VERIFY_OK junit_classes=7 gametests=6 global_active=32 global_starts=128\n'
