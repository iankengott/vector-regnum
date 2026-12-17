#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=lib/hermes-common.sh
source "$SCRIPT_DIR/lib/hermes-common.sh"

usage() {
    cat <<'USAGE'
Usage: scripts/hermes-client.sh ACTION

Control only Vector-Regnum's isolated NeoForge development server and client on
Hermes. The server is staged from dev/hermes, started on port 25575, and proven
ready before the quick-play client starts. Every newly launched server resets
the test world's generated/world state while preserving playerdata,
advancements, and stats. The client uses Veil by default; set
VR_CLIENT_RENDERER=builtin to exercise the dependency-free fallback.

Set VR_TEST_WORLD_MODE=preserve only for the documented priority-28 process
restart check. The default is reset. Preserve mode never bypasses the worktree,
unit, server-config, or port guards.

Set VR_TEST_PROFILE=priority28-pack only after the guarded target-pack staging
script has built its isolated client and server trees. The default profile uses
run/client and run/server.
Set VR_FIELD_FLOW_CHECK=1 on a default reset start to stage the separate paid
field-flow witness after the ordinary visual sequence.
Set VR_FIREBALL_CHECK=1 on a default reset start for the separate two-angle
paid Fireball capture instead of the ordinary visual sequence.
Set VR_FIREBALL_AUDIO_CHECK=1 with that exact Fireball start to route only
this test Minecraft client's native OpenAL output to a private ignored WAV.
Set VR_MANA_GOGGLES_CHECK=1 on a default reset start for the separate
Mana Goggles capture instead of the ordinary visual sequence.
With that same exclusive reset start, set VR_MANA_GOGGLES_LENS_CHECK=1
for the owned server's daylight and darker goggles lens comparison.
Set VR_MANA_THERMAL_CHECK=1 on a default reset start for the separate
paid ambient-current thermal route witness.
Set VR_NATURAL_HEARING_CHECK=1 on an exclusive default reset start to
observe ordinary natural mana hearing and record only the owned client's WAV.
Set VR_SETTLED_IMPACT_CHECK=1 on an exclusive default reset start for the
three paid measured impact scenes. Set VR_SETTLED_IMPACT_AUDIO_CHECK=1
with that same start for the owned test client's private int16 WAV.

Actions:
  start       Start the isolated server, wait for 25575, then launch the client.
  restart     Stop both owned development units and relaunch the stack.
  stop        Stop only the two owned Vector-Regnum development units.
  status      Show status for only the two development units.
  logs        Show their most recent 200 journal lines.
  logs-follow Follow their journals until interrupted.
  help        Show this help.
USAGE
}

action="${1:-help}"
client_renderer="${VR_CLIENT_RENDERER:-veil}"
test_world_mode="${VR_TEST_WORLD_MODE:-reset}"
test_profile="${VR_TEST_PROFILE:-default}"
field_flow_check="${VR_FIELD_FLOW_CHECK:-0}"
fireball_check="${VR_FIREBALL_CHECK:-0}"
fireball_audio_check="${VR_FIREBALL_AUDIO_CHECK:-0}"
mana_goggles_check="${VR_MANA_GOGGLES_CHECK:-0}"
mana_goggles_lens_check="${VR_MANA_GOGGLES_LENS_CHECK-0}"
mana_thermal_check="${VR_MANA_THERMAL_CHECK:-0}"
natural_hearing_check="${VR_NATURAL_HEARING_CHECK:-0}"
settled_impact_check="${VR_SETTLED_IMPACT_CHECK-0}"
settled_impact_audio_check="${VR_SETTLED_IMPACT_AUDIO_CHECK-0}"
(( $# <= 1 )) || { usage >&2; vr_die "too many arguments"; }
case "$action" in
    start|restart|stop|status|logs|logs-follow) ;;
    help|-h|--help) usage; exit 0 ;;
    *) usage >&2; vr_die "unknown action: $action" ;;
