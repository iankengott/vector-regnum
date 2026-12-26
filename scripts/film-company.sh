#!/usr/bin/env bash
# film-company.sh CANDIDATE.jar REEL "ACTORS" [shots]: films on NixOS while the games of these actors run on Hermes, because
# five actors need more memory than one computer has to spare. Both sides stay on loopback: ssh leads port 25575
# of Hermes to a socket file of the film. Actors away cannot use, key or room, so film those shots without them first.
set -euo pipefail
here="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=lib/hermes-common.sh
source "$here/lib/hermes-common.sh"
jar=$(realpath -- "$1") reel=$(realpath -- "$2") actors=$3
shift 3
[[ -f "$jar" && -f "$reel/reel.txt" ]] || { echo "No such JAR or reel" >&2; exit 1; }
vr_check_remote_identity
vr_require_remote_marker
socket="$HOME/.cache/vector-regnum-packaged/film/server.sock"
rm -f -- "$socket"
# shellcheck disable=SC2086
VR_HERMES_MEMORY_GB=${VR_HERMES_MEMORY_GB:-8} VR_HERMES_HEADROOM_GB=4 VR_HERMES_SECONDS=${VR_LOCAL_SECONDS:-2400} \
    "$here/hermes-test.sh" run python3 scripts/hermes-film.py build/film-candidate.jar --company $actors &
company=$! tunnel=
trap '[[ -z "$tunnel" ]] || kill "$tunnel" 2>/dev/null || true; wait "$company" 2>/dev/null || true' EXIT
(
    until [[ -S "$socket" ]]; do sleep 1; done
    exec ssh -N -o ExitOnForwardFailure=yes -R "127.0.0.1:25575:$socket" "$VR_HERMES_HOST"
) &
tunnel=$!
code=0
"$here/local-test.sh" run env VR_FILM_AWAY="$actors" python3 "$here/local-packaged.py" film "$jar" "$reel" "$@" || code=$?
exit "$code"
