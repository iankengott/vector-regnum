# Development launch workflows

These scripts build and launch the active NeoForge 1.21.1 repository. The
deprecated Fabric alpha remains reproducible in the separate
`vector-regnum-fabric-legacy` checkout at `c7371ca`.

## Main PC one-click launcher

`scripts/local-play.sh` backs the executable **Play Vector-Regnum** shortcut at
`~/Desktop/Vector-Regnum.desktop`. It resolves Java 21 declaratively, stages the
same checked-in test-world configuration used on Hermes, starts the server in
the owned transient unit `vector-regnum-local-server.service`, waits for
`127.0.0.1:25575`, and launches the quick-play client through `steam-run` for
NixOS graphics-driver access. The local client enables the exact optional Veil
4.4.1 runtime; the dedicated server remains dependency-free.

Closing Minecraft triggers the launcher's cleanup trap, which stops and
collects the server unit. The launcher refuses unexpected JARs in either dev
`mods/` directory, a second active launcher, and any pre-existing port-25575
listener. It also runs `scripts/check-dev-server-config.sh` before starting and
requires exactly `eula=true`, `server-port=25575`, and
`server-ip=127.0.0.1`; `scripts/verify-port.sh` exercises both its positive and
unsafe-fixture paths. Its readiness gate also inspects the live socket and
uses `scripts/check-dev-listener.sh` to reject wildcard, IPv6, or duplicate
listeners; the verifier exercises those negative fixtures too. The desktop entry calls
`/run/current-system/sw/bin/bash`,
not a versioned `/nix/store` system path, so weekly Nix garbage collection
cannot break it.

The Main-PC release or roadmap visual gate is approval-only. Ask Ian before
opening anything on NixOS. After he approves this NixOS-only gate, run:

```bash
scripts/priority21-local-visual-wizard.sh
```

The wizard does not open, focus, type into, or close Minecraft. It preflights
the isolated launcher, gives the human an explicit in-game checklist, and then
verifies permanent natural identity versus mutable channel attunement, Ice
terminology and visuals, the then-current Field Manual v7 (the repository now
ships v15), authored/library casts, resource
reload, accessible low LOD, the IPv4 endpoint, owned-unit cleanup, and free
port after the human closes Minecraft normally. It writes the ignored evidence
record `visual-evidence/main-pc-priority21-visual-attestation.txt` only after
every human and automatic gate passes. The implementation remains in the
combined `priority20-local-visual-wizard.sh`; the priority-21 entry point is a
stable wrapper.

For the 2026-08-22 priority-21 closeout, Ian explicitly reported that the
corrected final artifact was “all good” after the earlier full visual exercise;
the later rendering-only change was then opened through the real desktop
launcher and its guide was directly inspected before and after the fix. No
wizard attestation file was retroactively synthesized. That split evidence and
the normal shutdown/port checks are recorded in
`docs/PRIORITY_21_DECISIONS.tsv`. Future human roadmap gates should use the
wizard so their complete checklist is captured in one record.

## Priority 22 casting checks

Run the focused casting-method, reagent, escrow, guide, Ponder, JSON, and shell
gate with:

```bash
scripts/verify-priority22.sh
```

Priority 22's final runtime gate was run entirely on Hermes at Ian's direction.
The guarded client must log Veil loading 59 Quasar emitters and
`VISUAL_CHECKPOINT_READY milestone=priority_22 ... ritual_offering=quartz
field_manual=9`. Its live chat log must show a ritual quote with separate
`requested` and `applied` reagent values plus `Nether Quartz committed as
ritual offering (no discount)`. Inspect the captured window rather than
treating the file as evidence by itself, then stop both development units and
confirm Hermes loopback port 25575 is free.

## Priority 23 persistent-effect checks

Run the focused ownership-contract, upkeep state machine, guide/Ponder, JSON,
shell, and source-policy gate with:

```bash
scripts/verify-priority23.sh
```

The production GameTest matrix now contains 34 tests, including seven
priority-23 cases for SavedData round-trip, exact loaded upkeep, pre-halt force
continuation, natural idempotent cleanup, deterministic unpaid collapse,
offline ownership, and unloaded-chunk pausing. The guarded Hermes visual client must log both
`VISUAL_CHECKPOINT_READY milestone=priority_23 ... field_manual=11` and
`PERSISTENT_EFFECT_CHECKPOINT_READY ... contracts=...`, and its live chat must
show the persistent contract registration plus remaining escrow. Capture only
after the second marker, open and inspect the image, then stop both development
units and confirm loopback port 25575 is free.

The 2026-08-29 final Hermes gate logged three live contracts with 12.15 mana
remaining in escrow and no malformed-contract quarantine. Direct inspection of
`visual-evidence/hermes-window-20260829T064530Z.png` confirmed the authored
scene, active spell particles, and all three endpoint/upkeep lines. Both
development units then stopped and port 25575 was free.

## Priority 21 elemental checks

Regenerate the complete bounded Quasar vocabulary from the canonical element
list, then prove the generated tree is unchanged on a second run:

```bash
scripts/generate-priority21-presentation-assets.sh
scripts/generate-priority21-presentation-assets.sh
```

Run the focused matrix, migration, legacy-alias, tuning-item, guide, resource,
and source-policy gate with:

```bash
scripts/verify-priority21.sh
```

The Hermes automated scene first logs `VISUAL_CHECKPOINT_READY` after its
gameplay checks, waits for those bounded cues to expire, and then emits the
two-row canonical palette and logs `ELEMENT_PALETTE_READY ... count=14`.
Capture after the second marker. Exercise both the default Veil client and the
dependency-free fallback with `VR_CLIENT_RENDERER=builtin`.

Use Hermes for guide inspection by default. If a final Main-PC guide gate is
genuinely necessary, stop and ask Ian before opening the real desktop launcher
or a NixOS visual artifact. After approval, inspect the manual itself rather
than inferring rendering from tests. At compact scale, confirm dark text has no
duplicate shadow, illustrations show the complete source and preserve aspect
ratio, the first plate fits the opening viewport, and search results remain
readable. Keep screenshots under the ignored `visual-evidence/guide-audit/`
directory, close Minecraft normally, and confirm the local unit is inactive
and port 25575 is free.

## Priority 20a renderer checks

These commands validate the completed Veil particle migration. Active Veil
replaces every Vector-Regnum particle animation except enchanting-table
particles, the automated allowlist guards that rule, and the automated plus
Hermes-present/absent gates passed on 2026-08-21. The human-controlled Main-PC
desktop attestation also passed on the final artifact that day.

Check the live handoff documents for claims that contradict the completed
priority before closing later documentation passes:

```bash
scripts/check-handoff-docs.sh
```

Run the deterministic dependency, classloading, resource, and focused-test
gate with:

