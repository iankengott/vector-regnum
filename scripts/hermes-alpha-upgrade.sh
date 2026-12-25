#!/usr/bin/env bash
# Exercise the September pack save without staging over the original or running the showcase.
set -euo pipefail
source "$(dirname -- "$0")/lib/hermes-common.sh"
vr_require_local_repo "$(vr_repo_root)"
vr_check_remote_identity
vr_require_remote_marker
vr_ssh bash -s -- "$VR_REMOTE_DIR" <<'REMOTE'
set -euo pipefail
cd -- "$1"
[[ "$PWD" == /home/ian-kengott/projects/vector-regnum && ! -L run ]]
java=/usr/lib/jvm/java-21-openjdk-amd64/bin/java
jar="$PWD/build/libs/vector-regnum-$(sed -n 's/^mod_version=//p' gradle.properties).jar"
base="$PWD/run/priority28-pack"
world=vector-regnum-test
server=vector-regnum-dev-server.service
client=vector-regnum-dev-client.service
[[ -f "$jar" && -x "$java" ]]
for unit in "$server" "$client"; do
    [[ "$(systemctl --user show "$unit" -p LoadState --value)" == not-found ]]
done
[[ -z "$(ss -H -ltn 'sport = :25575')" ]]
# Both sides together take about 16 GB. Hermes also runs live services, which
# earlyoom kills when memory runs out, so leave them room or do not start.
available_mb() { awk '/^MemAvailable:/ {print int($2 / 1024)}' /proc/meminfo; }
enough_memory() {
    local now
    now=$(available_mb)
    if (( now < 19000 )); then
        echo "Not enough free memory for the upgrade trial: $now MB of 19000 MB. Nothing was started." >&2
        return 1
    fi
}
enough_memory
systemctl --user show-environment | grep -Fx 'DISPLAY=:0'
for side in server client; do
    echo "d419ae45568ff1871c2b30838c53f414b4dda649961ee5f4fa559bb336d5a715  $base-$side/mods/vector-regnum-priority28.jar" | sha256sum -c -
done
echo "2968b3049fbb28e18bb379bf826d1a3bccb76d27b5c531714f4f3406c6d25285  $base-server/$world/playerdata/380df991-f603-344c-a090-369bad2a924a.dat" | sha256sum -c -
echo "ccc2a21c9f8b9def7557262c1ba63d74d40419abdbbc912cfbab680e5026f61b  $base-server/$world/level.dat" | sha256sum -c -
trial=$(mktemp -d "$PWD/run/alpha-upgrade.XXXXXXXX")
echo "Trial: $trial"
client_java=$java
if [[ ! -f "${java%/bin/java}/lib/libawt_xawt.so" ]]; then
    # ModernUI needs desktop AWT. Expand the matching Debian package only
    # inside this private run directory, leaving system Java untouched.
    (
        cd "$trial"
        apt-get download "openjdk-21-jre=$(dpkg-query -W -f='${Version}' openjdk-21-jre-headless)"
        dpkg-deb -x openjdk-21-jre_*.deb unpack
        cp -a "${java%/bin/java}" jre
        cp -a unpack/usr/lib/jvm/java-21-openjdk-amd64/lib/. jre/lib/
    )
    client_java="$trial/jre/bin/java"
fi
for side in server client launcher; do
    [[ -z "$(find "$base-$side" -type l -print -quit)" ]]
    cp -a --reflink=auto "$base-$side" "$trial/$side"
done
for side in server client; do
    cp "$jar" "$trial/$side/mods/vector-regnum-priority28.jar"
done
sha256sum "$jar"
sed -i "s|$base-|$trial/|g" "$trial/launcher/client.args"
grep -Fx '"127.0.0.1:25575"' "$trial/launcher/client.args"
for setting in server-ip=127.0.0.1 server-port=25575 level-name=$world enable-rcon=false enable-query=false; do
    grep -Fx "$setting" "$trial/server/server.properties"
done
snapshot() {
    mkdir "$trial/$1"
    cp "$trial/server/$world/playerdata/380df991-f603-344c-a090-369bad2a924a.dat" "$trial/$1/player.dat"
    cp "$trial/server/$world/data/"vector_regnum*.dat "$trial/$1/"
}
stop_trial() {
    for unit in "$client" "$server"; do
        if [[ "$(systemctl --user show "$unit" -p WorkingDirectory --value)" == "$trial/"* ]]; then
            systemctl --user stop "$unit"
        fi
    done
}
# Hermes ends its X server when the last window closes, which can cut off the next
# client while it starts. Watching the root window keeps one connection open.
command -v xprop >/dev/null
DISPLAY=:0 xprop -root -spy _NET_ACTIVE_WINDOW >/dev/null &
screen_open=$!
trap 'stop_trial; kill "$screen_open" 2>/dev/null || true' EXIT
launch() {
    local side=$1 unit=$2
    local runtime=$java limit=8G
    if [[ "$side" == client ]]; then runtime=$client_java limit=10G; fi
    shift 2
    systemd-run --user --unit="$unit" --collect --service-type=exec \
        -p MemoryMax="$limit" -p MemorySwapMax=0 \
        --working-directory="$trial/$side" --setenv=VECTOR_REGNUM_VISUAL_CHECK=0 \
        "$runtime" -Xms1G -Xmx6G "$@"
}
wait_log() {
    for ((n=0; n<420; n++)); do
        if (( $(available_mb) < 3000 )); then
            echo "Stopping the trial: less than 3000 MB of memory is left for everything else." >&2
            return 1
        fi
        systemctl --user is-active --quiet "$server" || return 1
        if [[ "$1" == 'Dev joined the game' ]]; then
            systemctl --user is-active --quiet "$client" || return 1
        fi
        if grep -F "$1" "$trial/server/logs/latest.log" 2>/dev/null; then return; fi
        sleep 1
    done
    return 1
}
snapshot before
for pass in upgrade restart; do
    enough_memory
    mv "$trial/server/logs/latest.log" "$trial/$pass-previous.log"
    touch "$trial/$pass-start"
    launch server "$server" "@$trial/server/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt" nogui
    wait_log 'Done ('
    ss -H -ltn 'sport = :25575' | scripts/check-dev-listener.sh 25575
    launch client "$client" "@$trial/launcher/client.args"
    wait_log 'Dev joined the game'
    sleep 30
    systemctl --user is-active --quiet "$client"
    systemctl --user is-active --quiet "$server"
    if grep -F 'Dev left the game' "$trial/server/logs/latest.log"; then exit 1; fi
    if grep -F 'VISUAL_CHECKPOINT_READY' "$trial/server/logs/latest.log"; then exit 1; fi
    stop_trial
    [[ -z "$(ss -H -ltn 'sport = :25575')" ]]
    [[ "$trial/server/$world/level.dat" -nt "$trial/$pass-start" ]]
    [[ "$trial/server/$world/playerdata/380df991-f603-344c-a090-369bad2a924a.dat" -nt "$trial/$pass-start" ]]
    cp "$trial/server/logs/latest.log" "$trial/$pass-server.log"
    cp "$trial/client/logs/latest.log" "$trial/$pass-client.log"
    snapshot "$pass"
done
python3 scripts/check-alpha-upgrade.py "$trial"
REMOTE
