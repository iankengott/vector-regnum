#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd -P)"
readonly SCRIPT_DIR REPO_ROOT

die() {
    printf 'priority 21 verification failed: %s\n' "$*" >&2
    exit 1
}

require_command() {
    command -v "$1" >/dev/null 2>&1 || die "required command is unavailable: $1"
}

resolve_java_21() {
    local java_path java_version java_major task_jdk

    if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then
        java_path="$JAVA_HOME/bin/java"
    elif command -v nix >/dev/null 2>&1; then
        task_jdk="$(nix eval --raw nixpkgs#jdk21.outPath)"
        java_path="$task_jdk/bin/java"
        export JAVA_HOME="$task_jdk"
        export PATH="$task_jdk/bin:$PATH"
    elif command -v java >/dev/null 2>&1; then
        java_path="$(command -v java)"
    else
        die 'Java 21 is unavailable'
    fi

    java_version="$($java_path -version 2>&1 | grep -m1 version)"
    java_major="$(sed -E 's/.*version "([0-9]+).*/\1/' <<< "$java_version")"
    [[ "$java_major" == "21" ]] || die "Java 21 is required; found $java_version"
}

require_symbol() {
    local description="$1"
    local pattern="$2"
    shift 2
    grep -rqE -- "$pattern" "$@" || die "$description is missing"
}

cd -- "$REPO_ROOT"
require_command jq
resolve_java_21

readonly -a AFFINITY_FILES=(
    "$REPO_ROOT/src/main/resources/data/vector_regnum/elemental_affinities.json"
    "$REPO_ROOT/data/vector_regnum/elemental_affinities.json"
)
affinity_file=''
for candidate in "${AFFINITY_FILES[@]}"; do
    if [[ -f "$candidate" ]]; then
        [[ -z "$affinity_file" ]] || die 'elemental_affinities.json exists in more than one data root'
        affinity_file="$candidate"
    fi
done
[[ -n "$affinity_file" ]] ||
    die 'missing data/vector_regnum/elemental_affinities.json'

readonly -a ORDINARY=(water fire air earth lightning time space light dark nature ice sound)
readonly -a RARE=(void)
readonly -a NEUTRAL=(arcane)
readonly -a ALL=("${ORDINARY[@]}" "${RARE[@]}" "${NEUTRAL[@]}")

ordinary_json="$(printf '%s\n' "${ORDINARY[@]}" | jq -Rsc 'split("\n") | map(select(length > 0))')"
rare_json="$(printf '%s\n' "${RARE[@]}" | jq -Rsc 'split("\n") | map(select(length > 0))')"
neutral_json="$(printf '%s\n' "${NEUTRAL[@]}" | jq -Rsc 'split("\n") | map(select(length > 0))')"
jq -e --argjson ordinary "$ordinary_json" --argjson rare "$rare_json" \
    --argjson neutral "$neutral_json" '
    (.schema == 2) and
    (.elements | type == "array" and length == 14 and
        .[0:12] == $ordinary and .[12:13] == $rare and .[13:14] == $neutral)
' "$affinity_file" >/dev/null || die 'schema or elements does not match canonical schema 2'

jq -e '
    ((keys - ["schema", "elements", "bands"]) | length == 0) and
    (.bands | type == "object") and
    (.elements | type == "array")
' "$affinity_file" >/dev/null || die 'affinity JSON has an invalid top-level shape'

expected_keys_json="$(printf '%s\n' "${ALL[@]}" | jq -Rsc 'split("\n") | map(select(length > 0))')"
jq -e --argjson expected "$expected_keys_json" '
    .bands |
    ((keys | sort) == ($expected | sort)) and
    ([.[] | type] | all(. == "object")) and
    ([to_entries[] |
        ((.value | keys - ["centre", "width", "angle"]) | length == 0) and
        (.value.centre | type == "number") and
        (.value.width | type == "number" and . > 0) and
        (if .key == "arcane" then (.value | has("angle") | not)
         else (.value.angle | type == "number") end)
    ] | all)
' "$affinity_file" >/dev/null || die 'bands does not match the canonical 14-element physical band schema'

matrix_size="$(jq -r '.bands | length' "$affinity_file")"
[[ "$matrix_size" == "14" ]] || die "bands must have 14 entries; found $matrix_size"

