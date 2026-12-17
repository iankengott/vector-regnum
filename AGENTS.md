# Vector-Regnum AI handoff

This file is the starting point for any AI or developer continuing the mod.
This is the active Vector-Regnum NeoForge 1.21.1 repository. The playable,
verified but deprecated Fabric alpha is preserved in a separate legacy
repository and is historical reference only.

## Read first

1. Read `README.md` for the current feature set, commands, and confirmed facts.
2. Read `ROADMAP.md`. Its numbered **Next priorities** queue is the canonical
   work order; the later sections give the acceptance scope for those items.
3. Read `scripts/README.md` before launching, syncing, or testing on Hermes.
4. Read `docs/SMP_INTEGRATION_DECISIONS.md` and
   `docs/REPOSITORY_MAP.md` for the recovered SMP decisions and project scope.
5. Run `hostname; whoami` before using a machine-specific path. The main PC is
   `nixos`/`iank`; Hermes is `ian-kengott-GF63-Thin-11SC`/`ian-kengott`.

When asked for "what is next," report the first unfinished entries in the
numbered queue. Never include a checked entry in an unfinished-priority list.
Do not describe checked priorities as production-complete: they have coherent
end-to-end alpha passes, but still need balance and hardening.

## Current handoff checkpoint

Updated 17 December 2026. Re-read `ROADMAP.md` before reporting or
implementing work; its numbered queue supersedes this section.

**Published baseline.** Priority 29 is the verified packaged alpha (353 JUnit,
62 production GameTests); see `docs/PRIORITY_29_HANDOFF.md`. Priority 30 media
is in `docs/PRIORITY_30_VALIDATION.md`. Priority 30a (Modrinth) is on hold for
AI-provenance and media eligibility, not a technical failure. Only Ian may
approve or submit it.

**Active development: priorities 31–35.** All five are open. The December
source tree is a development build, not a release. Where to look:

- `docs/NEXT_ROADMAP_GATES.md`: the acceptance ledger. For each open row it
  lists established evidence and what is still missing. Start here.
- `ROADMAP.md` sections "Priority 32: unified mana simulation (open)" and
  "Development checkpoint for priorities 31–35 (2026-12-16)".
- `docs/EMERGENT_MAGIC.md`: gameplay laws and the design vision.
- `docs/UNIFIED_MANA_SIMULATION.md`: world simulation design and trials.
- `docs/ITEM_BLOCK_ART.md`: the separate art overhaul. It does not change
  the priority order.

Latest documented runs: 692 Java tests with two ordinary 301-test live runs,
and a full 686 Java / 301 live twice / 1 isolated checkpoint. Counts appear
per feature in those docs. Treat any code written after the last exact Hermes
run as unverified.

**Design vision (Ian, 17 December 2026).** Magic is a branch of physics.
Mana is a field alongside the electromagnetic and other fields, simulated
continuously whether or not anyone casts. A god built sigils from quantum
sigils, primitive binary operations comparable to transistors. Sigils act like
functions, circles like programs and spells like finished applications. A
human's small direct control gates mana from a high-potential source, and the
source pays for the output. Hardcode only primitives, physical laws and
simulation limits; everything else must emerge. Circles nest inside circles,
and players may invent links that split one huge spell across many scrolls.
Ordinary players can just use a found spell; deeper study is optional. Read
"Magic is a branch of physics" in `docs/EMERGENT_MAGIC.md` before changing
gameplay.

**Repository state.** All work through 17 December 2026 is committed locally
on `main` and pushed to `origin`. Do not reset, clean, or stash someone else's
uncommitted work. Ask Ian before committing or pushing, and check for running
agents first so a commit does not capture half-finished work.

## Subagent collaboration

Ian wants implementation work delegated into bounded independent subtasks when
concurrency is useful. Use OpenAI Codex subagents only, with model
`gpt-6-luna` at `max` reasoning. If GPT-6 Luna max is unavailable, keep the work
in the parent unless Ian explicitly approves another profile. Do not use a
non-OpenAI agent for this repository.

Do not assign agents overlapping files. Give each agent a concrete scope and
state read-only when it must not write. The parent owns final integration,
documentation, and the complete verification ladder, and must independently
verify agent output rather than trusting a summary.

## Repository and machine boundaries

- Active Main-PC NeoForge checkout:
  `/home/iank/Desktop/my mods/mods-editing/vector-regnum`
- Frozen Main-PC Fabric legacy checkout:
  `/home/iank/Desktop/my mods/mods-editing/vector-regnum-fabric-legacy`
- Current NeoForge Hermes guarded mirror:
  `ian-kengott@100.88.229.63:/home/ian-kengott/projects/vector-regnum`
- Main-PC launcher: `/home/iank/Desktop/Vector-Regnum.desktop`
- **Execution-host policy (Ian, 2026-08-27):** Hermes is the default for all
  builds, tests, Minecraft launches, screenshots, and visual inspection. Do not
  open Minecraft, a launcher, another GUI, or a visual artifact on NixOS unless
  it is necessary. Before doing so, tell Ian exactly what must run or open and
  wait for his explicit approval. Canonical source-file edits in the shared
  Main-PC checkout do not authorize local execution; inspect and test through
  the guarded Hermes mirror whenever possible.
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

## Required verification ladder

Use verification proportionate to the change, but gameplay or visual work is
not complete without the full NeoForge ladder.