esac
case "$client_renderer" in
    veil|builtin) ;;
    *) vr_die "VR_CLIENT_RENDERER must be veil or builtin" ;;
esac
case "$test_world_mode" in
    reset|preserve) ;;
    *) vr_die "VR_TEST_WORLD_MODE must be reset or preserve" ;;
esac
case "$test_profile" in
    default|priority28-pack) ;;
    *) vr_die "VR_TEST_PROFILE must be default or priority28-pack" ;;
esac
if [[ "$test_profile" == "priority28-pack" && "$test_world_mode" != "preserve" ]]; then
    vr_die "priority28-pack requires VR_TEST_WORLD_MODE=preserve after guarded staging"
fi

[[ "$field_flow_check" == "0" || "$field_flow_check" == "1" ]] \
    || vr_die "VR_FIELD_FLOW_CHECK must be 0 or 1"
if [[ "$field_flow_check" == "1" && ( "$action" != start || "$test_profile" != default || "$test_world_mode" != reset ) ]]; then
    vr_die "paid field flow witness requires a default reset start"
fi
[[ "$fireball_check" == "0" || "$fireball_check" == "1" ]] \
    || vr_die "VR_FIREBALL_CHECK must be 0 or 1"
if [[ "$fireball_check" == "1" && ( "$action" != start || "$test_profile" != default || "$test_world_mode" != reset || "$field_flow_check" != 0 ) ]]; then
    vr_die "paid Fireball witness requires a default reset start without the separate field witness"
fi

[[ "$mana_goggles_check" == "0" || "$mana_goggles_check" == "1" ]] \
    || vr_die "VR_MANA_GOGGLES_CHECK must be 0 or 1"
if [[ "$mana_goggles_check" == "1" && ( "$action" != start || "$test_profile" != default || "$test_world_mode" != reset
    || "$field_flow_check" != 0 || "$fireball_check" != 0 ) ]]; then
    vr_die "Mana Goggles witness requires an exclusive default reset start"
fi

[[ "$fireball_audio_check" == "0" || "$fireball_audio_check" == "1" ]] \
    || vr_die "VR_FIREBALL_AUDIO_CHECK must be 0 or 1"
if [[ "$fireball_audio_check" == "1" && ( "$action" != start || "$fireball_check" != 1
    || "$test_profile" != default || "$test_world_mode" != reset || "$field_flow_check" != 0
    || "$mana_goggles_check" != 0 ) ]]; then
    vr_die "Fireball game-only audio requires the exact exclusive Fireball reset start"
fi

[[ "$mana_thermal_check" == "0" || "$mana_thermal_check" == "1" ]] \
    || vr_die "VR_MANA_THERMAL_CHECK must be 0 or 1"
if [[ "$mana_thermal_check" == "1" && ( "$action" != start || "$test_profile" != default || "$test_world_mode" != reset
    || "$field_flow_check" != 0 || "$fireball_check" != 0 || "$mana_goggles_check" != 0 ) ]]; then
    vr_die "paid mana thermal witness requires an exclusive default reset start"
fi

[[ "$natural_hearing_check" == "0" || "$natural_hearing_check" == "1" ]] \
    || vr_die "VR_NATURAL_HEARING_CHECK must be 0 or 1"
if [[ "$natural_hearing_check" == "1" && ( "$action" != start || "$test_profile" != default || "$test_world_mode" != reset
    || "$field_flow_check" != 0 || "$fireball_check" != 0 || "$mana_goggles_check" != 0
    || "$mana_thermal_check" != 0 || "$fireball_audio_check" != 0 ) ]]; then
    vr_die "natural mana hearing requires an exclusive default reset start"
fi

[[ "$settled_impact_check" == "0" || "$settled_impact_check" == "1" ]] \
    || vr_die "VR_SETTLED_IMPACT_CHECK must be 0 or 1"
