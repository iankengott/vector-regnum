# shellcheck shell=bash
# Where a restart or companion trial may run. Source it from the project root of the copy under test.
# Either the guarded Hermes mirror, or a disposable copy made by scripts/local-test.sh on NixOS,
# and there only inside that script's memory-limited job. Never a real checkout.
vr_require_test_host() {
    if [[ "$(hostname)" == nixos && "$(whoami)" == iank ]]; then
        [[ "$PWD" =~ ^/home/iank/\.cache/vector-regnum-local-test(-[a-z0-9]+)?$ && ! -L "$PWD" ]] || return 1
        [[ -f .vector-regnum-local-test && ! -L .vector-regnum-local-test ]] || return 1
        [[ "$(</proc/self/cgroup)" == */vector-regnum-local-test.service ]] || return 1
        [[ "${JAVA_HOME:-}" =~ ^/nix/store/[a-z0-9]+-openjdk-21[^/]*$ && -x "$JAVA_HOME/bin/java" ]] || return 1
        return 0
    fi
    [[ "$(hostname)" == ian-kengott-GF63-Thin-11SC && "$(whoami)" == ian-kengott ]] || return 1
    [[ "$PWD" == /home/ian-kengott/projects/vector-regnum && ! -L .vector-regnum-hermes-worktree ]] || return 1
    [[ "$(<.vector-regnum-hermes-worktree)" == vector-regnum-hermes-worktree-v1 ]] || return 1
    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:/usr/bin:/bin"
}
