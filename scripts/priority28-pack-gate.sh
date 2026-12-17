#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd -P)"
# shellcheck source=lib/hermes-common.sh
source "$SCRIPT_DIR/lib/hermes-common.sh"

readonly PACK_ROOT="/home/iank/.local/share/PrismLauncher/instances/1.21.1"
readonly PACK_GAME="$PACK_ROOT/minecraft"
readonly PACK_MANIFEST="$PACK_ROOT/manifest/mods.tsv"
readonly HERMES_OVERLAY="$PACK_GAME/automodpack/modpacks/ian-kengott-gf63-thin-11sc.tail48a7cb.ts.net-25566/mods"

die() {
    printf 'priority 28 target-pack gate failed: %s\n' "$*" >&2
    exit 1
}

usage() {
    printf 'Usage: scripts/priority28-pack-gate.sh stage|start|check|stop\n'
}

require_local_pack() {
    [[ "$(hostname)" == "nixos" && "$(whoami)" == "iank" ]] \
        || die 'target-pack staging must run as iank on nixos'
    [[ -d "$PACK_ROOT/.git" && -d "$PACK_GAME/mods" && -d "$HERMES_OVERLAY" ]] \
        || die 'the live Prism source or exact Hermes AutoModpack overlay is missing'
    [[ -f "$PACK_MANIFEST" && -f "$PACK_ROOT/mmc-pack.json" ]] \
        || die 'the target-pack manifest or loader definition is missing'
}