[[ "$settled_impact_audio_check" == "0" || "$settled_impact_audio_check" == "1" ]] \
    || vr_die "VR_SETTLED_IMPACT_AUDIO_CHECK must be 0 or 1"
if [[ "$settled_impact_check" == "1" && ( "$action" != start || "$test_profile" != default || "$test_world_mode" != reset
    || "$field_flow_check" != 0 || "$fireball_check" != 0 || "$mana_goggles_check" != 0
    || "$mana_thermal_check" != 0 || "$natural_hearing_check" != 0 || "$fireball_audio_check" != 0 ) ]]; then
    vr_die "settled impact witness requires an exclusive default reset start"
fi
if [[ "$settled_impact_audio_check" == "1" && "$settled_impact_check" != "1" ]]; then
    vr_die "settled impact game-only audio requires the exact exclusive settled impact reset start"
fi

[[ "$mana_goggles_lens_check" == "0" || "$mana_goggles_lens_check" == "1" ]] \
    || vr_die "VR_MANA_GOGGLES_LENS_CHECK must be 0 or 1"
if [[ "$mana_goggles_lens_check" == "1" && "$mana_goggles_check" != "1" ]]; then
    vr_die "Mana Goggles lens review requires the exact exclusive Goggles default reset start"
fi

vr_check_remote_identity
vr_require_remote_marker

vr_ssh bash -s -- \
    "$VR_REMOTE_DIR" "$VR_SERVER_UNIT" "$VR_CLIENT_UNIT" "$VR_DEV_SERVER_PORT" "$action" \
    "$client_renderer" "$test_world_mode" "$test_profile" "$field_flow_check" "$fireball_check" "$mana_goggles_check" "$fireball_audio_check" "$mana_thermal_check" "$natural_hearing_check" \
    "$settled_impact_check" "$settled_impact_audio_check" "$mana_goggles_lens_check" <<'REMOTE'
