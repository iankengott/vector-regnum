#!/usr/bin/env bash
set -euo pipefail

repo_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd -- "$repo_dir"

if [[ "$(hostname)" != "ian-kengott-GF63-Thin-11SC" \
        || "$(whoami)" != "ian-kengott" ]]; then
    printf 'The priority-28 balance report must run on the documented Hermes host.\n' >&2
    exit 1
fi

hermes_java_home=/usr/lib/jvm/java-21-openjdk-amd64
export JAVA_HOME="$hermes_java_home"
export PATH="$hermes_java_home/bin:/usr/bin:/bin"

./gradlew --no-daemon test --rerun-tasks \
    --tests vectorregnum.neoforge.progression.Priority28BalanceReportTest

report="$repo_dir/build/minecraft-junit/build/reports/priority28-balance.tsv"
[[ -s "$report" ]] || {
    printf 'Priority-28 balance report was not written: %s\n' "$report" >&2
    exit 1
}
sed -n '1,40p' "$report"
sha256sum -- "$report"