jq -e '
    ([.bands | keys[]] + [.elements[]]) |
    all((ascii_downcase | contains("frost")) | not)
' "$affinity_file" >/dev/null || die 'Frost appears in the canonical affinity data'

readonly JAVA_SOURCES="$REPO_ROOT/src/main/java"
require_symbol 'separate permanent natural-element API' 'NATURAL_ELEMENT' "$JAVA_SOURCES"
require_symbol 'mutable channel-affinity API' 'MANA_AFFINITY' "$JAVA_SOURCES"
require_symbol 'mutable attunement operation' '(setAffinity|attune|setAttunement|channel)' "$JAVA_SOURCES"
require_symbol 'schema 4 migration' 'CURRENT_SCHEMA[[:space:]]*=[[:space:]]*4' "$JAVA_SOURCES"
require_symbol 'deterministic natural-element selector' \
    '(deterministic[^[:cntrl:]]*natural.?element|natural.?element[^[:cntrl:]]*deterministic|NaturalElementSelector|selectNaturalElement|assignNaturalElement)' \
    "$JAVA_SOURCES"

readonly -a FROST_ALIAS_SOURCES=(
    "$REPO_ROOT/src/main/java/vectorregnum/core/Element.java"
    "$REPO_ROOT/src/main/java/vectorregnum/neoforge/progression/ManaAffinity.java"
    "$REPO_ROOT/src/main/java/vectorregnum/neoforge/multiplayer/PlayerDataMigration.java"
    "$REPO_ROOT/src/main/java/vectorregnum/neoforge/LibrarySpellService.java"
    "$REPO_ROOT/src/main/java/vectorregnum/api/v1/ApiValidation.java"
)

# Frost is only an old name of Ice. Frost as a look, such as a frosted texture, is fine,
# and so are the block states that keep old worlds loading.
mapfile -t frost_files < <(grep -rliE --include='*.java' --exclude='*GameTests.java' \
    '"frost"|Element\.FROST|:frost\b' "$REPO_ROOT/src/main" || true)
for frost_file in "${frost_files[@]}"; do
    case "$frost_file" in
        "${FROST_ALIAS_SOURCES[0]}"|"${FROST_ALIAS_SOURCES[1]}"|"${FROST_ALIAS_SOURCES[2]}"|"${FROST_ALIAS_SOURCES[3]}"|"${FROST_ALIAS_SOURCES[4]}") ;;
        *)
        die "Frost is present outside approved compatibility-alias locations: ${frost_file#"$REPO_ROOT/"}"
        ;;
    esac
done
(( ${#frost_files[@]} > 0 )) || die 'no Frost compatibility alias remains in the approved migration/parser locations'

mapfile -t frost_tests < <(grep -rli --include='*Test.java' '"frost"' "$REPO_ROOT/src/test" || true)
(( ${#frost_tests[@]} > 0 )) || die 'no Frost-to-Ice canonicalization test was found'
for frost_test in "${frost_tests[@]}"; do
    grep -qi 'ice' "$frost_test" || die "Frost test does not prove Ice canonicalization: ${frost_test#"$REPO_ROOT/"}"
done

mapfile -t focused_sources < <(
    find "$REPO_ROOT/src/test/java" -name '*.java' |
        grep -E '/([^/]*(Element|Affinity|Natural|Migration|ManaDrawRules)[^/]*)Test\.java$' |
        sort
)
(( ${#focused_sources[@]} > 0 )) || die 'no focused priority-21 JUnit test classes were found'

test_args=(--no-daemon test)
for test_source in "${focused_sources[@]}"; do
    test_class="${test_source#"$REPO_ROOT/src/test/java/"}"
    test_class="${test_class%.java}"
    test_class="${test_class//\//.}"
    test_args+=(--tests "$test_class")
done
./gradlew "${test_args[@]}"

find src -type f -name '*.json' -print0 | xargs -0 -r -n1 jq empty
find scripts -type f -name '*.sh' -print0 | xargs -0 -r -n1 bash -n
# A copy made for tests has no history to compare with.
[[ ! -e .git ]] || git diff --check

printf 'PRIORITY21_VERIFY_OK matrix=%s rows=%s focused_tests=%s schema=4\n' \
    "${affinity_file#"$REPO_ROOT/"}" "$matrix_size" "${#focused_sources[@]}"