set -euo pipefail
(( $# == 17 )) || exit 1

remote_dir="$1"
server_unit="$2"
client_unit="$3"
server_port="$4"
action="$5"
client_renderer="$6"
test_world_mode="$7"
test_profile="$8"
field_flow_check="$9"
fireball_check="${10}"
mana_goggles_check="${11}"
fireball_audio_check="${12}"
mana_thermal_check="${13}"
natural_hearing_check="${14}"
settled_impact_check="${15}"
settled_impact_audio_check="${16}"
mana_goggles_lens_check="${17}"

[[ "$remote_dir" =~ ^/home/ian-kengott/projects/[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || exit 1
[[ "$server_unit" == "vector-regnum-dev-server.service" ]] || exit 1
[[ "$client_unit" == "vector-regnum-dev-client.service" ]] || exit 1
[[ "$server_port" == "25575" ]] || exit 1
[[ "$client_renderer" == "veil" || "$client_renderer" == "builtin" ]] || exit 1
[[ "$test_world_mode" == "reset" || "$test_world_mode" == "preserve" ]] || exit 1
[[ "$test_profile" == "default" || "$test_profile" == "priority28-pack" ]] || exit 1
[[ "$field_flow_check" == "0" || ( "$field_flow_check" == "1" && "$action" == start
    && "$test_profile" == default && "$test_world_mode" == reset ) ]] || exit 1
[[ "$fireball_check" == "0" || ( "$fireball_check" == "1" && "$action" == start
    && "$test_profile" == default && "$test_world_mode" == reset && "$field_flow_check" == "0" ) ]] || exit 1
[[ "$mana_goggles_check" == "0" || ( "$mana_goggles_check" == "1" && "$action" == start
    && "$test_profile" == "default" && "$test_world_mode" == "reset"
    && "$field_flow_check" == "0" && "$fireball_check" == "0" ) ]] || exit 1
[[ "$fireball_audio_check" == "0" || ( "$fireball_audio_check" == "1" && "$action" == start
    && "$fireball_check" == "1" && "$test_profile" == "default" && "$test_world_mode" == "reset"
    && "$field_flow_check" == "0" && "$mana_goggles_check" == "0" ) ]] || exit 1
[[ "$mana_thermal_check" == "0" || ( "$mana_thermal_check" == "1" && "$action" == start
    && "$test_profile" == "default" && "$test_world_mode" == "reset" && "$field_flow_check" == "0"
    && "$fireball_check" == "0" && "$mana_goggles_check" == "0" && "$fireball_audio_check" == "0" ) ]] || exit 1
[[ "$natural_hearing_check" == "0" || ( "$natural_hearing_check" == "1" && "$action" == start
    && "$test_profile" == "default" && "$test_world_mode" == "reset" && "$field_flow_check" == "0"
    && "$fireball_check" == "0" && "$mana_goggles_check" == "0" && "$mana_thermal_check" == "0"
    && "$fireball_audio_check" == "0" ) ]] || exit 1
[[ "$settled_impact_check" == "0" || ( "$settled_impact_check" == "1" && "$action" == start
    && "$test_profile" == "default" && "$test_world_mode" == "reset" && "$field_flow_check" == "0"
    && "$fireball_check" == "0" && "$mana_goggles_check" == "0" && "$mana_thermal_check" == "0"
    && "$natural_hearing_check" == "0" && "$fireball_audio_check" == "0" ) ]] || exit 1
[[ "$settled_impact_audio_check" == "0" || ( "$settled_impact_audio_check" == "1"
    && "$settled_impact_check" == "1" ) ]] || exit 1
[[ "$mana_goggles_lens_check" == "0" || ( "$mana_goggles_lens_check" == "1"
    && "$mana_goggles_check" == "1" ) ]] || exit 1
if [[ "$test_profile" == "default" ]]; then
    server_game_dir="run/server"
    client_game_dir="run/client"
else
    server_game_dir="run/priority28-pack-server"
    client_game_dir="run/priority28-pack-client"
fi

unit_load_state() {
    local unit="$1"
    systemctl --user show "$unit" --property=LoadState --value 2>/dev/null || printf 'not-found\n'
}

assert_owned_unit_if_loaded() {
    local unit="$1"
    local expected_task="$2"
    local load_state exec_start
    load_state="$(unit_load_state "$unit")"
    [[ "$load_state" == "not-found" ]] && return 0

    exec_start="$(systemctl --user show "$unit" --property=ExecStart --value)"
    if [[ "$test_profile" == "priority28-pack" ]]; then
        local expected_args="$remote_dir/run/priority28-pack-launcher/client.args"
        [[ "$unit" != "$server_unit" ]] \
            || expected_args="$remote_dir/run/priority28-pack-server/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt"
        [[ "$exec_start" == *'/usr/lib/jvm/java-21-openjdk-amd64/bin/java'* \
                && "$exec_start" == *"@$expected_args"* ]] || {
            printf 'refusing to control unexpected installed-pack unit: %s\n' "$unit" >&2
            exit 1
        }
        return 0
    fi
    [[ "$exec_start" == *"$remote_dir/gradlew"* && "$exec_start" == *"$expected_task"* ]] || {
        printf 'refusing to control unexpected unit definition: %s\n' "$unit" >&2
        exit 1
    }
}

stop_owned_unit() {
    local unit="$1"
    local expected_task="$2"
    assert_owned_unit_if_loaded "$unit" "$expected_task"
    if [[ "$(unit_load_state "$unit")" == "not-found" ]]; then
        printf '%s is not running\n' "$unit"
        return 0
    fi

    systemctl --user stop "$unit"
    for _ in {1..50}; do
        [[ "$(unit_load_state "$unit")" == "not-found" ]] && return 0
        sleep 0.2
    done
    printf 'timed out waiting for %s to unload\n' "$unit" >&2
    exit 1
}

require_jdk_and_wrapper() {
    [[ -x "$remote_dir/gradlew" ]] || {
        printf 'Gradle wrapper is missing or not executable: %s/gradlew\n' "$remote_dir" >&2
        exit 1
    }

    local java_command java_path java_version java_major
    java_command="$(command -v java)" || {
        printf 'java is not available in the Hermes SSH environment\n' >&2
        exit 1
    }
    [[ "$java_command" == /* ]] || {
        printf 'refusing non-absolute Java command: %s\n' "$java_command" >&2
        exit 1
    }
    java_path="$(readlink -f -- "$java_command")" || {
        printf 'could not resolve Java executable: %s\n' "$java_command" >&2
        exit 1
    }
    [[ "$java_path" =~ ^/usr/lib/jvm/[A-Za-z0-9._+-]+/bin/java$ && -x "$java_path" ]] || {
        printf 'refusing Java executable outside /usr/lib/jvm: %s\n' "$java_path" >&2
        exit 1
    }

    java_version="$("$java_path" -version 2>&1 | sed -n '1p')"
    java_major="$(sed -E 's/.*version "([0-9]+).*/\1/' <<< "$java_version")"
    [[ "$java_major" == "21" ]] || {
        printf 'Hermes must use JDK 21; found: %s\n' "$java_version" >&2
        exit 1
    }

    verified_java_home="${java_path%/bin/java}"
    [[ "$verified_java_home" =~ ^/usr/lib/jvm/[A-Za-z0-9._+-]+$ ]] || {
        printf 'resolved JAVA_HOME is unsafe: %s\n' "$verified_java_home" >&2
        exit 1
    }
    verified_unit_path="$verified_java_home/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
    printf 'Transient units will use %s (%s)\n' "$java_path" "$java_version"
}

port_is_listening() {
    ss -H -ltn "sport = :$server_port" | grep -q .
}

port_is_loopback_only() {
    ss -H -ltn "sport = :$server_port" |
        "$remote_dir/scripts/check-dev-listener.sh" "$server_port" >/dev/null
}

stage_server_config() {
    local source_dir="$remote_dir/dev/hermes"
    local run_dir="$remote_dir/$server_game_dir"
    "$remote_dir/scripts/check-dev-server-config.sh" "$source_dir" "$server_port"
    [[ ! -L "$remote_dir/run" && ! -L "$run_dir" ]] || {
        printf 'refusing symlinked development run directory\n' >&2
        exit 1
    }
    mkdir -p -- "$run_dir"
    install -m 0644 -- "$source_dir/eula.txt" "$run_dir/eula.txt"
    install -m 0644 -- "$source_dir/server.properties" "$run_dir/server.properties"
    if [[ "$test_profile" == "priority28-pack" ]]; then
        if grep -q '^max-tick-time=' "$run_dir/server.properties"; then
            sed -i 's/^max-tick-time=.*/max-tick-time=-1/' "$run_dir/server.properties"
        else
            printf 'max-tick-time=-1\n' >> "$run_dir/server.properties"
        fi
        grep -qx 'max-tick-time=-1' "$run_dir/server.properties" || {
            printf 'could not disable the watchdog for the heavy target-pack startup\n' >&2
            exit 1
        }
    fi
}

start_server() {
    assert_owned_unit_if_loaded "$server_unit" runServer
    if [[ "$(unit_load_state "$server_unit")" != "not-found" ]]; then
        if systemctl --user is-active --quiet "$server_unit"; then
            printf '%s is already active; reusing it\n' "$server_unit"
            return 0
        fi
        printf '%s exists but is not active; use restart to replace it\n' "$server_unit" >&2
        exit 1
    fi
    if port_is_listening; then
        printf 'refusing to start: port %s is already owned by another process\n' "$server_port" >&2
        exit 1
    fi

    stage_server_config
    if [[ "$test_world_mode" == "reset" ]]; then
        "$remote_dir/scripts/hermes-reset-test-world.sh"
    else
        printf 'preserving the isolated Vector-Regnum test world for the process-restart check\n'
    fi
    server_working_directory="$remote_dir"
    [[ "$test_profile" != "priority28-pack" ]] \
        || server_working_directory="$remote_dir/$server_game_dir"
    server_systemd_args=(
        --user
        --unit="$server_unit"
        --collect
        --service-type=exec
        --working-directory="$server_working_directory"
        --description='Vector-Regnum isolated NeoForge development server'
        --setenv="JAVA_HOME=$verified_java_home"
        --setenv="PATH=$verified_unit_path"
        --setenv='VECTOR_REGNUM_VISUAL_CHECK=1'
    )
    if [[ "$field_flow_check" == "1" ]]; then
        server_systemd_args+=(--setenv='VECTOR_REGNUM_FIELD_FLOW_CHECK=1')
    fi
    if [[ "$fireball_check" == "1" ]]; then
        server_systemd_args+=(--setenv='VECTOR_REGNUM_FIREBALL_CHECK=1')
        if [[ "$fireball_audio_check" == "1" ]]; then
            server_systemd_args+=(--setenv='VECTOR_REGNUM_FIREBALL_AUDIO_SLATE=1')
        fi
    fi
    if [[ "$mana_goggles_check" == "1" ]]; then
        server_systemd_args+=(--setenv='VECTOR_REGNUM_MANA_GOGGLES_CHECK=1')
        if [[ "$mana_goggles_lens_check" == "1" ]]; then
            server_systemd_args+=(--setenv='VECTOR_REGNUM_MANA_GOGGLES_LENS_CHECK=1')
        fi
    fi
    if [[ "$mana_thermal_check" == "1" ]]; then
        server_systemd_args+=(--setenv='VECTOR_REGNUM_MANA_THERMAL_CHECK=1')
    fi
    if [[ "$natural_hearing_check" == "1" ]]; then
        server_systemd_args+=(--setenv='VECTOR_REGNUM_NATURAL_HEARING_CHECK=1')
    fi
    if [[ "$settled_impact_check" == "1" ]]; then
        server_systemd_args+=(--setenv='VECTOR_REGNUM_SETTLED_IMPACT_CHECK=1')
        if [[ "$settled_impact_audio_check" == "1" ]]; then
            server_systemd_args+=(--setenv='VECTOR_REGNUM_SETTLED_IMPACT_AUDIO_SLATE=1')
        fi
    fi
    if [[ "$test_profile" == "priority28-pack" ]]; then
        installed_args="$remote_dir/$server_game_dir/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt"
        [[ -f "$installed_args" && ! -L "$installed_args" ]] || {
            printf 'installed NeoForge server arguments are missing or unsafe: %s\n' \
                "$installed_args" >&2
            exit 1
        }
        systemd-run \
            "${server_systemd_args[@]}" \
            "$verified_java_home/bin/java" -Xms1G -Xmx6G "@$installed_args" nogui
    else
        systemd-run \
            "${server_systemd_args[@]}" \
            "$remote_dir/gradlew" --no-daemon \
            "-Pvector_regnum_server_game_dir=$server_game_dir" runServer
    fi
}

wait_for_server() {
    local wait_attempts=180
    [[ "$test_profile" == "priority28-pack" ]] && wait_attempts=600
    for ((attempt = 1; attempt <= wait_attempts; attempt++)); do
        if port_is_listening; then
            port_is_loopback_only || {
                printf 'development server opened port %s outside IPv4 loopback\n' "$server_port" >&2
                exit 1
            }
            printf 'development server is listening only on 127.0.0.1:%s\n' "$server_port"
            return 0
        fi
        if ! systemctl --user is-active --quiet "$server_unit"; then
            printf 'development server exited before opening port %s\n' "$server_port" >&2
            journalctl --user --unit="$server_unit" --lines=80 --no-pager >&2 || true
            exit 1
        fi
        sleep 1
    done
    printf 'timed out waiting for development server port %s after %s seconds\n' \
        "$server_port" "$wait_attempts" >&2
    exit 1
}

start_client() {
    assert_owned_unit_if_loaded "$client_unit" runClient
    if [[ "$(unit_load_state "$client_unit")" != "not-found" ]]; then
        if systemctl --user is-active --quiet "$client_unit"; then
            printf '%s is already active; reusing it\n' "$client_unit"
            return 0
        fi
        printf '%s exists but is not active; use restart to replace it\n' "$client_unit" >&2
        exit 1
    fi

    manager_environment="$(systemctl --user show-environment)"
    grep -q '^DISPLAY=:0$' <<< "$manager_environment" || {
        printf 'Hermes user manager does not target DISPLAY=:0\n' >&2
        exit 1
    }
    grep -q '^WAYLAND_DISPLAY=wayland-0$' <<< "$manager_environment" || {
        printf 'Hermes user manager has no live Wayland display\n' >&2
        exit 1
    }
    grep -q '^DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/1000/bus$' <<< "$manager_environment" || {
        printf 'Hermes user manager has no expected GNOME session bus\n' >&2
        exit 1
    }

    if [[ "$test_profile" == "priority28-pack" ]]; then
        client_args="$remote_dir/run/priority28-pack-launcher/client.args"
        [[ -s "$client_args" && ! -L "$client_args" ]] || {
            printf 'installed client arguments are missing or unsafe\n' >&2
            exit 1
        }
        systemd-run --user --unit="$client_unit" --collect --service-type=exec \
            --working-directory="$remote_dir/$client_game_dir" \
            --description='Vector-Regnum isolated production pack client' \
            --setenv="JAVA_HOME=$verified_java_home" --setenv="PATH=$verified_unit_path" \
            "$verified_java_home/bin/java" -Xms1G -Xmx6G "@$client_args"
        return 0
    fi

    client_gradle_args=(--no-daemon)
    if [[ "$client_renderer" == "veil" ]]; then
        client_gradle_args+=(-Pvector_regnum_enable_veil=true)
    fi
    client_gradle_args+=("-Pvector_regnum_client_game_dir=$client_game_dir" runClient)

    client_systemd_args=(
        --user
        --unit="$client_unit"
        --collect
        --service-type=exec
        --working-directory="$remote_dir"
        --description='Vector-Regnum NeoForge development client'
        --setenv="JAVA_HOME=$verified_java_home"
        --setenv="PATH=$verified_unit_path"
    )
    if [[ "$fireball_audio_check" == "1" || "$natural_hearing_check" == "1" || "$settled_impact_audio_check" == "1" ]]; then
        local run_root="$remote_dir/run" client_root="$remote_dir/run/client"
        local capture_dir audio_conf audio_wav label="FIREBALL" dir_prefix=".fireball-audio."
        if [[ "$natural_hearing_check" == "1" ]]; then label="NATURAL_HEARING"; dir_prefix=".natural-hearing-audio."; fi
        if [[ "$settled_impact_audio_check" == "1" ]]; then label="SETTLED_IMPACT"; dir_prefix=".settled-impact-audio."; fi
        [[ "$client_game_dir" == "run/client" ]] || exit 1
        [[ -d "$run_root" && ! -L "$run_root" && -O "$run_root" ]] || exit 1
        if [[ ! -d "$client_root" && ! -e "$client_root" && ! -L "$client_root" ]]; then
            (umask 077; mkdir -- "$client_root")
        fi
        [[ -d "$client_root" && ! -L "$client_root" && -O "$client_root" ]] || exit 1
        [[ "$(realpath -e -- "$client_root")" == "$client_root" ]] || exit 1
        capture_dir="$(umask 077; mktemp -d -- "$client_root/${dir_prefix}XXXXXXXX")"
        [[ "$capture_dir" == "$client_root/$dir_prefix"* && -d "$capture_dir"
            && ! -L "$capture_dir" && -O "$capture_dir" && "$(stat -c %a -- "$capture_dir")" == "700" ]] || exit 1
        audio_conf="$capture_dir/openal.conf"
        audio_wav="$capture_dir/capture.wav"
        [[ ! -e "$audio_conf" && ! -L "$audio_conf" && ! -e "$audio_wav" && ! -L "$audio_wav" ]] || exit 1
        # WaveBackend opens its target for writing without an overwrite prompt.
        # Give only this client a fresh private path and one exclusive backend.
        (umask 077; set -o noclobber; printf '[general]\nfrequency = 48000\nchannels = stereo\nsample-type = int16\n[wave]\nfile = %s\n' "$audio_wav" > "$audio_conf")
        client_systemd_args+=(--setenv=ALSOFT_DRIVERS=wave --setenv="ALSOFT_CONF=$audio_conf")
        if [[ "$natural_hearing_check" == "1" ]]; then
            client_systemd_args+=(--setenv='VECTOR_REGNUM_NATURAL_HEARING_CHECK=1')
        fi
        printf '%s_OPENAL_PCM_PATH=%s\n' "$label" "$audio_wav"
    fi
    systemd-run \
        "${client_systemd_args[@]}" \
        "$remote_dir/gradlew" "${client_gradle_args[@]}"
    printf 'launched %s with %s renderer; inspect with scripts/hermes-client.sh status or logs\n' \
        "$client_unit" "$client_renderer"
}

start_stack() {
    if [[ "$mana_goggles_lens_check" == "1" ]]; then
        if [[ "$(unit_load_state "$server_unit")" != "not-found"
            || "$(unit_load_state "$client_unit")" != "not-found" ]] || port_is_listening; then
            printf '%s\n' 'Mana Goggles lens review needs fresh owned units and a free guarded test port' >&2
            exit 1
        fi
    fi
    if [[ "$settled_impact_check" == "1" ]]; then
        if [[ "$(unit_load_state "$server_unit")" != "not-found"
            || "$(unit_load_state "$client_unit")" != "not-found" ]] || port_is_listening; then
            printf '%s\n' 'Settled impact witness needs fresh owned units and a free guarded test port' >&2
            exit 1
        fi
    fi
    if [[ "$fireball_audio_check" == "1" || "$natural_hearing_check" == "1" ]]; then
        if [[ "$(unit_load_state "$server_unit")" != "not-found"
            || "$(unit_load_state "$client_unit")" != "not-found" ]] || port_is_listening; then
            printf '%s\n' 'A game-only WAV needs fresh owned units and a free guarded test port' >&2
            exit 1
        fi
    fi
    require_jdk_and_wrapper
    start_server
    wait_for_server
    start_client
}

stop_stack() {
    stop_owned_unit "$client_unit" runClient
    stop_owned_unit "$server_unit" runServer
}

show_status() {
    local unit task
    for unit_task in "$server_unit:runServer" "$client_unit:runClient"; do
        unit="${unit_task%%:*}"
        task="${unit_task##*:}"
        assert_owned_unit_if_loaded "$unit" "$task"
        if [[ "$(unit_load_state "$unit")" == "not-found" ]]; then
            printf '%s is not running\n' "$unit"
        else
            systemctl --user status "$unit" --no-pager || true
        fi
    done
}

case "$action" in
    start)
        start_stack
        ;;
    restart)
        stop_stack
        start_stack
        ;;
    stop)
        stop_stack
        ;;
    status)
        show_status
        ;;
    logs)
        assert_owned_unit_if_loaded "$server_unit" runServer
        assert_owned_unit_if_loaded "$client_unit" runClient
        journalctl --user --unit="$server_unit" --unit="$client_unit" --lines=200 --no-pager
        ;;
    logs-follow)
        assert_owned_unit_if_loaded "$server_unit" runServer
        assert_owned_unit_if_loaded "$client_unit" runClient
        journalctl --user --unit="$server_unit" --unit="$client_unit" --lines=100 --follow
        ;;
esac
REMOTE
