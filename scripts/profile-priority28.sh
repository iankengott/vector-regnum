#!/usr/bin/env bash
set -euo pipefail

repo_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd -- "$repo_dir"

if [[ "$(hostname)" != "ian-kengott-GF63-Thin-11SC" || "$(whoami)" != "ian-kengott" ]]; then
  echo "Priority 28 profiling must run on the documented Hermes host." >&2
  exit 1
fi

hermes_java_home=/usr/lib/jvm/java-21-openjdk-amd64
export JAVA_HOME="$hermes_java_home"
export PATH="$hermes_java_home/bin:/usr/bin:/bin"

java_version="$(java -version 2>&1 | sed -n '1p')"
java_major="$(sed -E 's/.*version "([0-9]+).*/\1/' <<< "$java_version")"
[[ "$java_major" == "21" ]] || {
  echo "Hermes must use JDK 21; found: $java_version" >&2
  exit 1
}

./gradlew --no-daemon test \
  --rerun-tasks \
  --tests vectorregnum.neoforge.profiling.Priority28ProfileReportTest

report="$repo_dir/build/minecraft-junit/build/reports/priority28-profile.tsv"
test -s "$report"
expected_header=$'profile_version\tscenario\tcase\toperations\tticks\tmax_operations_per_tick\texternal_calls\tbound\tdetails\tdigest'
[[ "$(sed -n '1p' "$report")" == "$expected_header" ]] || {
  echo "Priority 28 profile has an unexpected TSV header: $report" >&2
  exit 1
}

awk -F $'\t' '
  NR == 1 { next }
  /^#/ { next }
  NF != 10 || $1 != "priority28-v1" || $4 !~ /^[0-9]+$/ || $5 !~ /^[0-9]+$/ \
      || $6 !~ /^[0-9]+$/ || $7 !~ /^[0-9]+$/ || $8 !~ /^[0-9]+$/ \
      || length($10) != 64 || $10 ~ /[^0-9a-f]/ { exit 1 }
  $2 == "semantic_lowering" && $3 != "all_20_summary" { spells++ }
  END {
    if (spells != 20) exit 1
  }
' "$report"

grep -Eq $'^# profile_digest\t[0-9a-f]{64}$' "$report"
cat "$report"
printf 'sha256: '
sha256sum "$report" | awk '{print $1}'
timings="${report%/*}/priority28-timings.tsv"
[[ -s "$timings" && "$(wc -l < "$timings")" == 21 ]]
cat "$timings"