```bash
scripts/verify-priority20a.sh
```

The priority-20a compatibility matrix currently depends on the Main-PC Prism
instance at `/home/iank/.local/share/PrismLauncher/instances/1.21.1`. Do not
run it on NixOS without Ian's explicit approval. If a future change needs this
gate, first determine whether the verified artifacts can be staged on Hermes;
otherwise stop and explain why Main-PC execution is necessary before asking.
After approval, `scripts/priority20a-compat-matrix.sh run` stages exact
SHA-256-verified Veil 4.4.1, Create 6.0.10, Sodium 0.8.13-beta.2, Iris
1.8.14-beta.1, and Bliss 2.1.2 artifacts from the target Prism pack into
ignored isolated run directories. It never changes the live pack. The run
stages a Create mechanical press and cogwheel in the automated scene, requires
Iris-safe Veil compatibility mode, and rejects unexpected high-severity OpenGL
diagnostics. The `stage` and `check` actions can be run separately.

## Local tests on NixOS

Ian allowed tests on NixOS on December 23, 2026. Hermes works too, see
[below](#hermes-development-workflow).
`scripts/local-test.sh` copies the working tree to `~/.cache/vector-regnum-local-test`
and runs there, so the checkout's `build/` and `run/` stay untouched.

| Command | What it does | Time | Peak memory |
| --- | --- | ---: | ---: |
| `check` | Java tests and GameTests side by side, each in its own copy | 1.5 min | 6 GB |
| `restarts [jar]` | all ten restart checks in four copies, and the companion trial with a `regnum-progression` JAR | 4 min | 6.5 GB |
| `scene <dir>` | plays `steps.txt` in a hidden client or two and a server and saves pictures | 1.5 min | 4 GB |
| `gradle <tasks>` | any other Gradle task in the copy | | |

- One systemd unit, `vector-regnum-local-test.service`, holds everything the job starts.
  `VR_LOCAL_MEMORY_GB` limits their sum (default 8, use 10 for `check` and `scene` and 12
  for `restarts`). There is no swap, and the whole job dies if it passes the limit.
- It refuses to start without that much memory plus `VR_LOCAL_HEADROOM_GB` (default 6),
  while other Java programs run or while port 25575 is taken. It stops by itself when
  the desktop runs low.
- `VR_LOCAL_SECONDS` is the time limit (default 1800).
- `check` deletes the last GameTest world in its copy first, and `hermes-test.sh gametests`
  does so on Hermes. A world used again keeps old heat that never cools and grows by gigabytes.
- The scene client draws on a private Xvfb display in software and has no sound. Nothing
  shows on the desktop. It cannot judge frame rate, shaders or audio. The steps are
  listed in `scripts/local-scene.py`; `dev/scenes/sealed-walls` is an example. A first
  step of `size 1920 1080` makes the pictures that large.
  A step of `players 2` at the top (after `size`) adds a second client, Mate, on its own
  display. `mate <step>` sends a step to Mate, and `mate shot x` saves Mate's view. Both
  players are operators. Set `VR_LOCAL_MEMORY_GB=12` for two players.
  `server <command>` types into the server console and fails if nothing answers. Use it
  instead of `chat /...` with two players, because typed keys can land in the other window.
  Set `VR_SCENE_VEIL=0` to film the same scene without Veil.
  `priority34-casting-types` films the four ways to cast from both sides at a fifth of the speed, and the choice.
  `priority34-fingers` looks at the fingers and both rings close up, on slim and wide arms.
  `VR_SCENE_EXTRAS=<dir>` films with other client mods and resource packs, copied from `mods/*.jar` and
  `resourcepacks/*.zip` in that directory. Lines in its `options.txt` are added to the game options. The Fingers pack needs Entity Model Features and Entity Texture Features.
  Keep such files out of git.
  `priority34-casting-choice` shows the choice on the smallest screen, and `priority33-mana-in-a-body` a player who holds
  more and more mana, burns and cools in water.
  `priority36-together` films a giant and an ordinary player casting side by side.
  `priority36-blocks`, `priority36-wardrobe` and `priority36-smith` show the new models. In the last two the
  experience level asks for a turned body (45° each), slim arms (from 8) and a cape (from 16).
  The mod ignores it, so without a turntable class in a scratch copy those pictures all
  show the front.
- Pictures land in the copy under `run/scene/shots`. The next scene deletes them, so
  copy the ones you inspected to `visual-evidence/nixos-<name>-<date>/`.

- The test processes write one shared `fml.toml` when they start. If two collide and one
  cannot start, the script runs that Gradle task once more and prints `LOCAL_TEST_AGAIN`.
  A failed test is never run again.
- `priority33-physics-looks` shows a barrier as it wears out, the ice nova from cold to
  melt, and thrown stone, ice and water on their way, by night and by day.
- `priority33-veil-signs` boils, melts and freezes a real block, cools hot copper with water and
  presses mana through a wall. Each part uses its own kind of copper, because a block keeps
  the heat of the part before it.

- `priority33-crowd` measures many casters at once with `/vectorregnum showcase crowd <0|1|2|3>`
  (gather, cast, hit, link). `priority33-link-crowd` runs the last one every tick: each mob holds the next,
  shines a beam and strikes three others. Read the `effects=` lines in the client log: `gpu_us` and `cpu_us` are means of three
  seconds, and `most_gpu_us` and `most_cpu_us` are the worst frame. `of_that_building_us` is the part spent on building shapes.
  `garbage_kb` is what one frame of this drawing leaves for Java to collect, `building_kb` the part from building, and `of_all_kb`
  what the whole render thread makes. A frame over 8 ms gets a `SLOW` line: `ran_us` is the time the thread really worked, and
  `collecting_ms` the garbage collection in it.
  Recording on the same machine slows single frames, so read the worst ones without it. NixOS draws in software, so take costs from Hermes.

The restart scripts are the same ones Hermes uses. `scripts/lib/test-host.sh` lets them
run only in the guarded Hermes mirror or in a local copy inside that job.

## Hermes development workflow

Allowed again since December 23, 2026. Hermes also hosts Ian's game servers, so run
tests there under a memory limit:

```bash
scripts/hermes-sync.sh
scripts/hermes-test.sh units
scripts/hermes-test.sh gametests
scripts/hermes-test.sh run <command>...
```

`hermes-test.sh` holds the job and its Java children in one unit with 6 GB and no swap
(`VR_HERMES_MEMORY_GB`). It refuses to start unless 5 GB stay free beside that
(`VR_HERMES_HEADROOM_GB`), while another test runs or while port 25575 is taken. It
never cleans `build/`, and logs stay there in `hermes-<name>.log`. `hermes-build.sh`
and `hermes-client.sh` have no such limit, so check free memory first.


These scripts synchronize Vector-Regnum to a dedicated development worktree on
Hermes, verify it with JDK 21, launch an isolated NeoForge server and client,
and bring visual evidence back to this repository. They do not install the mod
into Hermes's normal Minecraft launcher and do not control any production
server, tmux session, or dashboard service.

The default destination is fixed:

```text
ian-kengott@100.88.229.63:/home/ian-kengott/projects/vector-regnum
```

## Normal loop

From the repository root:

```bash
scripts/hermes-sync.sh
scripts/hermes-build.sh
scripts/hermes-client.sh restart
scripts/hermes-client.sh logs
```

Every actual `start` or `restart` launches the server from a clean generated
test world. Immediately before `runServer`, the guarded controller runs
`scripts/hermes-reset-test-world.sh` on Hermes. It deletes only the contents of
`run/server/vector-regnum-test/` other than `playerdata/`, `advancements/`, and
`stats/`, so player identity, inventory/progression attachments, advancements,
and statistics survive while chunks, entities, points of interest, level data,
SavedData/effect ledgers, dimensions, and staged-block residue do not. The
reset refuses the wrong host, user, worktree marker, level name, unit state,
port, path, or any symlinked protected directory. Do not bypass this reset for
visual evidence: a fresh flat world is part of the reproducibility contract.

Hermes clients use Veil by default. Set `VR_CLIENT_RENDERER=builtin` on the
client command to prove the dependency-free fallback, for example:

```bash
VR_CLIENT_RENDERER=builtin scripts/hermes-client.sh restart
```

## Five-spell expansion metrics

After a guarded sync and build, generate the authoritative Fireball, Storm Arc,
Tidal Prison, Stone Aegis, and Teleport cost/timing table on Hermes with:

```bash
ssh ian-kengott@100.88.229.63 \
  'cd /home/ian-kengott/projects/vector-regnum && scripts/report-five-spell-metrics.sh'
```

The report warms each semantic adapter/lowerer path 2,000 times and records the
median of 2,001 compiles. It prints aligned and 75/50/25%-affinity mana, bare
cast wind-up, quoted versus committed upkeep, duration, cadence, and per-cadence
debit. Instant spells show the configured upkeep quote floor but commit zero
upkeep because they register no continuing effect.

The 2026-08-29 five-spell expansion checkpoint passed 267 JUnit tests and all
34 then-current production GameTests. The guarded client logged 20 library
spells, Field Manual v11, all five expansion programs, and 59 loaded Quasar
emitters. Direct
inspection of `visual-evidence/hermes-window-20260829T111619Z.png` showed a
bounded vertical Stone Aegis ward centered on the staged scene alongside the
three-contract/12.15 μ escrow status. Both units stopped and port 25575 was
free.

## Priority-24 shared-control verifier

After a guarded sync, run `scripts/verify-priority24.sh` on Hermes. It checks
the append-only advanced-control opcode vocabulary, every named VM bound, the
no-threading ownership rule, Field Manual v12, the live registration-parity
contract, focused JUnit discovery, JSON, shell syntax, and whitespace. A
passing candidate reports:

```text
PRIORITY24_VERIFY_OK junit_classes=3 gametests=5 opcodes=12 guide=13
```

The guarded priority-24 client must also log
`VISUAL_CHECKPOINT_READY milestone=priority_24`. The completed pass reports 289
JUnit tests and all 39 GameTests. An initial video exposed a sustained
Featherfall cloud volume obscuring the camera in both Veil and built-in
renderers. Its truth cue is now feet-anchored with a 0.65-block radius, and the
showcase waits for earlier cast preludes to expire. Direct inspection of
`visual-evidence/hermes-window-20260829T214514Z.mp4` and its untouched WebM
source confirmed that the world, staged structure, HUD, and checkpoint text
remain readable throughout the corrected eight-second run.

## Priority-25 cooperative ritual verifier

After a guarded sync, run `scripts/verify-priority25.sh` on Hermes. It checks
the bounded ritual domain and NeoForge service, explicit exact-term commands,
split and replicate modes, the checksummed player escrow attachment and live
registration manifest, Field Manual v13, the cooperative Ponder, five
production GameTests, the no-threading ownership rule, focused JUnit classes,
JSON, shell syntax, and whitespace. A passing candidate reports:

```text
PRIORITY25_VERIFY_OK junit_classes=5 gametests=5 guide=13 modes=2
```

The guarded client must log
`VISUAL_CHECKPOINT_READY milestone=priority_25`. The checkpoint is explicitly
an authored contract lesson because the guarded visual workflow has one real
client and cooperative execution requires at least two players. It labels both
modes, exact per-contributor approval, atomic escrow, and the five-GameTest
multiplayer proof. Direct inspection of the 12-second focused-window recording
`visual-evidence/hermes-window-20260830T042821Z.mp4` found the full contract
text readable through source second 9 and faded by second 10; the staged
structure and HUD remained readable after the opening particle flash. The
GNOME screenshot portal did not expose its Share button, so the video is the
visual artifact for this pass.

## Priority-26 recovered-mechanic checks

Run the focused capability-policy, semantic opcode, accessibility codec, guide,
Ponder, JSON, shell, and whitespace gate with:

```bash
scripts/verify-priority26.sh
```

The production GameTest matrix includes three priority-26 cases for the shared
server policy, deterministic bounded Wild Magic envelopes, and the render-only
capability under disabled PvP. The guarded client checkpoint must keep the
attention warning and other mechanics-derived truth cues visible while reduced
motion, photosensitive, density, camera, or audio controls remove only optional
expression. Sensory preferences are versioned and local; they never change
server outcomes.

## Priority-27 integration API checks

After a guarded sync, run `scripts/verify-priority27.sh` on Hermes. It checks
the loader-neutral package boundary, v1 metadata and bounds, absence of hard
companion dependencies, live registration parity source, six production
GameTests, four focused JUnit classes, JSON, shell syntax, and whitespace. A
passing candidate reports:

```text
PRIORITY27_VERIFY_OK junit_classes=4 gametests=6 api_version=1 domains=6
```

The guarded client must log `VISUAL_CHECKPOINT_READY milestone=priority_27`
with API version 1, six optional domains, zero companion dependencies, the
provider/listener/query bounds, server authority, and the six-GameTest proof.
The accepted evidence is
`visual-evidence/hermes-window-20260901T053159Z.mp4`. Its timestamped contact
sheet and full source frame at second 6 showed the API-v1 title, all
six domains, the no-dependency statement, and the bounded hook summary
readable over the staged structure. The earlier
`hermes-window-20260831T233304Z.mp4` began after the chat faded and is retained
only as negative timing evidence, not as the acceptance artifact.

## Priority 28 balance, abuse, and pack gates

After guarded sync, run these on Hermes with Java 21:

```bash
scripts/verify-priority28.sh
scripts/report-priority28-balance.sh
scripts/profile-priority28.sh
scripts/hermes-diff-check.sh
```

The reports are under `build/minecraft-junit/build/reports/`. The balance and
logical-work TSVs use fixed inputs and stable results. The separate
`priority28-timings.tsv` reports observed median and p95 compile times for all
20 spells after warmup. Timing is not a correctness threshold or a claim about
loaded multiplayer tick performance.

For the real process-restart check, first run the ordinary guarded client from
a reset world and wait for `VISUAL_CHECKPOINT_READY milestone=priority_28`.
Record `persistence_claim=created` and the player schema. Stop
both units, then use `VR_TEST_WORLD_MODE=preserve scripts/hermes-client.sh start`.
The second server must report `persistence_claim=restored`. Priority 31 retired
the research grant counter. The original 65-case run is a historical
checkpoint; use the current required count in the GameTest section below.
The spatial tests cover a short jump, insufficient mana and a farther
destination during wind-up. The Master Book permission test checks a normal
player, an elevated source acting as a non-operator, and console fallback.
For live revocation, stop both units and back up `dev/hermes/server.properties`
and `run/server/ops.json`. Append `function-permission-level=3` to the mirror's
properties and give Dev level 2. After the checkpoint, add a world datapack
`vrcheck` whose function `vrcheck:revoke` contains `deop Dev`. As Dev, run
`/reload`, then `/schedule function vrcheck:revoke 300t`, and open the Master
Book. It must close without input once `ops.json` is empty. Restore both files,
remove the datapack and run the overlay diff check. The guarded scripts expose no
server console, and RCON would need a second port.
For the operator visual check, use the isolated Dev character at level 2,
open `/vectorregnum master`, search for spatial and check the price and
Teleport program. Use `/vectorregnum master 0 migration frost` to check
the migration page. Scroll down to verify the current schema, Frost alias,
starter receipt and manual version. Restore the original operator list
after stopping the units.
This explicit mode preserves world SavedData as well as player data. Normal
launches still reset the generated world. Capture and directly inspect the
checkpoint, then stop both units.

The target-pack gate reads the Main-PC Prism mods and its exact AutoModpack
overlay, verifies available manifest hashes, and copies a named snapshot into
isolated Hermes directories. It does not change the live pack or production
server. From the Main-PC source checkout:

```bash
scripts/priority28-pack-gate.sh start
scripts/priority28-pack-gate.sh check
scripts/hermes-record-video.sh 12
scripts/priority28-pack-gate.sh stop
```

`start` stages the snapshot and installs production NeoForge 21.1.248 client
and server runtimes. The client uses a fixed offline test identity against the
isolated server on `127.0.0.1:25575`. Both runtimes load the built candidate JAR.
The pack's own renderer dependencies remain present. Development launch
workarounds and JAR exclusions are not used. The isolated server disables
AutoModpack distribution because the complete snapshot is already staged and
hashed; `runtime-overrides.tsv` records that test-only setting. `snapshot.tsv`,
`snapshot.properties`, `missing-manifest-artifacts.tsv`, and `candidate.sha256`
name the actual installed snapshot; a missing manifest row must be disclosed
instead of treating that artifact as tested. `check` verifies copied JAR hashes,
the candidate on both sides, successful server startup, client connection and
the priority-28 checkpoint. Direct inspection is still required.

Use the pack profile when controlling these production processes directly:
`VR_TEST_PROFILE=priority28-pack VR_TEST_WORLD_MODE=preserve scripts/hermes-client.sh ACTION`.
Its ownership check requires the exact installed Java argument files. The
ordinary profile only controls Gradle development processes. Both profiles
use the same two exclusive development unit names and loopback port.

The accepted 2026-09-07 candidate passed 341 JUnit tests, all 59 GameTests,
`PRIORITY28_VERIFY_OK`, both reports, and `HERMES_DIFF_CHECK_OK`. The reset run
logged `persistence_claim=created`; a new server/client process pair in
preserve mode logged `persistence_claim=restored`, schema 3, and
`unlocks_added=0`. The pack snapshot contained 277 effective JARs and 227
server-compatible JARs before the candidate was added to each side. The
installed snapshot lacked `subphysicsstaff-0.1.1b.jar`, recorded in
`missing-manifest-artifacts.tsv`. Direct inspection accepted
`visual-evidence/hermes-window-20260907T081202Z.mp4` for the production pack
and `visual-evidence/hermes-window-20260907T082239Z.mp4` for the restored
ordinary client. Both showed the priority-28 title, 20 spells, four affinity
bands, server config, and bounded load over the staged world. Both units were
then stopped and port 25575 was free.

## Item and block art review

Use the guarded Hermes build and live server ladder, then verify the whole
registry-backed art graph in the guarded mirror:

```bash
python3 scripts/check-item-block-art.py --all-player-content
```

Review the actual compact inventory, held views, and the placed showcase from an
oblique angle. The showcase stages ten physical Regnum blocks in two rows.
The input helper only acts on the focused development Minecraft window under
its verified systemd unit and loopback listener. Use `use-held` only over an
observed valid target in the disposable development scene; it right-clicks
without moving the camera. `crouch <seconds> [--use]` holds sneak for up to
five seconds and can right-click once, for linking relays and gathering loose
mana. `mine <seconds>` holds attack for up to five seconds. Capture only the owned window with
`hermes-record-video.sh`. Stop both owned units and verify 25575 is free.
See the [art ledger](../docs/ITEM_BLOCK_ART.md) for exact coverage and evidence.

## Emergent development preview

Run `scripts/hermes-client.sh start` on the verified mirror. To include the
heat junction, use `scripts/hermes-record-video.sh 23` for a window-only clip
when the server signals `THERMAL_PREVIEW_READY`. For the shorter path and
field check, use `scripts/hermes-record-video.sh 19` at `THERMAL_PATH_READY`
instead. The short sequence advances through
`OPTICS_PREVIEW_READY` and `FIELD_SIGHT_PREVIEW_READY`. Stop the guarded
units after capture and verify no listener remains on 25575. The reviewed
Veil window recording `visual-evidence/hermes-window-20261217T020616Z.mp4`
shows the bent and reflected paths, followed by opposed chevrons and
intersecting, segmented field contours. The shapes are easier to see against
blocks than sky. Review the rendered visuals, not just log markers. These
synthetic cues are deliberately visible without earning Field Sight.
The built-in renderer repeated those cues at 5.5 and 12.7 seconds in
`visual-evidence/hermes-window-20261217T021459Z.mp4`. The faint rear arcs
on bright sky prompted a subsequent contrast adjustment.

The earlier Veil clip `visual-evidence/hermes-window-20261217T022413Z.mp4`
(854×480, 30 fps, 19 seconds) was recorded from the 476/184 candidate.
Frame 165 shows glass bends and a reflected V; frame 381 shows the pale
front arrows and the now legible dark-backed upper arcs against sky. Frame
555 shows no lingering contours. The client logged one nonfatal
`veil:light/point` shader validation warning. This run did not exercise
the editor by hand or measure performance with multiple humans. The
guarded stop left both development units inactive and 25575 free.

The 510/236 Veil check used the full 23 seconds (854×480, 30 fps) in
`visual-evidence/hermes-window-20261217T030405Z.mp4`, SHA-256
`988312144d0df67b58a806f36b35bb7b7fdcc37c6e7350a2584574a2aa2e1ac4`.
Frame 42 resolves the white incoming and outgoing chevrons on the amber
junction. Frame 255 shows the glass bend and both mirror legs. Frame 474
shows interrupted, overlapping field contours; frame 673 is clear again.
The same nonfatal point shader warning appeared. The only listener was on
127.0.0.1:25575; both units unloaded and the port was free after capture.
These samples do not establish reduced-motion usability, crowded client
performance or real players interpreting the signs without instruction.

The first 513/240 candidate repeated this 23-second Veil sequence in
`visual-evidence/hermes-window-20261217T031821Z.mp4`, SHA-256
`bef2343041a119bc15090164645193433101cd8068d126aa4b6f969d76dcc77e`.
The junction, beam paths, overlapping contours and subsequent clear view
were checked directly. The staged display does not operate a meter. Use
the reservoir flow, identity and authority GameTests for the actual readings,
denials and unchanged balances rather than inferring gameplay from a video.
Both development units were unloaded and 25575 was free after capture.

The final 513/240 candidate replaced only the Field Motion test class.
Its Veil recording `visual-evidence/hermes-window-20261217T032744Z.mp4`
(SHA-256 `c6fc65b55b55d2ad2c6d113584069778ab5422290420ce9e0d917edccb8d2e84`)
begins later in the sequence. Frame 74 shows the two optical paths, frame
255 shows the overlapping fields and frame 474 is clear. Use the previous
recording for the heat junction. The final capture ended with both units
unloaded and port 25575 free.

## Production NeoForge GameTests

The ordinary Gradle `test` task runs JUnit and contract tests. The production
NeoForge GameTests must additionally run inside the real isolated GameTest
server on Hermes when their integration surface changes:

```bash
ssh ian-kengott@100.88.229.63 \
  'cd /home/ian-kengott/projects/vector-regnum && env JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin ./gradlew --no-daemon runGameTestServer'
```

The runner exits after the matrix completes. See the [verification record](../ROADMAP.md#december-21-verification) for the current count. The login, schema-2 migration, mixed-schema claim and eighteen finite-supply
teleport tests live in `FreshSurvivalFieldworkGameTests`. Migration reads
the disposable player's compressed NBT after each of three logouts.
The `mixed_schema_claim_isolated` batch signs two profiles in three times each
and checks private claims, saved drafts and live editor state.
The teleport tests log
`SURVIVAL_JUMP` with the actual price, upkeep, charges and remaining balance.
For the one-block local comparison, collect `case=LOCAL` with `blocks=1`
from both survival spatial batches and check all 13 distinct natural elements.
Compare `case=LAST_CHARGE` with `case=BLOCKED`. Both must report
`nodeCharges=0`. For the blocked case, the ending purse must equal the
supplied amount and the caster must stay put. Check for zero failures and account for
any change in the number of registered tests. The 16 December development build also checks optical
attenuation and expiry, shaped opposing fields and lost permission, sight
eligibility, five crafted instruments, the copper experiment bench, signed
and unsigned journals, lectern copies, teaching through a villager and a
bookshelf, migration, paid invention and revision, strict media admission,
temporary forms, installed conductor swaps and modifier/escrow parity.
Additional trials compare paid book, scroll, engraving, tablet, individual
ritual and redstone relay paths; valid cooperative status combinations;
discounted spatial costs; a mirrored link; a saturated heat sink; dry panes;
geometry and branch guards; and stale queued, pending and sustained effects
after controller replacement. Journal samples include inspection and comparison.
Field Sight tests cover login, opt-in, permission and independent occlusion of
an installation and the affected body.
The library cases check every copied design in non-operator survival
with an independent mana debit. The classroom exercises compare heat
retention, plain and stained window durations, and an iron return.
Motion cases cover a simulated player fall and a later launch,
rotation and drag, gravity expiry, failed settlement, recoil, broken support,
an anchored platform, a powered relay and an occluded target.
The thermal cases exercise two casters sharing copper, a
SavedData round trip, a relay drawing light and lift from one supply, a split
between iron and wood, and a blocked outlet refund covering both blocks.
Two more cases check heat retained along a copper path and a full refund
for a gap. Six surface cases cover raw iron, sand, another player's drop,
a stack, a named item and a two-pulse relay heating gold through copper.
The survival relay suite checks three-pulse freezing, melting and boiling,
occupied water, gold corners, shared heat, air buoyancy, insulation, power
loss, empty mana, offline ownership, saved schedules, material replacement,
broken sinks, loop rejection and a thermostat that restarts after cooling.
The lift test drives mock player ticks to verify levitation expiry.
The tests cover live registration parity, commands, players,
attachments, media/tablet and crystal block entities, scheduled expiry,
serialized tick-queue reload, claim/death migration, relay persistence, remote
ownership, redstone/data automation, same-parent impulse settlement from a real
Vector Step cast, live Fireball impact, Tidal Prison's six-target cap, explicit
duration, and no-target refund, and Teleport destination behavior,
priority-22 casting/escrow behavior, priority-23 durable effect ownership,
reconciliation, collapse, and cleanup, and five priority-24 advanced-control
cases covering shared-stack branch order, iterators, collision/messages,
bounds, and lifecycle cancellation, plus five priority-25 cases for consent
round-trip, exact pre-start refund, split resource combination, replicated VM
copies, and duplicate-safe approval, plus six priority-27 cases for API
metadata, immutable snapshots, ordered providers and cast modifiers,
policy-preserving disruption, loaded-only mana queries, and isolated story
listeners, plus six priority-28 cases for live config, scripted survival,
finite-source multiplayer isolation, admission/lifecycle behavior, and
crowded-query rejection. The parity test reads
`data/vector_regnum/registration_parity.json` and queries the running registry,
payload, attachment, creative-tab, and command state; update that manifest when
an intentional registration changes. A true OS-process stop/start remains part
of the Hermes ladder below.

## Idle mana across chunk boundaries

On Hermes, after the guarded build and with other GameTest runs finished,
use Java 21 and run
`JAVA_TOOL_OPTIONS=-Dneoforge.enabledGameTestNamespaces=vector_regnum_idle_mana_trial ./gradlew --no-daemon runGameTestServer`.
All four required tests should pass. The unloaded-neighbor case checks
refusal at an existing loaded edge. The return case moves the player 16
chunks away using normal player tracking. Look for `IDLE_RELOAD` after
a real unload and a return to a new ticking chunk at the original site.
Expect `IDLE_RECONNECTED` only after the owner returns to a permitted
contact and enrolls again. The first transfer should be four ticks later.
The same UUID then rejoins through a different connection. Check for
`IDLE_LOGIN_SUSPENDED` with a total of 4,608 quanta.
The tests use separate batches because only one idle fixture can enroll
per server at a time. The boundary case needs two
already ticking neighboring chunks and never requests a chunk ticket.

## Multiplayer restart

After a guarded sync and Java 21 build, run `scripts/hermes-multiplayer-restart.sh`
from the Hermes mirror with other GameTest runs stopped. The script runs two
successive JVMs in the isolated `vector_regnum_multiplayer_restart_trial`
namespace. It generates a new UUID for each trial. The first server writes
two disposable player files and an owner-only claim. The second reads the
files before login, checks both migrated players and releases the claim.
Expect one required test per JVM and matching IDs in `MULTIPLAYER_WRITTEN`
and `MULTIPLAYER_RESTORED`. The runner prints the directory containing both
logs. Keep the same GameTest world between phases. Never point this runner
at a player world.

## Active-effect restart

After a guarded sync and Java 21 build, run
`scripts/hermes-effect-restart.sh paid` from the Hermes mirror with
other GameTest runs stopped. Repeat with `replaced`, `same_type`, `unpaid`,
`crash_collapsed` and `crash_emitted`.
The `replaced` case substitutes glowstone after restart. The `same_type`
case removes and reinstalls a Mage Light before shutdown. Look for
`EFFECT_SAME_TYPE` in the first log. The new lamp must remain when the
old spell ends. This check ends before the replacement's fallback tick. Each
run starts two JVMs in the isolated `vector_regnum_effect_restart_trial`
namespace and generates a fresh trial UUID.

The write phase casts a real paid `VM_BEAM 60` lamp with a fixture
balance, or registers a synthetic underfunded record for `unpaid`. It
logs out the owner and prints one `EFFECT_RECEIPT=` line. The runner
validates that line and passes it to the read phase as
`VR_EFFECT_RECEIPT`. It also copies
`run/gametest/world/data/vector_regnum_persistent_effects.dat` after
each phase. The read phase restores the saved clock from `level.dat`,
because GameTestServer resets game time on every launch, and logs
`EFFECT_CLOCK`. It then checks the files before login, returns the owner
or a visitor to the saved site and follows the contract to its end.

Expect `All 1 required tests passed` in each phase and the markers `EFFECT_WRITTEN`,
`EFFECT_RESTORED` and `EFFECT_ENDED` with matching IDs.
`EFFECT_RESTART_OK` closes a successful run. For `unpaid` the runner
also requires exactly one `PERSISTENT_EFFECT_COLLAPSE` for that effect
with `delivery=offline_world_trace`. The other scenarios require none.

Two crash scenarios reuse the unpaid record. `crash_collapsed` saves the
whole server once the record is COLLAPSED, then halts the JVM with
`Runtime.halt(86)` before emission. `crash_emitted` saves at COLLAPSED,
waits for the in-memory emission and halts before it reaches disk. The
runner requires a failed write phase with `exit value 86`, `EFFECT_CRASH`
and a COLLAPSED file. The read phase must emit exactly once. For
`crash_emitted` the write log holds the first emission and both share one
seed. A halted server leaves the GameTest chunk forced, so the read site
can already be loaded and the record may finish before the test starts;
look for `EFFECT_CRASH_RECOVERY`.
Logs are in the printed `build/effect-restart.*` directory. Never point
this runner at a player world.

## Relay restart

After a guarded sync and build, run `scripts/hermes-device-restart.sh`
on Hermes with other GameTest runs stopped. Two JVMs run
`DeviceRestartGameTests` in the isolated
`vector_regnum_device_restart_trial` namespace. The write phase
programs a relay, pays one pulse, logs the owner out and checks two
dropped offline pulses from a relay with no linked source. It prints one `DEVICE_RECEIPT=` line, which the
runner passes to the read phase as `VR_DEVICE_RECEIPT`. The read phase
restores the saved clock, compares the reloaded relay with the receipt,
checks an offline pulse and then one paid pulse after the owner returns.
A second owner replaces one relay before shutdown and the original
relay after restart. The runner requires `write_replaced`,
`pre_replacement_settled`, `post_relay_replaced`,
`post_replacement_settled` and `replacement_verified`.
Expect one required test per JVM, every `DEVICE_STEP` stage,
`DEVICE_WRITTEN`, `DEVICE_RESTORED` and `DEVICE_RESTART_OK`. The runner
also copies the thermal save after each phase into the printed
`build/device-restart.*` directory.

## Tablet restart

After a guarded sync and build, run `scripts/hermes-tablet-restart.sh`
on Hermes with other GameTest runs stopped. Two JVMs run
`TabletRestartGameTests` in the isolated
`vector_regnum_tablet_restart_trial` namespace. The write phase places
and activates a tablet, logs the owner out and prints one
`TABLET_RECEIPT=` line for the read phase. The read phase restores the
saved clock, compares the reloaded artifact, lets a funded visitor use
it once and then the returning owner once. A second site receives its
replacement before shutdown. After restart a third character uses that
replacement, then replaces the primary tablet and activates the new one.
Each newcomer waits until the tablet has stayed loaded for 20 checks,
because a chunk can reload just after another player leaves.
Both new carvings must deliver the smaller heat pulse and charge the
activator once while the original owner stays offline. The test removes
blocks through the server API because survival mining cannot break them.
Require `write_replaced` and `replacement_verified` in the phase logs.
Expect one required test per
JVM, every `TABLET_STEP` stage, `TABLET_WRITTEN`, `TABLET_RESTORED` and
`TABLET_RESTART_OK`. Logs are in the printed `build/tablet-restart.*`
directory.

## Companion trial

After a guarded sync and build, copy a real `regnum-progression` JAR to Hermes
and run `scripts/hermes-companion-trial.sh /path/to/regnum-progression-0.1.0.jar`
there. It loads that JAR beside this build in a new game directory and world
under `build/companion-trial.*`, so the ordinary GameTest world never holds the
companion's items or player data. One survival Mage casts a paid spell, earns
its XP, prepares the spell and pays the smaller cost on the next cast. Expect
one required test, `COMPANION_PROGRESSION_OK` and `COMPANION_TRIAL_OK`. A plain
GameTest run never registers this test.

## Carrier restart

After a guarded sync and build, run `scripts/hermes-carrier-restart.sh` on
Hermes with the ordinary GameTest server stopped. Two successive GameTest
JVMs use only `vector_regnum_carrier_linked_trial`. The first writes a
unique test record after the real contact sequence. The next receives the
provision from the first log, reloads the file and verifies suspension.
Expect one required test per process, `CARRIER_SUSPENDED` at revision 3
with 4,608 quanta, and a passing checksum. Logs are in the printed
`build/carrier-restart.*` directory. The file stays in the ignored
GameTest world for inspection. This never opens a player world.

## September alpha world upgrade

Run `scripts/hermes-alpha-upgrade.sh` from the main checkout after a guarded
sync and build. Leave both development units stopped before starting. The
script checks the September target-pack JARs and save against known hashes.
It requires the original Hermes pack directories, including the launcher.
Restaging the pack could replace the historical save.

The two sides take about 16 GB together, and Hermes also runs live services.
The script refuses to start with less than 19 GB available, caps both units
without swap, and stops both if less than 3 GB is left while they load. On
December 23 an uncapped run made earlyoom kill other services. Do not run it
while a game server is up.

The script copies the server, client and launcher under a unique ignored
`run/alpha-upgrade.*` directory on Hermes. Allow about 2 GB per run. On a
headless Debian JDK it downloads the matching desktop JRE package and
extracts its libraries into a private copy for ModernUI. System Java stays
unchanged. Only the copies receive the candidate JAR. The client connects
on loopback port 25575 without the showcase. Leave the player idle during
both connections so a manual change cannot mask a migration problem.

After each shutdown the runner snapshots the Dev player and Vector-Regnum
world data. To repeat just the comparison on Hermes, run
`python3 scripts/check-alpha-upgrade.py run/alpha-upgrade.<suffix>` with
the printed trial path. The checker compares decoded inventory, UUID, all
original Vector-Regnum player attachments, claims and persistent effects
against the same baseline twice. It compares NBT types and exact numeric
bytes, ignores compound key order and reports additional top-level fields
without failing the upgrade.
The test does not compare every chunk or exercise casting.

For visual inspection, set `VR_TEST_PROFILE=alpha-upgrade` and
`VR_UPGRADE_TRIAL=alpha-upgrade.<suffix>` when running `scripts/hermes-ui.py`
on Hermes. The September profile uses Q for inventory and E for drop. Verify these
bindings in the copied client options before using either. The helper
checks the exact client and server working directories,
launch commands and focused window. Dismiss any pack update prompt without
following its external links. Each connection lasts 30 seconds after login.

## Hermes-side diff check

The guarded Hermes mirror intentionally has no `.git`. Validate the exact
candidate through a temporary public-clone overlay on Hermes:

```bash
scripts/hermes-diff-check.sh
```

The script refuses non-Hermes hosts, excludes generated runtime/build/evidence
directories, applies intent-to-add for new source files, runs
`git diff --check`, rejects remaining untracked files, and removes its
temporary clone. It never syncs the clone back into the guarded mirror.

The first real sync may create the destination only when it is absent or empty.
It writes `.vector-regnum-hermes-worktree`; every later rsync deletion requires
the expected remote identity, a validated path, and an exact marker match.

The launch controller copies `dev/hermes/eula.txt` and `server.properties` into
the excluded remote `run/server/` directory, resets only generated/world state
while preserving the three player-owned directories documented above, starts `runServer` as
`vector-regnum-dev-server.service`, waits until its isolated port **25575** is
listening, and only then starts the client. The client is already configured to
quick-play `127.0.0.1:25575` and runs as `vector-regnum-dev-client.service`.
Both transient user units survive the SSH command ending.

The controller never addresses port 25565 or any tmux session. It refuses to
start if another process owns 25575, and refuses to stop either unit unless its
command is this worktree's Gradle wrapper plus the expected `runServer` or
`runClient` task.

Useful client commands:

```bash
scripts/hermes-client.sh start
scripts/hermes-client.sh restart
scripts/hermes-client.sh status
scripts/hermes-client.sh logs
scripts/hermes-client.sh logs-follow
scripts/hermes-client.sh stop
```

## Visual evidence

After the element palette fades, `MOTION_PREVIEW_READY` marks four seconds of
opposing cyan impulses and a gold conversion trail below. Check for narrowing
tips and a longer trail on the lighter side. This preview uses a temporary
pair of bodies and a fixed thermal impulse. Search for `force` in the editor.
Then `THERMAL_DIAL_READY` shows two amethyst
readings, 128 and 640, with a six-ray frost effect below. Inspect the two
needle angles, the colored arcs and the ice rays. Then `THERMAL_CONTACT_READY` marks a three-second
preview of the four arcs around a converted item. This draws the effect on
temporary coordinates. The GameTests check the actual item changes.
Next watch for `THERMAL_PREVIEW_READY`. The
development showcase draws a junction for three seconds. Follow the pulse
into the junction and out along the two branches. The stronger branch should
be thicker and bow higher. At `THERMAL_PATH_READY`, watch for three arcs
in a row. Each successive arc should carry a weaker pulse. The junction uses
fixed values and the path uses temporary copper cells. Neither alters the world.
The relay GameTest checks the underlying energy split.

Four seconds after THERMAL_PATH_READY, OPTICS_PREVIEW_READY starts seven
seconds of glass refraction and mirror reflection. FIELD_SIGHT_PREVIEW_READY
then marks seven seconds of two opposing fields. Capture a 23-second client
window clip at THERMAL_PREVIEW_READY to include the junction and the chain.
Check the heat direction markers and the two distinct beam paths,
then the contours, moving direction cues and interference pattern. The probe
uses synthetic display samples and never grants practice or changes a cast.
To check the grimoire, open it at 854 × 480 with automatic GUI scale (427 × 240)
and again with `guiScale:1`. Type `link` and press Enter, leave its value out,
and look for the red mark with its slip. Hover the ribbons, zoom with the wheel
and resize the page to 16 rings of 64. Restore `guiScale:0` afterwards.

After `hermes-client.sh start` or `restart` reports that port 25575 is ready,
the NeoForge client opens and quick-plays the dedicated Vector-Regnum server. The
two exact development units must remain running while the scene is inspected.

On the very first Minecraft launch for this worktree, the game may stop at its
accessibility welcome screen before honoring quick-play. Select **Continue**
once through Hermes's desktop; the choice persists in the excluded
`run/client/` state. Explicit IPv4 avoids NixOS resolving `localhost` to `::1`
while the guarded server listens only on IPv4 loopback. A later portal screenshot can leave Minecraft's game menu
open because the portal temporarily takes focus. Return to the game before the
next capture if that happens.

On Hermes with labwc, the screenshot script uses `grim` and the live
Wayland socket. Window mode requires one Minecraft NeoForge window owned
by the development client unit. Keep it visible and unobscured because
the capture crops the compositor output at the Xwayland frame coordinates.
On GNOME, focus the game before using the portal. For long Master Book
entries, the guarded `scripts/hermes-ui.py key` command also accepts
`Page_Down`, `Page_Up`, `Home` and `End`.

Capture the game window with

```bash
scripts/hermes-screenshot.sh window
```

For context around the game, capture the full desktop:

```bash
scripts/hermes-screenshot.sh desktop
```

For temporal inspection, focus Minecraft and record the shortest useful clip:

```bash
scripts/hermes-record-video.sh 12
```

The recorder accepts 3–30 seconds, requires exactly one matching Minecraft
client window belonging to the development client unit, and records only
that window by Xwayland ID. When available, wmctrl brings that window forward.
Without wmctrl the client must already have focus. A different active window
aborts capture rather than falling back to a desktop image. It returns both the untouched WebM source and a review-ready MP4
to the ignored evidence directory. Inspect duration, resolution, frame rate, a
timestamped contact sheet, and the full-resolution frames around every flagged
event; model-generated timestamps are leads rather than conclusions.

Screenshots are copied to the repository's ignored `visual-evidence/` directory
and the evidence directory is excluded from the source sync. A successful
capture only confirms that an image was saved. Open and
inspect that image before describing the feature as visually verified.

The remote worktree guard is the exact marker
`.vector-regnum-hermes-worktree`, containing
`vector-regnum-hermes-worktree-v1`. The screenshot command also requires that
marker before creating or copying evidence.

## Safe configuration overrides

The scripts accept these environment variables, but validate them before use:

- `VR_HERMES_HOST`: must be an `ian-kengott@IPv4` destination and the connected
  machine must report the expected hostname.
- `VR_HERMES_EXPECTED_HOSTNAME`: letters, digits, dots, and hyphens only.
- `VR_REMOTE_DIR`: exactly one named child under
  `/home/ian-kengott/projects/`; deletion still requires the ownership marker.
- `VR_SSH_TIMEOUT`: integer from 1 through 60 seconds.

Preview a later sync with `scripts/hermes-sync.sh --dry-run`. Dry-run mode never
creates a marker or backup, so the destination must already be initialized.
Real syncs print a unique Hermes `.audit/sync-*` directory. Rsync keeps
the previous contents of files it replaces or deletes there, at their old
relative paths. The backup is outside the sync and overlay checks. Inspect
a displaced file before copying it back into the canonical checkout.
There is no automatic pruning.

## Priority 29 release workflow

`verify-priority29.sh` and `package-release.py` run on Hermes, or on NixOS inside the
limited job of `local-test.sh`. To package on NixOS, freeze a copy of the checkout
first and run its own scripts, so that later edits stay out of the release:

```bash
scripts/local-test.sh gradle build
scripts/local-test.sh run scripts/verify-priority29.sh
scripts/local-test.sh run python3 scripts/package-release.py
scripts/local-test.sh run python3 scripts/package-release.py --check
```

The files are then in `~/.cache/vector-regnum-local-test/build/releases/<version>/`.

The September 27 UTC closeout passed on Hermes. Its current release files are
copied to the Main-PC checkout's `build/releases/0.1.0-alpha.1/`; provenance,
visual sampling and compatibility limits are in
`docs/PRIORITY_29_VALIDATION.md`. Priority 30 owns the public progression video.
The steps below are the repeatable workflow for a later candidate, not open
work for the completed priority-29 artifact.

Priority 29 packaged `0.1.0-alpha.1`. `mod_version` in `gradle.properties` now
names `0.1.0-alpha.8`, and every script reads it from there. Run the full guarded sync/build and
production GameTest ladder above first. Then, on Hermes with Java 21:

```bash
scripts/verify-priority29.sh
scripts/hermes-diff-check.sh
python3 scripts/package-release.py
python3 scripts/package-release.py --check
```

The focused verifier checks English/Spanish key and format parity, translated
manual identity/unlock parity, Field Manual v25 and its delivery counter,
advancement text, focused JUnit tests and resource/script syntax. Packaging
inspects the actual production JAR metadata, resource bytes, Java sources,
license and absence of bundled third-party runtimes. It writes binary and
sources JARs, a complete buildable source ZIP, documentation ZIP,
`release-manifest.json` and `SHA256SUMS` under `build/releases/<version>/`. A changed source file or mismatched packaged
resource makes the subsequent check fail. Gradle archive entries and the
release ZIPs use stable ordering and timestamps.

Complete the ordinary Veil client, built-in fallback, actual process restart
and production target-pack gates. The same guarded pack scripts are reused;
check the new `VISUAL_CHECKPOINT_READY milestone=priority_29` as well as the
existing priority-28 marker. Compare the installed candidate hash with the
packaged binary. Inspect original block/item art, the survival chapter and
advancement tree, the Spanish Field Manual, and an authored spell/editor
interaction directly. The packaged artifact and the running candidate must
match before screenshots are described as release evidence.

For bounded input during direct inspection, run `python3 scripts/hermes-ui.py`
on Hermes with `key`, `text`, `click`, `hover X Y`, `wheel X Y NOTCHES`,
`drag X Y TO_X TO_Y`, or `move DX DY`. Keys include the arrows, `Delete`,
`Ctrl+z`, `Ctrl+f`, `Shift+Return` and `Shift+Tab`. Relative movement is
limited to 400 pixels per axis; disable raw mouse input in the isolated client
options for synthetic mouse inspection and restore the options afterward.
It refuses other hosts, verifies the
mirror and owned units, requires one multiplayer Minecraft window and bounds
click coordinates to that window. `text` types up to 256 plain command/search
characters; it does not submit Return.
Use `text --clear` to select and replace the current input, including a stray
opening chat-key character. Typing includes a 120 ms key-release interval for
loaded clients. Confirm command execution in the client log before recording.
Under the pack profile, export
`VR_TEST_PROFILE=priority28-pack VR_TEST_WORLD_MODE=preserve` as for other
controls. This helper does not start a game or replace direct inspection.

Record actual outcomes in `docs/PRIORITY_29_VALIDATION.md`, regenerate the
package after documentation changes, verify checksums again, and copy only
the final artifacts for review/distribution. Preserve raw recordings under
ignored `visual-evidence/`; curate only directly inspected in-game images
with accurate captions for the Regnum Hub. Stop both development units and
confirm loopback port 25575 is free. No Main-PC launch or visual inspection is
needed for this workflow.

## Priority 30 showcase closeout

`check-handoff-docs.sh` requires priority 30 checked and `AGENTS.md` to keep
priority 30a on hold. Media rendering and manifest bounds are documented in
`docs/SHOWCASE_MEDIA_FORMAT.md`; inspected/public evidence is recorded in
`docs/PRIORITY_30_VALIDATION.md`.
