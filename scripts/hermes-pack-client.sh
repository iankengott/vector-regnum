#!/usr/bin/env bash
# Join today's Regnum pack on Hermes with its full client, cast, restart and join again.
#
#   scripts/hermes-pack-client.sh send            copy the pack staged for pack-trial.py to Hermes
#   scripts/hermes-pack-client.sh run CANDIDATE.jar
#
# Everything is in run/pack-client-trial on Hermes. The saved September pack in run/priority28-pack-* is only read, for
# its launcher files. Pictures and logs come back to visual-evidence/hermes-pack-client/.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
source scripts/lib/hermes-common.sh
vr_require_local_repo "$(vr_repo_root)"
vr_check_remote_identity
vr_require_remote_marker
staged="$HOME/.cache/vector-regnum-pack-trial"
there="$VR_REMOTE_DIR/run/pack-client-trial"

if [[ "${1:-}" == send ]]; then
    [[ -f "$staged/.vector-regnum-local-test" ]]
    vr_ssh mkdir -p -- "$there/client" "$there/server"
    rsync -a --exclude /mods/vector-regnum-candidate.jar "$staged/source/minecraft/" "$VR_HERMES_HOST:$there/client/"
    rsync -a "$staged/source/options.txt" "$VR_HERMES_HOST:$there/client/"
    rsync -a --exclude /mods/vector-regnum-candidate.jar --exclude /trial --exclude /logs "$staged/server/" "$VR_HERMES_HOST:$there/server/"
    exit
fi
[[ "${1:-}" == run && -f "${2:-}" ]] || { sed -n '2,9p' "$0"; exit 2; }
rsync -a -- "$2" "$VR_HERMES_HOST:$there/candidate.jar"
rsync -a scripts/hermes-ui.py "$VR_HERMES_HOST:$VR_REMOTE_DIR/scripts/"

vr_ssh bash -s -- "$VR_REMOTE_DIR" <<'REMOTE' || failed=$?
set -euo pipefail
cd -- "$1"
[[ "$PWD" == /home/ian-kengott/projects/vector-regnum && ! -L run ]]
T="$PWD/run/pack-client-trial"
java=/usr/lib/jvm/java-21-openjdk-amd64/bin/java
server=vector-regnum-dev-server.service
client=vector-regnum-dev-client.service
for unit in "$server" "$client"; do
    [[ "$(systemctl --user show "$unit" -p LoadState --value)" == not-found ]] || { echo "$unit is in use" >&2; exit 1; }
done
[[ -z "$(ss -H -ltn 'sport = :25575')" ]] || { echo 'Port 25575 is in use' >&2; exit 1; }
available_mb() { awk '/^MemAvailable:/ {print int($2 / 1024)}' /proc/meminfo; }
(( $(available_mb) >= 19000 )) || { echo "Not enough free memory: $(available_mb) MB of 19000 MB. Nothing was started." >&2; exit 1; }
if [[ ! -d "$T/launcher" ]]; then
    cp -a "$PWD/run/priority28-pack-launcher" "$T/launcher"
    sed -i "s|$PWD/run/priority28-pack-|$T/|g" "$T/launcher/client.args"
fi
grep -Fxq '"127.0.0.1:25575"' "$T/launcher/client.args"
if [[ ! -x "$T/jre/bin/java" ]]; then
    # ModernUI needs desktop AWT. Only this directory gets it, the system keeps its own Java.
    (
        cd "$T"
        apt-get download "openjdk-21-jre=$(dpkg-query -W -f='${Version}' openjdk-21-jre-headless)"
        dpkg-deb -x openjdk-21-jre_*.deb unpack
        cp -a "${java%/bin/java}" jre
        cp -a unpack/usr/lib/jvm/java-21-openjdk-amd64/lib/. jre/lib/
    )
fi
for side in server client; do cp "$T/candidate.jar" "$T/$side/mods/vector-regnum-candidate.jar"; done
sha256sum "$T/candidate.jar"
printf '%s\n' server-ip=127.0.0.1 server-port=25575 online-mode=false level-name=trial level-seed=6 max-tick-time=-1 view-distance=8 \
    simulation-distance=6 spawn-protection=0 enable-rcon=false enable-query=false sync-chunk-writes=false > "$T/server/server.properties"
