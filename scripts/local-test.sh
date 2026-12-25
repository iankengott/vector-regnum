#!/usr/bin/env bash
# Runs one build or test job on NixOS in a disposable copy, under one memory limit.
# Ian authorized local runs in place of Hermes on 2026-12-23. This never syncs to
# Hermes, never opens Minecraft's window and never touches the checkout's build/ or run/.
set -euo pipefail

usage() {
    cat <<'USAGE'
Usage: scripts/local-test.sh prepare
       scripts/local-test.sh check
       scripts/local-test.sh restarts [<regnum-progression.jar>]
       scripts/local-test.sh scene <directory>
       scripts/local-test.sh gradle <task or argument>...
       scripts/local-test.sh run <command>...

prepare   copy the working tree to the disposable directory, nothing else
check     unit tests and GameTests side by side, in two copies inside one limited job
restarts  every saved-world restart check, in four copies side by side inside one limited job
scene     a hidden client and server play one scripted scene, see scripts/local-scene.py
gradle    copy, then run Gradle there
run       run a command there without copying first

VR_LOCAL_MEMORY_GB   limit for the whole job, Java children included (default 8)
VR_SCENE_GPU=1       draw on the graphics card instead of in software. VR_SCENE_CARD picks one, as DRI_PRIME does
VR_LOCAL_HEADROOM_GB memory that must stay free for the desktop (default 6)
USAGE
}

[[ "$(hostname)" == nixos && "$(whoami)" == iank ]] || { echo "Only for nixos / iank" >&2; exit 1; }
root=$(cd -- "$(dirname -- "$0")/.." && pwd -P)
[[ -f "$root/build.gradle" && -f "$root/src/main/resources/META-INF/neoforge.mods.toml" || -d "$root/src/main/templates" ]] \
    || { echo "Not the Vector-Regnum checkout: $root" >&2; exit 1; }
copy="$HOME/.cache/vector-regnum-local-test"
unit=vector-regnum-local-test.service
limit=${VR_LOCAL_MEMORY_GB:-8} headroom=${VR_LOCAL_HEADROOM_GB:-6}
[[ "$limit" =~ ^[0-9]+$ && "$headroom" =~ ^[0-9]+$ ]] && (( limit >= 2 && limit <= 12 && headroom >= 4 )) \
    || { echo "Limit must be 2 to 12 GB and headroom at least 4 GB" >&2; exit 1; }

available_mb() { awk '/^MemAvailable:/ {print int($2 / 1024)}' /proc/meminfo; }

prepare() {
    local copy=${1:-$copy}
    [[ ! -L "$copy" ]] || { echo "$copy must not be a link" >&2; exit 1; }
    mkdir -p "$copy"
    if [[ -n "$(ls -A "$copy")" && ! -f "$copy/.vector-regnum-local-test" ]]; then
        echo "$copy exists and is not ours" >&2; exit 1
    fi
    touch "$copy/.vector-regnum-local-test"
    rsync -a --delete --exclude=/.vector-regnum-local-test --exclude=/.git --exclude=/build --exclude=/run \
        --exclude=/.gradle --exclude=/out --exclude=/visual-evidence "$root/" "$copy/"
}

job() {
    local now need state
    now=$(available_mb) need=$(( (limit + headroom) * 1024 ))
    if (( now < need )); then
        echo "Not enough free memory: $now MB of $need MB. Nothing was started." >&2; exit 75
    fi
    state=$(systemctl --user show "$unit" -p ActiveState --value)
    [[ "$state" == inactive || "$state" == failed ]] || { echo "A local test is already running" >&2; exit 75; }
    if pgrep -u "$(id -u)" -x java > /dev/null; then echo "Another Java program is running" >&2; exit 75; fi
    [[ -z "$(ss -H -ltn 'sport = :25575')" ]] || { echo "Port 25575 is in use" >&2; exit 75; }
    local java_home
    # The JDK that this system already contains. Nothing is installed.
    java_home=$(nix-store -qR /run/current-system | grep -E '/[a-z0-9]+-openjdk-21[^/]*$' | head -1)
    [[ -n "$java_home" ]] && "$java_home/bin/java" -version 2>&1 | grep -q 'version "21' || { echo "JDK 21 is needed" >&2; exit 1; }
    echo "LOCAL_TEST host=nixos available_mb=$now limit_gb=$limit headroom_gb=$headroom"
    trap 'systemctl --user stop "$unit" 2>/dev/null || true' EXIT INT TERM
    # Everything the command starts is in this one unit, so the limit is for the sum.
    systemd-run --user --unit="$unit" --collect --wait --pipe --quiet --service-type=exec --expand-environment=no \
        --working-directory="$copy" \
        -p MemoryMax="${limit}G" -p MemorySwapMax=0 -p OOMPolicy=kill -p OOMScoreAdjust=800 \
        -p CPUWeight=20 -p IOWeight=20 -p Nice=10 -p TasksMax=2000 -p RuntimeMaxSec="${VR_LOCAL_SECONDS:-1800}" \
        --setenv=PATH="$java_home/bin:/run/current-system/sw/bin:/etc/profiles/per-user/iank/bin" --setenv=JAVA_HOME="$java_home" --setenv=VECTOR_REGNUM_VISUAL_CHECK=0 --setenv=VR_SCENE_VEIL="${VR_SCENE_VEIL:-1}" --setenv=VR_SCENE_EXTRAS="${VR_SCENE_EXTRAS:-}" --setenv=VR_SCENE_GPU="${VR_SCENE_GPU:-0}" ${VR_SCENE_CARD:+--setenv=DRI_PRIME="$VR_SCENE_CARD"} \
        --setenv=JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=40 \
        "$@" &
    local waiting=$! lowest=$now peak=0 used code=0
    while kill -0 "$waiting" 2>/dev/null; do
        now=$(available_mb)
        (( now >= lowest )) || lowest=$now
        used=$(systemctl --user show "$unit" -p MemoryPeak --value 2>/dev/null || true)
        [[ ! "$used" =~ ^[0-9]+$ ]] || (( used <= peak )) || peak=$used
        if (( now < headroom * 1024 * 3 / 4 )); then
            echo "Stopping: only $now MB left for the desktop" >&2
            systemctl --user stop "$unit" || true
        fi
        sleep 1
    done
    wait "$waiting" || code=$?
    trap - EXIT INT TERM
    echo "LOCAL_TEST_DONE exit=$code peak_mb=$((peak / 1048576)) lowest_available_mb=$lowest"
    return "$code"
}