1. On Hermes, use Java 21 and run the complete automated suite and the real
   NeoForge GameTest server. Sync through the guarded script first; do not run
   this ladder on NixOS without Ian's explicit approval.

   ```bash
   scripts/hermes-sync.sh
   scripts/hermes-build.sh
   ssh ian-kengott@100.88.229.63 \
     'cd /home/ian-kengott/projects/vector-regnum && env JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin ./gradlew --no-daemon runGameTestServer'
   ```

   The Hermes runtime mirror has no `.git`. Run the Hermes-side overlay diff
   check from `scripts/README.md`; it uses a fresh public clone so
   `git diff --check` covers the candidate tree without running on NixOS.

   The GameTest process must report all 62 required tests passed. Its live
   parity test validates registry IDs, attachments, payload directions,
   creative-tab membership, and the command root against
   `data/vector_regnum/registration_parity.json`.

2. Exercise server/client integration on Hermes through the guarded scripts:

   ```bash
   scripts/hermes-sync.sh
   scripts/hermes-build.sh
   scripts/hermes-client.sh restart
   scripts/hermes-client.sh logs
   scripts/hermes-screenshot.sh window
   scripts/hermes-client.sh stop
   ```

   Confirm the log contains `VISUAL_CHECKPOINT_READY` for the automated
   showcase when applicable. A screenshot file alone is not a visual test:
   open it, inspect the requested behavior, and record what was actually seen.
   Always stop the two Hermes development units afterward unless the user asks
   to keep them open.

3. A Main-PC playable gate is approval-only. If it is genuinely necessary,
   stop and ask Ian before opening `/home/iank/Desktop/Vector-Regnum.desktop`
   or any NixOS visual artifact. State what Hermes could not prove. After Ian
   approves, inspect the requested behavior, close Minecraft normally, and
   confirm the local server unit is inactive and loopback port 25575 is free.
   Without approval, finish the runtime and visual ladder on Hermes and record
   that the closeout was Hermes-only.

Pure documentation changes do not require Minecraft launches. Pure core logic
normally requires step 1; any player-visible, rendering, command, persistence,
or NeoForge integration change requires steps 1–2 and direct Hermes visual
inspection. Step 3 applies only after Ian explicitly approves a NixOS gate.

## Regression invariants

- No magic circle follows a player by default. A requested preview is unique
  per player, anchored to its captured world position, bounded in particles,
  and expires.
- All casting and mana mutation is server-authoritative. The VM is tick-driven
  and must retain hard work, lifetime, stack, loop, range, result, and duration
  limits.
- Entity raycasts respect block occlusion; remote mana draw requires the same
  dimension and a loaded source chunk.
- In the Fabric legacy snapshot, scrolls are consumed only on the first accepted
  successful cast, spellbooks are reusable, and tablets cast from their verified
  stored anchor. The NeoForge reagent/media priority intentionally supersedes
  this: genuine spell faults consume committed resources, while policy,
  unloaded-target, shutdown, and engine failures do not.
- Temporary world effects must survive restart safely through scheduled world
  ticks rather than process-local cleanup state.
- Running spells and compatibility visuals fail closed when their owner dies,
  disconnects, changes dimension, or leaves a loaded owner chunk. Player
  targets respect server PvP, spectator, team friendly-fire, and claim policy.
- Automation ingress carries only immutable bounded frames; only its claimed
  server tick thread may touch worlds, VMs, mana, or relay state. Offline owners
  and unloaded relay chunks never execute.
- Presentation consumes compact authoritative events and is strictly cosmetic.
  LOD or accessibility settings may remove expressive layers but never the
  mechanics-derived truth telegraph or alter a gameplay outcome.
- Veil is optional client presentation infrastructure only. It must never be
  required for dedicated-server startup, authoritative gameplay, or mandatory
  truth telegraphs; the built-in renderer and accessible low-LOD path remain
  functional when Veil or post-processing is unavailable.
- With Veil active, Veil/Quasar owns every Vector-Regnum particle-based
  animation except Minecraft enchanting-table particles. Built-in particle
  animation code remains available only for Veil-absent or failed fallback.
- Tutorial changes require bumping the versioned guide attachment so existing
  players receive the revised manual.
- The Hermes automated showcase is gated by
  `VECTOR_REGNUM_VISUAL_CHECK=1`; normal local play must not stage it.
- Canonical NeoForge elemental identity is one permanent natural element;
  attunement remains mutable. Frost becomes Ice, Void is rare, Arcane is neutral
  raw mana, and affinity efficiency uses bounded 100/75/50/25% bands.
- Persistent effects require versioned ownership, upkeep, endpoint/deadline,
  offline/unloaded/restart reconciliation, and idempotent cleanup. Failure to pay
  or conclude produces bounded deterministic Wild Magic.
- Parallel branches may share `Push`/`Pop`, but shared operations are atomic and
  branches advance in deterministic server-tick order. OS threads never mutate
  VM/world/mana state directly.
- Every cooperative ritual requires explicit approval from every contributor
  for that individual ritual and its exact maximum commitment.

## Keeping the handoff current

After a meaningful change:

- update `ROADMAP.md` and the confirmed/unfinished sections of `README.md`;
- update `scripts/README.md` if any test or launch behavior changes;
- update the Vector-Regnum project memory and project hub in the Obsidian
  memory vault on the main PC;
- record new automated test counts and the latest inspected visual evidence;
- keep generated worlds, logs, Gradle output, and `visual-evidence/` out of git.
- update the Regnum Hub with inspected in-game images only when the roadmap's
  release milestone says the NeoForge mod is finished or release-ready.

When a numbered priority is completed, check it in the canonical queue and
remove its remaining-work wording everywhere in the same pass. Confirm that a
fresh search for stale test counts, old guide versions, and claims that the
completed work "still remains" returns no misleading handoff text.

Do not check off a roadmap item merely because a class or stub exists. It needs
an end-to-end playable path, bounded failure behavior, automated coverage, and
visual confirmation when it affects the game.