echo 'eula=true' > "$T/server/eula.txt"
grep -Fq '"modpackHost": false' "$T/server/automodpack/automodpack-server.json"
sed -i 's/^pauseOnLostFocus:.*/pauseOnLostFocus:false/; s/^soundCategory_master:.*/soundCategory_master:0.0/; s/^guiScale:.*/guiScale:2/' "$T/client/options.txt"

export XDG_RUNTIME_DIR=/run/user/1000 VR_TEST_PROFILE=pack-client
export DISPLAY=:0 WAYLAND_DISPLAY="$(systemctl --user show-environment | sed -n 's/^WAYLAND_DISPLAY=//p' | head -n 1)"
xprop -root -spy _NET_ACTIVE_WINDOW >/dev/null &
screen_open=$!
[[ -p "$T/console" ]] || mkfifo "$T/console"
exec 3<>"$T/console"
stop() {
    for unit in "$client" "$server"; do
        if [[ "$(systemctl --user show "$unit" -p WorkingDirectory --value)" == "$T/"* ]]; then systemctl --user stop "$unit"; fi
    done
}
trap 'stop; kill "$screen_open" 2>/dev/null || true' EXIT
log="$T/server/logs/latest.log"
wait_log() {
    for ((n = 0; n < $2; n++)); do
        (( $(available_mb) >= 3000 )) || { echo 'Stopping: less than 3000 MB of memory is left for everything else.' >&2; return 1; }
        systemctl --user is-active --quiet "$server" || { echo 'The server ended.' >&2; return 1; }
        if [[ "${3:-}" == client ]]; then systemctl --user is-active --quiet "$client" || { echo 'The client ended.' >&2; return 1; }; fi
        if grep -Fq -- "$1" "$log" 2>/dev/null; then return; fi
        sleep 1
    done
    echo "No \"$1\" after $2 s." >&2
    return 1
}
say() { printf '%s\n' "$@" >&3; sleep .3; }
asked=0
ask() { # gives a command and prints its answer
    asked=$((asked + 1))
    local from
    from=$(wc -l < "$log")
    say "$1"
    for ((n = 0; n < 60; n++)); do
        sleep .5
        if tail -n "+$((from + 1))" "$log" | grep -m1 -E 'MinecraftServer/?\]:' | sed "s/^.*MinecraftServer\/*\]: /ANSWER $pass: /"; then return; fi
    done
    echo "No answer to: $1" >&2
    return 1
}
shot() { # only the game window
    local id info
    id=$(xwininfo -root -tree </dev/null | sed -n 's/^[[:space:]]*\(0x[0-9a-f]*\) "Minecraft NeoForge[^"]*".*/\1/p' | head -n 1)
    info=$(xwininfo -id "$id" </dev/null)
    part() { sed -n "s/^[[:space:]]*$1:[[:space:]]*//p" <<< "$info"; }
    grim -g "$(part 'Absolute upper-left X'),$(part 'Absolute upper-left Y') $(part Width)x$(part Height)" "$T/shots/$pass-$1.png"
}
key() { python3 scripts/hermes-ui.py key "$1" </dev/null >/dev/null; }
settle() { # a new world keeps every core busy at first
    for ((try = 0; try < 24; try++)); do
        ask 'neoforge tps' > "$T/tps" || true
        if grep -qE 'Overworld: (19|20)\.' "$T/tps"; then break; fi
        sleep 5
    done
    cat "$T/tps"
}
use() { python3 scripts/hermes-ui.py use-held </dev/null >/dev/null; sleep .4; }
mkdir -p "$T/shots"
for pass in first again; do
    rm -f "$log"
    systemd-run --user --unit="$server" --collect --service-type=exec -p MemoryMax=8G -p MemorySwapMax=0 -p "StandardInput=file:$T/console" \
        --working-directory="$T/server" "$java" -Xms1G -Xmx6G "@$T/server/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt" nogui
    wait_log 'For help, type "help"' 420
    ss -H -ltn 'sport = :25575' | scripts/check-dev-listener.sh 25575
    say 'time query day'
    wait_log 'The time is' 240
    systemd-run --user --unit="$client" --collect --service-type=exec -p MemoryMax=10G -p MemorySwapMax=0 \
        --working-directory="$T/client" --setenv=VECTOR_REGNUM_VISUAL_CHECK=0 "$T/jre/bin/java" -Xms1G -Xmx6G "@$T/launcher/client.args"
    wait_log 'Dev joined the game' 420 client
    sleep 15
    shot notices
    # Other mods greet a new player with a screen. Escape closes it without following its links.
    for n in 1 2; do key Escape; sleep 1; done
    shot closed
    D='execute as @a[name=Dev] at @s run'
    say "$D vectorregnum casting choose hand"
    if [[ "$pass" == first ]]; then
        say 'gamerule doMobSpawning false' 'gamerule doDaylightCycle false' 'gamerule sendCommandFeedback false' 'time set 14000' 'weather clear' \
            'gamemode creative Dev' 'forceload add 180 180 220 220' 'fill 180 149 180 220 149 220 smooth_stone' 'fill 180 150 180 220 158 220 air' \
            'tp Dev 200.5 150 200.5 0 24'
        settle
        say 'setblock 200 150 203 vector_regnum:mana_crystal_node' 'clear Dev' \
            'item replace entity Dev weapon.mainhand with vector_regnum:mana_crystal_shard 16' 'gamemode survival Dev'
        sleep 4
        for n in 1 2 3 4 5; do use; done
        say 'setblock 200 150 203 air' 'clear Dev' "$D vectorregnum mana refill" 'setblock 203 150 206 vector_regnum:mana_crystal_node' \
            'setblock 197 150 206 create:shaft' 'summon husk 200.5 150 209.5 {NoAI:1b,Silent:1b}' "$D vectorregnum circle new bolt" "$D vectorregnum circle size 1 8"
        n=0
        for sigil in VM_SEM_ORIGIN_SELF VM_SEM_LOOK_VECTOR VM_SEM_ELEMENT_FIRE VM_SEM_SHAPE_PROJECTILE VM_SEM_SET_MAGNITUDE VM_SEM_APPLY_DAMAGE EXECUTE; do
            say "$D vectorregnum circle place 0 $n $sigil"
            n=$((n + 1))
        done
        say "$D vectorregnum circle parameter 0 4 2"
    fi
    settle
    say 'tp Dev 200.5 150 200.5 0 2' "$D vectorregnum mana refill"
    sleep 2
    shot before
    say "$D vectorregnum circle cast"
    sleep .7
    shot casting
    sleep .6
    shot flying
    sleep 3
    ask 'data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:mana"'
    ask 'data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:mana_capacity"'
    ask 'data get entity @e[type=husk,limit=1] Health'
    say 'item replace entity Dev weapon.mainhand with vector_regnum:emberglass_staff' 'item replace entity Dev armor.chest with vector_regnum:emberglass_robe' \
        'item replace entity Dev armor.head with vector_regnum:emberglass_hat' 'item replace entity Dev armor.legs with vector_regnum:emberglass_skirts' \
        'item replace entity Dev armor.feet with vector_regnum:emberglass_boots'
    sleep 1
    key F5; key F5
    sleep 1
    say "$D vectorregnum circle cast"
    sleep .9
    shot dressed
    key F5
    say 'clear Dev'
    sleep 5
    ask 'neoforge tps' || true
    systemctl --user show "$client" "$server" -p MemoryPeak | grep .
    stop
    cp "$log" "$T/$pass-server.log"
    cp "$T/client/logs/latest.log" "$T/$pass-client.log"
    [[ -z "$(ss -H -ltn 'sport = :25575')" ]]
done
echo PACK_CLIENT_OK
REMOTE
mkdir -p visual-evidence/hermes-pack-client
rsync -a "$VR_HERMES_HOST:$there/shots" "$VR_HERMES_HOST:$there/"'*.log' visual-evidence/hermes-pack-client/ 2>/dev/null || true
for log in visual-evidence/hermes-pack-client/*.log; do
    echo "== ${log##*/}"
    grep -E '/(ERROR|FATAL|WARN)\]' "$log" | grep -iE 'vector.?regnum' | sed 's/^\[[^]]*\] //' | sort | uniq -c | sort -rn | head -12 | cut -c1-260 || true
done
exit "${failed:-0}"