stage_pack() {
    require_local_pack
    vr_check_remote_identity
    vr_require_remote_marker

    local stage_dir
    stage_dir="$(mktemp -d "$REPO_ROOT/run/priority28-pack-stage.XXXXXX")"
    [[ "$stage_dir" == "$REPO_ROOT"/run/priority28-pack-stage.* \
            && -d "$stage_dir" && ! -L "$stage_dir" ]] \
        || die 'could not create a guarded local staging directory'
    trap 'find "$stage_dir" -depth -delete' RETURN

    mkdir -p -- "$stage_dir/minecraft/mods" "$stage_dir/manifest" "$stage_dir/scripts"
    cp -- "$PACK_ROOT/mmc-pack.json" "$stage_dir/mmc-pack.json"
    cp -- "$PACK_ROOT/manifest/server-side-overrides.txt" \
        "$stage_dir/manifest/server-side-overrides.txt"
    cp -- "$PACK_ROOT/scripts/effective-mod-jars.py" \
        "$stage_dir/scripts/effective-mod-jars.py"
    cp -- "/home/iank/.local/bin/regnum-pack.py" "$stage_dir/regnum-pack.py"
    chmod +x "$stage_dir/regnum-pack.py" "$stage_dir/scripts/effective-mod-jars.py"

    declare -A expected_hash=()
    declare -A expected_bytes=()
    declare -A staged_hash=()
    while IFS=$'\t' read -r name bytes sha; do
        [[ "$name" == "file" ]] && continue
        [[ "$name" =~ ^[^/]+\.jar$ && "$bytes" =~ ^[0-9]+$ \
                && "$sha" =~ ^[0-9a-f]{64}$ ]] || die "invalid manifest row for $name"
        expected_bytes["$name"]="$bytes"
        expected_hash["$name"]="$sha"
    done < "$PACK_MANIFEST"

    local jar name sha bytes target previous
    while IFS= read -r -d '' jar; do
        name="${jar##*/}"
        sha="$(sha256sum -- "$jar" | cut -d ' ' -f1)"
        bytes="$(stat -c '%s' -- "$jar")"
        previous="${staged_hash[$name]:-}"
        if [[ -n "$previous" ]]; then
            [[ "$previous" == "$sha" ]] || die "conflicting effective jars named $name"
            continue
        fi
        if [[ -n "${expected_hash[$name]:-}" ]]; then
            [[ "${expected_hash[$name]}" == "$sha" \
                    && "${expected_bytes[$name]}" == "$bytes" ]] \
                || die "installed target-pack jar does not match manifest: $name"
        fi
        target="$stage_dir/minecraft/mods/$name"
        cp --reflink=auto -- "$jar" "$target"
        staged_hash["$name"]="$sha"
    done < <(find "$PACK_GAME/mods" "$HERMES_OVERLAY" -maxdepth 1 -type f \
        -name '*.jar' -print0 | sort -z)

    (( ${#staged_hash[@]} >= 250 )) \
        || die "target-pack snapshot is unexpectedly small: ${#staged_hash[@]} jars"

    {
        printf 'file\tbytes\tsha256\n'
        for name in "${!staged_hash[@]}"; do
            printf '%s\t%s\t%s\n' "$name" \
                "$(stat -c '%s' -- "$stage_dir/minecraft/mods/$name")" \
                "${staged_hash[$name]}"
        done | LC_ALL=C sort
    } > "$stage_dir/snapshot.tsv"

    {
        printf 'file\texpected_bytes\texpected_sha256\n'
        for name in "${!expected_hash[@]}"; do
            [[ -n "${staged_hash[$name]:-}" ]] && continue
            printf '%s\t%s\t%s\n' "$name" "${expected_bytes[$name]}" "${expected_hash[$name]}"
        done | LC_ALL=C sort
    } > "$stage_dir/missing-manifest-artifacts.tsv"

    for directory in config defaultconfigs datapacks moonlight-global-datapacks; do
        [[ -d "$PACK_GAME/$directory" ]] || continue
        cp -a -- "$PACK_GAME/$directory" "$stage_dir/minecraft/$directory"
    done
    if [[ -f "$PACK_GAME/options.txt" && ! -L "$PACK_GAME/options.txt" ]]; then
        cp -- "$PACK_GAME/options.txt" "$stage_dir/minecraft/options.txt"
    fi
    if [[ -d "$PACK_GAME/.cache/connector" && ! -L "$PACK_GAME/.cache/connector" ]]; then
        mkdir -p -- "$stage_dir/minecraft/.cache"
        cp -a -- "$PACK_GAME/.cache/connector" "$stage_dir/minecraft/.cache/connector"
    fi

    local pack_commit pack_status_sha snapshot_sha missing_count
    pack_commit="$(git -C "$PACK_ROOT" rev-parse HEAD)"
    pack_status_sha="$(git -C "$PACK_ROOT" status --porcelain=v1 -z | sha256sum | cut -d ' ' -f1)"
    snapshot_sha="$(sha256sum -- "$stage_dir/snapshot.tsv" | cut -d ' ' -f1)"
    missing_count="$(($(wc -l < "$stage_dir/missing-manifest-artifacts.tsv") - 1))"
    {
        printf 'pack_commit=%s\n' "$pack_commit"
        printf 'pack_status_sha256=%s\n' "$pack_status_sha"
        printf 'snapshot_sha256=%s\n' "$snapshot_sha"
        printf 'effective_jars=%s\n' "${#staged_hash[@]}"
        printf 'manifest_rows_missing_from_runtime=%s\n' "$missing_count"
        printf 'client_launch=production\n'
        printf 'overlay=%s\n' "${HERMES_OVERLAY#"$PACK_ROOT"/}"
    } > "$stage_dir/snapshot.properties"

    vr_ssh bash -s -- "$VR_REMOTE_DIR" "$VR_REMOTE_MARKER_NAME" \
            "$VR_REMOTE_MARKER_CONTENT" <<'REMOTE'
set -euo pipefail
remote_dir="$1"
marker_name="$2"
marker_content="$3"
[[ "$remote_dir" =~ ^/home/ian-kengott/projects/[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || exit 1
[[ -f "$remote_dir/$marker_name" && "$(<"$remote_dir/$marker_name")" == "$marker_content" ]] || exit 1
for unit in vector-regnum-dev-client.service vector-regnum-dev-server.service; do
    [[ "$(systemctl --user show "$unit" --property=LoadState --value 2>/dev/null || printf 'not-found')" == "not-found" ]] \
        || { printf 'owned unit must stop before target-pack staging: %s\n' "$unit" >&2; exit 1; }
done
! ss -H -ltn 'sport = :25575' | grep -q . || { printf 'port 25575 is busy\n' >&2; exit 1; }
for relative in run/priority28-pack-source run/priority28-pack-client run/priority28-pack-server; do
    target="$remote_dir/$relative"
    [[ "$target" == "$remote_dir"/run/priority28-pack-* && ! -L "$target" ]] || exit 1
    if [[ -d "$target" ]]; then find "$target" -mindepth 1 -depth -delete; else mkdir -p -- "$target"; fi
done
REMOTE

    rsync --archive --delete -- "$stage_dir/" \
        "$VR_HERMES_HOST:$VR_REMOTE_DIR/run/priority28-pack-source/"

    vr_ssh bash -s -- "$VR_REMOTE_DIR" <<'REMOTE'
set -euo pipefail
remote_dir="$1"
source_dir="$remote_dir/run/priority28-pack-source"
client_dir="$remote_dir/run/priority28-pack-client"
server_dir="$remote_dir/run/priority28-pack-server"
[[ "$source_dir" == "$remote_dir/run/priority28-pack-source" \
        && "$client_dir" == "$remote_dir/run/priority28-pack-client" \
        && "$server_dir" == "$remote_dir/run/priority28-pack-server" ]] || exit 1
python3 - "$source_dir" <<'PY'
import csv, hashlib, pathlib, sys
root = pathlib.Path(sys.argv[1])
for row in csv.DictReader((root / 'snapshot.tsv').open(), delimiter='\t'):
    jar = root / 'minecraft/mods' / row['file']
    if jar.is_symlink() or jar.stat().st_size != int(row['bytes']) or hashlib.sha256(jar.read_bytes()).hexdigest() != row['sha256']:
        raise SystemExit(f'transferred artifact differs from snapshot: {jar.name}')
PY
cp -a -- "$source_dir/minecraft/." "$client_dir/"
python3 "$source_dir/regnum-pack.py" --instance "$source_dir" build --out "$server_dir"
if [[ -d "$source_dir/minecraft/.cache/connector" ]]; then
    mkdir -p -- "$server_dir/.cache"
    cp -a -- "$source_dir/minecraft/.cache/connector" "$server_dir/.cache/connector"
fi
candidate_jars=("$remote_dir"/build/libs/vector-regnum-*.jar)
candidate_count=0
candidate_jar=
for jar in "${candidate_jars[@]}"; do
    [[ -f "$jar" && "$jar" != *-sources.jar ]] || continue
    candidate_count=$((candidate_count + 1))
    candidate_jar="$jar"
done
(( candidate_count == 1 )) || {
    printf 'expected one built Vector-Regnum candidate jar, found %s\n' "$candidate_count" >&2
    exit 1
}
! find "$server_dir/mods" -maxdepth 1 -type f -iname 'vector-regnum*.jar' | grep -q . || {
    printf 'target server already contains a Vector-Regnum jar\n' >&2
    exit 1
}
install -m 0644 -- "$candidate_jar" "$server_dir/mods/vector-regnum-priority28.jar"
install -m 0644 -- "$candidate_jar" "$client_dir/mods/vector-regnum-priority28.jar"
sha256sum -- "$candidate_jar" > "$source_dir/candidate.sha256"

installer="$server_dir/neoforge-21.1.248-installer.jar"
curl -fSL --retry 3 --retry-delay 2 \
    -o "$installer" \
    'https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.248/neoforge-21.1.248-installer.jar'
head -c4 "$installer" | grep -q 'PK' || {
    printf 'downloaded NeoForge installer is not a jar\n' >&2
    exit 1
}
(
    cd "$server_dir"
    /usr/lib/jvm/java-21-openjdk-amd64/bin/java -jar "$installer" --installServer
)
installed_args="$server_dir/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt"
[[ -f "$installed_args" && ! -L "$installed_args" ]] || {
    printf 'NeoForge installer did not produce the pinned server arguments\n' >&2
    exit 1
}

launcher_dir="$remote_dir/run/priority28-pack-launcher"
[[ ! -L "$launcher_dir" ]] || exit 1
mkdir -p -- "$launcher_dir"
# NeoForge's installer requires a launcher profile even for this offline fixture.
[[ -f "$launcher_dir/launcher_profiles.json" ]] \
    || printf '{"profiles":{}}\n' > "$launcher_dir/launcher_profiles.json"
/usr/lib/jvm/java-21-openjdk-amd64/bin/java -jar "$installer" --installClient "$launcher_dir"
python3 "$remote_dir/scripts/lib/priority28-client.py" \
    --root "$launcher_dir" --game-dir "$client_dir" \
    --assets-dir /home/ian-kengott/.gradle/caches/neoformruntime/assets
mkdir -p -- "$server_dir/automodpack"
python3 - "$server_dir/automodpack/automodpack-server.json" <<'PY'
import json, pathlib, sys
path = pathlib.Path(sys.argv[1])
path.write_text(json.dumps({
    "DO_NOT_CHANGE_IT": 2,
    "modpackName": "priority28-isolated",
    "modpackHost": False,
    "generateModpackOnStart": False,
    "syncedFiles": ["/mods/*.jar"],
    "allowEditsInFiles": [],
    "forceCopyFilesToStandardLocation": [],
    "nonModpackFilesToDelete": {},
    "autoExcludeServerSideMods": True,
    "autoExcludeUnnecessaryFiles": True,
    "requireAutoModpackOnClient": False,
    "nagUnModdedClients": False,
    "nagMessage": "",
    "nagClickableMessage": "",
    "nagClickableLink": "",
    "bindAddress": "127.0.0.1",
    "bindPort": -1,
    "addressToSend": "127.0.0.1",
    "portToSend": -1,
    "disableInternalTLS": False,
    "requireMagicPackets": False,
    "updateIpsOnEveryStart": False,
    "bandwidthLimit": 0,
    "validateSecrets": True,
    "secretLifetime": 336,
    "selfUpdater": False,
    "acceptedLoaders": ["neoforge"]
}, indent=2) + "\n")
PY
printf 'component\toverride\treason\n%s\t%s\t%s\n' \
    'AutoModpack server distribution' 'disabled' \
    'snapshot is already staged and hashed; isolated loopback gate must not publish or mutate it' \
    > "$source_dir/runtime-overrides.tsv"
install -m 0644 -- "$remote_dir/dev/hermes/eula.txt" "$server_dir/eula.txt"
install -m 0644 -- "$remote_dir/dev/hermes/server.properties" "$server_dir/server.properties"
"$remote_dir/scripts/check-dev-server-config.sh" "$server_dir" 25575
client_count="$(find "$client_dir/mods" -maxdepth 1 -type f -name '*.jar' | wc -l)"
server_count="$(find "$server_dir/mods" -maxdepth 1 -type f -name '*.jar' | wc -l)"
source_count="$(find "$source_dir/minecraft/mods" -maxdepth 1 -type f -name '*.jar' | wc -l)"
(( source_count >= 250 && client_count == source_count + 1 && server_count >= 200 )) || {
    printf 'staged target-pack counts are too small: client=%s server=%s\n' "$client_count" "$server_count" >&2
    exit 1
}
printf 'PRIORITY28_PACK_STAGED source_mods=%s client_mods=%s server_mods=%s ' \
    "$source_count" "$client_count" "$server_count"
tr '\n' ' ' < "$source_dir/snapshot.properties"
printf '\n'
REMOTE

    trap - RETURN
    find "$stage_dir" -depth -delete
}

start_pack() {
    stage_pack
    VR_TEST_PROFILE=priority28-pack VR_TEST_WORLD_MODE=preserve \
        VR_CLIENT_RENDERER=builtin "$SCRIPT_DIR/hermes-client.sh" restart
}

check_pack() {
    vr_check_remote_identity
    vr_require_remote_marker
    vr_ssh bash -s -- "$VR_REMOTE_DIR" <<'REMOTE'
set -euo pipefail
remote_dir="$1"
client_log="$remote_dir/run/priority28-pack-client/logs/latest.log"
server_log="$remote_dir/run/priority28-pack-server/logs/latest.log"
properties="$remote_dir/run/priority28-pack-source/snapshot.properties"
candidate="$remote_dir/run/priority28-pack-source/candidate.sha256"
overrides="$remote_dir/run/priority28-pack-source/runtime-overrides.tsv"
[[ -s "$client_log" && -s "$server_log" && -s "$properties" ]] || {
    printf 'target-pack logs or snapshot metadata are missing\n' >&2
    exit 1
}
[[ -s "$candidate" ]] || { printf 'candidate hash is missing\n' >&2; exit 1; }
grep -Fq $'AutoModpack server distribution\tdisabled' "$overrides" \
    || { printf 'isolated runtime override record is missing\n' >&2; exit 1; }
grep -Fq '"modpackHost": false' \
    "$remote_dir/run/priority28-pack-server/automodpack/automodpack-server.json" \
    || { printf 'isolated AutoModpack distribution override is missing\n' >&2; exit 1; }
sha256sum --check "$candidate"
python3 - "$remote_dir" <<'PY'
import csv, hashlib, pathlib, sys
root = pathlib.Path(sys.argv[1]) / 'run'
snapshot = {r['file']: r['sha256'] for r in csv.DictReader(
    (root / 'priority28-pack-source/snapshot.tsv').open(), delimiter='\t')}
for side in ('client', 'server'):
    jars = list((root / f'priority28-pack-{side}/mods').glob('*.jar'))
    for jar in jars:
        if jar.name == 'vector-regnum-priority28.jar':
            continue
        if jar.is_symlink() or hashlib.sha256(jar.read_bytes()).hexdigest() != snapshot.get(jar.name):
            raise SystemExit(f'runtime artifact differs from snapshot: {side}/{jar.name}')
    if side == 'client' and {p.name for p in jars} != set(snapshot) | {'vector-regnum-priority28.jar'}:
        raise SystemExit('production client does not contain the complete snapshot')
PY
for side in client server; do
    expected="$(cut -d ' ' -f1 "$candidate")"
    actual="$(sha256sum "$remote_dir/run/priority28-pack-$side/mods/vector-regnum-priority28.jar" | cut -d ' ' -f1)"
    [[ "$expected" == "$actual" ]] || { printf 'candidate changed on %s\n' "$side" >&2; exit 1; }
done
grep -Fq 'Done (' "$server_log" || { printf 'target-pack server did not finish startup\n' >&2; exit 1; }
grep -Fq 'Connecting to 127.0.0.1, 25575' "$client_log" \
    || { printf 'target-pack client did not use the isolated endpoint\n' >&2; exit 1; }
grep -Fq 'VISUAL_CHECKPOINT_READY milestone=priority_28' "$server_log" \
    || { printf 'priority-28 target-pack checkpoint is missing\n' >&2; exit 1; }
if rg -i 'mod loading has failed|failed to load correctly|mixin apply failed|exception caught from mod|outofmemoryerror' \
        "$client_log" "$server_log" >/dev/null; then
    printf 'target-pack logs contain a loader, mixin, or memory failure\n' >&2
    exit 1
fi
printf 'PRIORITY28_PACK_OK '
tr '\n' ' ' < "$properties"
printf '\n'
REMOTE
}

stop_pack() {
    VR_TEST_PROFILE=priority28-pack VR_TEST_WORLD_MODE=preserve \
        VR_CLIENT_RENDERER=builtin "$SCRIPT_DIR/hermes-client.sh" stop
    vr_ssh bash -s <<'REMOTE'
set -euo pipefail
for unit in vector-regnum-dev-client.service vector-regnum-dev-server.service; do
    [[ "$(systemctl --user show "$unit" --property=LoadState --value 2>/dev/null || printf 'not-found')" == "not-found" ]] \
        || { printf 'owned unit is still loaded: %s\n' "$unit" >&2; exit 1; }
done
! ss -H -ltn 'sport = :25575' | grep -q . || { printf 'port 25575 is still busy\n' >&2; exit 1; }
printf 'PRIORITY28_PACK_STOPPED units=absent port_25575=free\n'
REMOTE
}

case "${1:-}" in
    stage) stage_pack ;;
    start) start_pack ;;
    check) check_pack ;;
    stop) stop_pack ;;
    *) usage; exit 2 ;;
esac