# Unit test classes run side by side inside the one limited job.
forks() {
    printf '%s\n' 'allprojects { tasks.withType(Test).configureEach { maxParallelForks = 4; maxHeapSize = "1g" } }' \
        > "$1/.local-test.init.gradle"
    # FML rewrites one shared fml.toml whenever a test process starts, so one can read it half written and never start.
    # Then no test of it has run. Only that is tried once more, never a test that failed.
    cat > "$1/.local-test-gradle.sh" <<'EOF'
log=$1; shift
./gradlew --no-daemon "$@" > "$log" 2>&1 && exit 0
code=$?
if grep -q 'Could not start Gradle Test Executor.*ParsingException' "$log" && ! grep -qE '^[A-Za-z].* > .* FAILED' "$log"; then
    echo "LOCAL_TEST_AGAIN a test process read fml.toml while another wrote it"
    ./gradlew --no-daemon "$@" > "$log" 2>&1; code=$?
fi
exit $code
EOF
}

case "${1:-}" in
    prepare) prepare; echo "Copied to $copy" ;;
    check)
        # Each half has its own build directory. The memory limit covers both.
        prepare; prepare "$copy-unit"; forks "$copy"; forks "$copy-unit"
        # What earlier runs left in the test world, with a later clock, would fill its heat table.
        rm -rf -- "$copy/run/gametest/world"
        job bash -c '
            half() {
                cd "$1" && bash .local-test-gradle.sh "$1/build/$2.log" "${@:3}"
                local code=$?
                grep -hE "tests completed|required tests|FAILED|LogTestReporter|error:|BUILD" "$1/build/$2.log" | cut -c1-400
                echo "LOCAL_CHECK $2 exit=$code log=$1/build/$2.log"
                return $code
            }
            mkdir -p "$0/build" "$0-unit/build"
            half "$0" gametests -Dorg.gradle.jvmargs=-Xmx1500m runGameTestServer & games=$!
            half "$0-unit" units --init-script .local-test.init.gradle -Dorg.gradle.jvmargs=-Xmx1500m test & units=$!
            code=0; wait $games || code=1; wait $units || code=1; exit $code' "$copy" ;;
    restarts)
        jar=${2:-}
        [[ -z "$jar" ]] || { jar=$(readlink -e -- "$jar") && [[ "$(basename -- "$jar")" == regnum-progression-*.jar ]]; } \
            || { echo "Not a regnum-progression JAR: $2" >&2; exit 1; }
        for lane in "" -unit -c -d; do prepare "$copy$lane"; done
        # shellcheck disable=SC2016 # expanded inside the job
        job bash -c '
            lane() {
                cd "$1" || return 1; shift
                mkdir -p build
                local one code=0
                for one in "$@"; do
                    # One argument at most follows the name. A path may hold spaces.
                    if bash "scripts/hermes-${one%%:*}.sh" ${one#*:} > "build/${one%%:*}.log" 2>&1; then echo "LOCAL_RESTART ${one%%:*} ${one#*:} ok"
                    else code=1; echo "LOCAL_RESTART ${one%%:*} ${one#*:} FAILED"; tail -15 "build/${one%%:*}.log"; fi
                done
                return $code
            }
            IFS=
            pids=()
            lane "$0" device-restart: tablet-restart: effect-restart:paid & pids+=($!)
            lane "$0-unit" multiplayer-restart: carrier-restart: effect-restart:replaced & pids+=($!)
            lane "$0-c" effect-restart:same_type effect-restart:unpaid ${1:+"companion-trial:$1"} & pids+=($!)
            lane "$0-d" effect-restart:crash_collapsed effect-restart:crash_emitted & pids+=($!)
            code=0; for pid in "${pids[@]}"; do wait "$pid" || code=1; done; exit $code' "$copy" "$jar" ;;
    scene)
        [[ -f "${2:-}/steps.txt" ]] || { echo "No steps.txt in ${2:-}" >&2; exit 1; }
        scene=$(readlink -e -- "$2")
        prepare
        code=0; job python3 scripts/local-scene.py "$scene" || code=$?
        (( code == 0 )) || tail -n 15 "$copy"/run/scene/{server,client}.log >&2 || true
        exit "$code" ;;
    gradle)
        shift; (( $# )) || { usage >&2; exit 1; }
        prepare
        forks "$copy"
        mkdir -p "$copy/build"
        code=0; job bash .local-test-gradle.sh "$copy/build/gradle.log" --init-script .local-test.init.gradle -Dorg.gradle.jvmargs=-Xmx2G -Dorg.gradle.workers.max=4 "$@" || code=$?
        cat "$copy/build/gradle.log"; exit "$code" ;;
    run)
        shift; (( $# )) || { usage >&2; exit 1; }
        [[ -f "$copy/.vector-regnum-local-test" ]] || { echo "Run prepare first" >&2; exit 1; }
        job "$@" ;;
    -h|--help) usage ;;
    *) usage >&2; exit 1 ;;
esac
