#!/usr/bin/env bash
# Open a world of every packaged alpha and beta 1 in a new build with a real client, then go back to the last of them once.
#
#   scripts/hermes-alpha-chain.sh CANDIDATE.jar [alpha numbers or beta.1, default 2 to 8 and beta.1]
#
# Uses the launcher and server files that hermes-pack-client.sh sent, without the pack's mods. Everything is in
# run/alpha-chain on Hermes. What each side read is printed as ANSWER lines and compared at the end.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
source scripts/lib/hermes-common.sh
vr_require_local_repo "$(vr_repo_root)"
vr_check_remote_identity
vr_require_remote_marker
[[ -f "${1:-}" ]] || { sed -n '2,8p' "$0"; exit 2; }
candidate=$1
shift
alphas=("$@")
(( ${#alphas[@]} )) || alphas=(2 3 4 5 6 7 8 beta.1)
there="$VR_REMOTE_DIR/run/alpha-chain"
vr_ssh mkdir -p -- "$there/jars"
rsync -a -- "$candidate" "$VR_HERMES_HOST:$there/jars/new.jar"
for n in "${alphas[@]}"; do
    [[ "$n" =~ ^([1-9]|beta\.[1-9])$ ]]
    version="0.1.0-alpha.$n"
    [[ "$n" != beta.* ]] || version="0.1.0-$n"
    rsync -a -- "build/releases/$version/vector-regnum-$version.jar" "$VR_HERMES_HOST:$there/jars/$n.jar"
done
rsync -a scripts/hermes-ui.py "$VR_HERMES_HOST:$VR_REMOTE_DIR/scripts/"

vr_ssh bash -s -- "$VR_REMOTE_DIR" "${alphas[@]}" <<'REMOTE'
set -euo pipefail
cd -- "$1"
shift
[[ "$PWD" == /home/ian-kengott/projects/vector-regnum && ! -L run ]]
T="$PWD/run/alpha-chain" pack="$PWD/run/pack-client-trial"
server=vector-regnum-dev-server.service
client=vector-regnum-dev-client.service
for unit in "$server" "$client"; do
    [[ "$(systemctl --user show "$unit" -p LoadState --value)" == not-found ]] || { echo "$unit is in use" >&2; exit 1; }
done
[[ -z "$(ss -H -ltn 'sport = :25575')" ]] || { echo 'Port 25575 is in use' >&2; exit 1; }
available_mb() { awk '/^MemAvailable:/ {print int($2 / 1024)}' /proc/meminfo; }
(( $(available_mb) >= 10000 )) || { echo "Not enough free memory: $(available_mb) MB of 10000 MB." >&2; exit 1; }
if [[ ! -d "$T/launcher" ]]; then
    mkdir -p "$T/server" "$T/client"
    cp -a "$pack/server/libraries" "$T/server/"
    cp -a "$pack/launcher" "$T/launcher"
    sed -i "s|$pack/|$T/|g" "$T/launcher/client.args"
    cp -a "$pack/jre" "$T/jre"
fi
printf '%s\n' server-ip=127.0.0.1 server-port=25575 online-mode=false level-name=world 'level-type=minecraft\:flat' level-seed=6 view-distance=4 \
    simulation-distance=4 spawn-protection=0 enable-rcon=false enable-query=false sync-chunk-writes=false > "$T/server/server.properties"
echo 'eula=true' > "$T/server/eula.txt"
printf '%s\n' version:3955 fullscreen:false guiScale:2 pauseOnLostFocus:false soundCategory_master:0.0 renderDistance:4 tutorialStep:none \
    joinedFirstServer:true skipMultiplayerWarning:true onboardAccessibility:false > "$T/client/options.txt"
export XDG_RUNTIME_DIR=/run/user/1000 VR_TEST_PROFILE=alpha-chain DISPLAY=:0
xprop -root -spy _NET_ACTIVE_WINDOW >/dev/null </dev/null &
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
    for ((n = 0; n < $2 * 5; n++)); do
        systemctl --user is-active --quiet "$server" || { echo 'The server ended.' >&2; return 1; }
        if [[ "${3:-}" == client ]]; then systemctl --user is-active --quiet "$client" || { echo 'The client ended.' >&2; return 1; }; fi
        if grep -Fq -- "$1" "$log" 2>/dev/null; then return; fi
        sleep .2
    done
    echo "No \"$1\" after $2 s." >&2
    return 1
}
say() { printf '%s\n' "$@" >&3; sleep .1; }
ask() {
    local from
    from=$(wc -l < "$log")
    say "$1"
    for ((n = 0; n < 50; n++)); do
        if tail -n "+$((from + 1))" "$log" | grep -m1 -E 'MinecraftServer/?\]:' | sed "s|^.*MinecraftServer/*\]: |ANSWER $label $2: |"; then return; fi
        sleep .1
    done
    echo "ANSWER $label $2: none"
}
open() { # label jar
    label=$1
    rm -f "$log"
    mkdir -p "$T/server/mods" "$T/client/mods"
    cp "$T/jars/$2.jar" "$T/server/mods/vector-regnum.jar"
    cp "$T/jars/$2.jar" "$T/client/mods/vector-regnum.jar"
    systemd-run --quiet --user --unit="$server" --collect --service-type=exec -p MemoryMax=4G -p MemorySwapMax=0 -p "StandardInput=file:$T/console" \
        --working-directory="$T/server" /usr/lib/jvm/java-21-openjdk-amd64/bin/java -Xmx2G "@$T/server/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt" nogui
    systemd-run --quiet --user --unit="$client" --collect --service-type=exec -p MemoryMax=5G -p MemorySwapMax=0 -p ExecStartPre='/bin/sleep 8' \
        --working-directory="$T/client" --setenv=VECTOR_REGNUM_VISUAL_CHECK=0 "$T/jre/bin/java" -Xmx3G "@$T/launcher/client.args"
    wait_log 'For help, type "help"' 120
    ss -H -ltn 'sport = :25575' | scripts/check-dev-listener.sh 25575 >/dev/null
    wait_log 'Dev joined the game' 150 client
    sleep 3
}
close() {
    say 'save-all flush'
    wait_log 'Saved the game' 30
    stop
    cp "$log" "$T/$label-server.log"
    cp "$T/client/logs/latest.log" "$T/$label-client.log"
}
read_back() {
    local data='data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:'
    for each in natural_element player_data_schema mana_capacity mana authored_circle; do ask "$data$each\"" "$each"; done
    ask 'data get entity @a[name=Dev,limit=1] Inventory' inventory
    ask 'data get block 203 -60 206' node
    ask 'data get block 201 -60 206' vessel
}
python3 - "$T" <<'PY'
import pathlib, sys
functions = pathlib.Path(sys.argv[1]) / 'pack/data/chain/function'
functions.mkdir(parents=True, exist_ok=True)
(functions.parents[2] / 'pack.mcmeta').write_text('{"pack":{"pack_format":48,"description":"chain"}}')
dev = 'execute as @a[name=Dev] at @s run '
(functions / 'start.mcfunction').write_text('\n'.join(('gamerule doMobSpawning false', 'gamerule sendCommandFeedback false', 'time set 6000', 'weather clear',
    'clear Dev', 'gamemode survival Dev', 'forceload add 190 190 210 210', 'fill 190 -61 190 210 -61 210 smooth_stone', 'fill 190 -60 190 210 -55 210 air',
    'tp Dev 200.5 -60 200.5 0 24', 'setblock 200 -60 203 vector_regnum:mana_crystal_node',
    'item replace entity Dev weapon.mainhand with vector_regnum:mana_crystal_shard 16')) + '\n')
sigils = 'VM_SEM_ORIGIN_SELF VM_SEM_LOOK_VECTOR VM_SEM_ELEMENT_FIRE VM_SEM_SHAPE_PROJECTILE VM_SEM_SET_MAGNITUDE VM_SEM_APPLY_DAMAGE EXECUTE'.split()
(functions / 'fill.mcfunction').write_text('\n'.join(('setblock 200 -60 203 air', 'setblock 203 -60 206 vector_regnum:mana_crystal_node',
    'setblock 201 -60 206 vector_regnum:runed_mana_cell{stored_mana:77,affinity:"fire"}', 'tp Dev 200.5 -60 200.5 0 5', dev + 'vectorregnum mana refill', dev + 'vectorregnum circle new keep', dev + 'vectorregnum circle size 1 8',
    *(f'{dev}vectorregnum circle place 0 {n} {s}' for n, s in enumerate(sigils)), dev + 'vectorregnum circle parameter 0 4 2',
    dev + 'vectorregnum circle bind scroll')) + '\n')
PY
for alpha in "$@"; do
    [[ "$T/server/world" == "$PWD/run/alpha-chain/server/world" ]]
    rm -rf "$T/server/world"
    mkdir -p "$T/server/world/datapacks"
    cp -r "$T/pack" "$T/server/world/datapacks/chain"
    open "$alpha-made" "$alpha"
    # The first clicks can come before the client is ready for them.
    grown=no
    for ((try = 0; try < 5; try++)); do
        sleep 4
        say 'function chain:start'
        sleep 3
        for ((use = 0; use < 5; use++)); do python3 scripts/hermes-ui.py use-held </dev/null >/dev/null; sleep .4; done
        if ! ask 'data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:mana_capacity"' try | grep -qE ': (0\.0d|none)$'; then grown=yes; break; fi
    done
    [[ "$grown" == yes ]] || { echo "The player of $alpha got no capacity, so a cast would prove nothing." >&2; exit 1; }
    say 'function chain:fill'
    sleep 1.5
    read_back
    close
    open "$alpha-new" new
    read_back
    dev='execute as @a[name=Dev] at @s run vectorregnum'
    say "$dev casting choose hand" "$dev mana refill" 'tp Dev 200.5 -60 200.5 0 5' \
        'summon husk 200.5 -60 206.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:["aim"]}'
    sleep 1
    ask 'data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:mana"' before_cast
    say "$dev circle cast"
    sleep 4
    ask 'data get entity @e[tag=aim,limit=1] Health' husk_of_20
    say 'kill @e[tag=aim]'
    ask 'data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:mana"' after_cast
    close
done
alpha="${!#}"
open "$alpha-back" "$alpha"
read_back
close
open "$alpha-again" new
read_back
close
echo ALPHA_CHAIN_DONE
REMOTE
mkdir -p visual-evidence/hermes-alpha-chain
rsync -a "$VR_HERMES_HOST:$there/"'*.log' visual-evidence/hermes-alpha-chain/
for log in visual-evidence/hermes-alpha-chain/*.log; do
    found=$(grep -E '/(ERROR|FATAL|WARN)\]' "$log" | grep -iE 'vector.?regnum' | sed 's/^\[[^]]*\] //' | sort | uniq -c | sort -rn | head -5 | cut -c1-240 || true)
    [[ -z "$found" ]] || printf '== %s\n%s\n' "${log##*/}" "$found"
done
