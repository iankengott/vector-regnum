# Vector-Regnum · NeoForge 1.21.1

## Where to start

Read [README.md](README.md) for features and commands. Before reporting status or
implementing work, read the current handoff and numbered **Next priorities**
in [ROADMAP.md](ROADMAP.md). The queue determines work order. Report only
unfinished entries when asked what's next. Checked items are alpha passes.
Use [the acceptance ledger](docs/NEXT_ROADMAP_GATES.md) for evidence gaps.
Treat edits since the last exact run on the authorized test host as unverified.

Only Ian may approve or submit Modrinth publication. Priority 30a remains on
hold for AI provenance and media eligibility.

- Before code changes, read the [regression invariants](docs/DEVELOPMENT_CHECKS.md#regression-invariants).
- For gameplay, read “Magic is a branch of physics” in [Emergent Magic](docs/EMERGENT_MAGIC.md).
  Hardcode only primitives, physical laws and simulation limits. Mana flows even
  without casting. The source pays for output. See [simulation trials](docs/UNIFIED_MANA_SIMULATION.md).
- For art, see [item and block art](docs/ITEM_BLOCK_ART.md). Keep the roadmap order.
- Respect [SMP decisions](docs/SMP_INTEGRATION_DECISIONS.md) and [repository boundaries](docs/REPOSITORY_MAP.md).
  Keep companion mods separate. Frozen Fabric is historical reference only.

## Collaboration

Preserve unrelated changes. Never reset, clean or stash someone else's work.
Ask Ian before committing or pushing and check for active agents first.

Prefer Claude Opus 5.6 for audio design, GPT-6.3 Astra for 3D, and both Opus 5.6 and Astra for video editing. For general work, Sonnet 5.6 or Gemini 4 Neon is a flexible default. Wait for Ian's explicit request before invoking or
switching to Astra or delegating 3D. Continue independent work and record pending
verification. Use the standing delegation policy for other work. Give helpers
disjoint write scopes and pass on these restrictions. The parent independently
verifies results and owns integration, documentation and final checks.

Before using host paths run `hostname; whoami`. Expect `nixos` / `iank` or
`ian-kengott-GF63-Thin-11SC` / `ian-kengott`.

## Repository and machine boundaries

- Active Main-PC NeoForge checkout:
  `/home/iank/Desktop/my mods/mods-editing/vector-regnum`
- Frozen Main-PC Fabric legacy checkout:
  `/home/iank/Desktop/my mods/mods-editing/vector-regnum-fabric-legacy`
- Current NeoForge Hermes guarded mirror:
  `ian-kengott@100.88.229.63:/home/ian-kengott/projects/vector-regnum`
- Main-PC launcher: `/home/iank/Desktop/Vector-Regnum.desktop`
- **Execution host (Ian, 2026-12-23).** For ongoing Vector-Regnum testing,
  Ian authorized NixOS (`nixos` / `iank`), and later that day allowed Hermes
  again. Use either. This covers builds, automated tests and isolated development
  client/server checks, including necessary test captures and inspection. Avoid
  unrelated GUI launches. On NixOS use `scripts/local-test.sh`, on Hermes
  `scripts/hermes-test.sh`: both limit memory. Ian's game may run on NixOS or on a
  Hermes server, so leave it alone and wait when memory is short. Preserve all
  remote host guards. Label evidence with the actual host and use disposable test
  worlds.
- Check available memory before each run. Limit the entire test process group,
  including Java children, leave desktop headroom and stop the job under
  memory pressure. Run one workload at a time.
- Development port: loopback `25575` only.
- Hermes owns only `vector-regnum-dev-server.service` and
  `vector-regnum-dev-client.service`. The local launcher owns only
  `vector-regnum-local-server.service`.
- Never touch port 25565, production/modpack servers, tmux Minecraft sessions,
  the normal launcher, or unrelated saves while testing this project.
- Preserve unrelated user changes. Do not sync to Hermes until the guarded
  scripts have verified its identity and ownership marker.
- The active public remote is `https://github.com/iankengott/vector-regnum`.
  Every companion public remote and its exact local path is recorded in
  `docs/REPOSITORY_MAP.md`; do not merge their scopes back into this mod.

## Verification and handoff

Before syncing, testing or launching, follow [the scripts guide](scripts/README.md)
and [required verification ladder](docs/DEVELOPMENT_CHECKS.md#required-verification-ladder).
Documentation alone needs no game launch. Core logic requires local automation,
GameTests and overlay checks. Gameplay, visuals, commands, persistence and NeoForge
integration also require client/server checks and direct visual inspection on the authorized host.
Stop only the test processes you started afterward unless Ian requests otherwise.

Record progress, test counts and inspected evidence once in the roadmap.
For distinct features inside an open priority, add an indented checkbox with
a short bold name under its numbered entry. The live dashboard reads these
checks separately from milestone totals. Keep player-facing changes under
`## Unreleased` in CHANGELOG.md until packaged. Update
the README when confirmed features or limitations change, the scripts guide when
test or launch behavior changes, and the vault hub and memory with links to the
current handoff. Keep worlds, logs, Gradle output and `visual-evidence/` out of git.
Only add inspected images to Regnum Hub at the roadmap's release-ready milestone.

When a numbered priority is completed, check it in the canonical queue and
remove its remaining-work wording everywhere in the same pass. Confirm that a
fresh search for stale test counts, old guide versions, and claims that the
completed work "still remains" returns no misleading handoff text.

Do not check off a roadmap item merely because a class or stub exists. It needs
an end-to-end playable path, bounded failure behavior, automated coverage, and
visual confirmation when it affects the game.
