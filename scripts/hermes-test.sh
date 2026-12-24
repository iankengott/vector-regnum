#!/usr/bin/env bash
# Runs one build or test command in the guarded Hermes mirror, under one memory limit.
set -euo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=lib/hermes-common.sh
source "$SCRIPT_DIR/lib/hermes-common.sh"

usage() {
    cat <<'USAGE'
Usage: scripts/hermes-test.sh gametests
       scripts/hermes-test.sh units
       scripts/hermes-test.sh run <command>...

Run hermes-sync.sh first when local sources have changed. The whole output stays on
Hermes in build/hermes-<name>.log. This never cleans build/.

VR_HERMES_MEMORY_GB    limit for the whole job, Java children included (default 6)
VR_HERMES_HEADROOM_GB  memory that must stay free beside it (default 5)
VR_HERMES_SECONDS      time limit (default 600)
USAGE
}

case "${1:-}" in
    gametests) name=gametests; job=(./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx1500m runGameTestServer) ;;
    units) name=units; job=(./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx1500m test) ;;
    run) shift; (( $# )) || { usage >&2; exit 1; }; name=run; job=("$@") ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; exit 1 ;;
esac
limit=${VR_HERMES_MEMORY_GB:-6} headroom=${VR_HERMES_HEADROOM_GB:-5} seconds=${VR_HERMES_SECONDS:-600}
[[ "$limit" =~ ^[0-9]+$ && "$headroom" =~ ^[0-9]+$ && "$seconds" =~ ^[0-9]+$ ]] \
    && (( limit >= 2 && limit <= 12 && headroom >= 4 )) || vr_die "Limit must be 2 to 12 GB and headroom at least 4 GB"

vr_check_remote_identity
vr_require_remote_marker
# ssh joins its arguments with spaces, so quote each one for the remote shell.
printf -v quoted ' %q' "$VR_REMOTE_DIR" "$limit" "$headroom" "$seconds" "$name" "$VR_DEV_SERVER_PORT" "${job[@]}"
vr_ssh "bash -s --$quoted" <<'REMOTE'
set -euo pipefail
cd -- "$1"; limit=$2 headroom=$3 seconds=$4 name=$5 port=$6; shift 6
available=$(awk '/^MemAvailable:/ {print int($2 / 1024)}' /proc/meminfo)
if (( available < (limit + headroom) * 1024 )); then
    echo "Not enough free memory on Hermes: $available MB. Nothing was started." >&2; exit 75
fi
[[ -z "$(ss -H -ltn "sport = :$port")" ]] || { echo "Port $port is in use on Hermes" >&2; exit 75; }
unit=vector-regnum-tests.service
state=$(systemctl --user show "$unit" -p ActiveState --value)
[[ "$state" == inactive || "$state" == failed ]] || { echo "A test is already running on Hermes" >&2; exit 75; }
java=/usr/lib/jvm/java-21-openjdk-amd64
mkdir -p build
# Heat that earlier runs left in the test world, with a later clock, would fill its table.
[[ "$name" != gametests ]] || rm -rf -- run/gametest/world
echo "HERMES_TEST name=$name available_mb=$available limit_gb=$limit"
code=0
systemd-run --user --unit="$unit" --collect --wait --pipe --quiet --service-type=exec --working-directory="$PWD" \
    -p MemoryMax="${limit}G" -p MemorySwapMax=0 -p OOMPolicy=kill -p OOMScoreAdjust=800 -p CPUWeight=20 -p Nice=10 \
    -p RuntimeMaxSec="$seconds" --setenv=JAVA_HOME="$java" --setenv=PATH="$java/bin:/usr/bin:/bin" \
    "$@" > "build/hermes-$name.log" 2>&1 < /dev/null || code=$?
grep -hE "required tests|LogTestReporter|FAILED|error:|BUILD" "build/hermes-$name.log" | cut -c1-400 || true
echo "HERMES_TEST_DONE name=$name exit=$code log=build/hermes-$name.log"
exit "$code"
REMOTE
