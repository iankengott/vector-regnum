# Development launch workflows

These scripts build and launch the active NeoForge 1.21.1 repository. The
deprecated Fabric alpha remains reproducible in the separate
`vector-regnum-fabric-legacy` checkout at `c7371ca`.

## Main PC storage

On `nixos`, keep large Vector-Regnum files on the second NVMe under
`/mnt/storage/Vector-Regnum/`. Check `mountpoint /mnt/storage` before recording
or restoring files. The local `README.md` and `moved.tsv` there give the exact
paths. Back up the targets as well as the links.

- Use `out/arena/` for arena edits and `visual-evidence/` for captures as usual.
  They link to the second drive. Git and Hermes sync exclude the evidence
  path whether it is a directory or a link.
- Put new working footage in `/mnt/storage/Vector-Regnum/footage/<take>/`.
  Old paths under `/tmp` can disappear on reboot. Use the secondary path
  when saving an edit or linking to a shot.
- Keep the test runner and packaged client workspace roots and ownership
  markers in place. They must be real directories. Check the local inventory
  before clearing caches. The film source clone has its own Git history.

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

The hidden [scene clients](#local-tests-on-nixos) cover most visual checks. Ask
Ian before opening the game on the real NixOS desktop. For a human-driven gate,
`scripts/priority20-local-visual-wizard.sh` and
`scripts/priority21-local-visual-wizard.sh` (a wrapper around it) preflight the
isolated launcher, give a checklist and write an ignored attestation under
`visual-evidence/` after the human closes Minecraft. They never drive the game.

## Focused verifiers

`scripts/verify-priority<N>.sh` checks one milestone: static rules, resources and
its focused JUnit tests. They need `rg`, `jq` and Java 21. Run them on Hermes
after a guarded sync. They do not replace the full test run.

| N | Covers |
| --- | --- |
| 20a | Veil dependency boundary, classloading and particle policy |
| 21 | elements, affinity matrix and tuning. It still expects player schema 3 and fails on schema 4 |
| 22 | casting methods, reagents and escrow |
| 23 | persistent effects and upkeep. It still expects 7 GameTest methods and fails with more |
| 24 | shared-memory control operations |
| 25 | cooperative rituals |
| 26 | security policy and accessibility |
| 27 | integration API |
| 28 | balance, abuse limits and pack gates (below) |
| 29 | translations, manual version and release files (below) |

`scripts/generate-priority21-presentation-assets.sh` regenerates the Quasar
element files; a second run must change nothing.
`scripts/check-handoff-docs.sh` looks for stale claims in the handoff documents
and starts no Java.

`scripts/priority20a-compat-matrix.sh stage|check|run` tries the Create, Sodium,
Iris and shader combination. It reads the Main-PC Prism instance
`/home/iank/.local/share/PrismLauncher/instances/1.21.1` and never changes it.
Ask Ian before running it, because it opens a game window.

## Local tests on NixOS

Ian allowed tests on NixOS on December 23, 2026. Hermes works too, see
[below](#hermes-development-workflow).
`scripts/local-test.sh` copies the working tree to `~/.cache/vector-regnum-local-test`
and runs there, so the checkout's `build/` and `run/` stay untouched.
`prepare` only copies, and `run <command>` runs a command in the copy without copying again.

| Command | What it does | Time | Peak memory |
| --- | --- | ---: | ---: |
| `check` | Java tests and GameTests side by side, each in its own copy | 1.5 min | 6 GB |
| `restarts [jar]` | all ten restart checks in four copies, and the companion trial with a `regnum-progression` JAR | 4 min | 6.5 GB |
| `scene <dir>` | plays `steps.txt` in one to four hidden clients and a server and saves pictures | 1.5 min, 5 min with four | 4 GB, 11 GB with four |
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
  shows on the desktop. It cannot judge frame rate, shaders or audio. `VR_SCENE_GPU=1` draws on the
  graphics card instead, in a second hidden KWin, and then frame times count. `VR_SCENE_CARD` picks
  another card, as `DRI_PRIME` does. If a picture is the same as the one before, it says so. The step `held <label>` prints the memory left after a full collection. The steps are
  listed in `scripts/local-scene.py`; `dev/scenes/sealed-walls` is an example. A first
  step of `size 1920 1080` makes the pictures that large.
  A step of `players <2 to 4>` at the top (after `size`) adds clients on their own displays: Mate, Kin
  and Sage. `mate <step>` sends a step to Mate, and `mate shot x` saves Mate's view. All
  players are operators. Set `VR_LOCAL_MEMORY_GB=12` for more than one player.
  `answer <text>` checks what the server said to the last command. `keep` and `same` compare an answer
  before and after something. `leave <who>` ends a client at once, as a lost connection would, and `rejoin <who>` starts it again.
  `option lang:es_es` at the top sets a game option, and `type <text>` types into an open screen, as `phase08-spanish` does.
  `phase08-four-players` has four casters strike each other and one lose connection in the middle of a cast.
  `phase08-two-players` turns a real player's view with Force Attention, with camera movement on and off, and
  takes a barrier through a disconnect.
  `server <command>` types into the server console and fails if nothing answers. Use it
  instead of `chat /...` with two players, because typed keys can land in the other window.
  Set `VR_SCENE_VEIL=0` to film the same scene without Veil.
  `priority34-casting-types` films the four ways to cast from both sides at a fifth of the speed, and the choice.
  `priority34-fingers` looks at the fingers and both rings close up, on slim and wide arms.
  `VR_SCENE_EXTRAS=<dir>` films with other client mods and resource packs, copied from `mods/*.jar` and
  `resourcepacks/*.zip` in that directory. Lines in its `options.txt` are added to the game options. The Fingers pack needs Entity Model Features and Entity Texture Features.
  Keep such files out of git.
  `phase08-casting-gear` shows the ring, linked rings, gloves and orb in slots, frames, hands and worn, on both arm widths
  and a body of double size.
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

The server load test stays out of the ordinary GameTest run. It takes minutes:

```bash
scripts/local-test.sh gradle -Pvector_regnum_load_test=true runGameTestServer
```

Each load is measured for 600 ticks. Add `-Pvector_regnum_load_ticks=12000` and `VR_LOCAL_SECONDS=3600` for ten
minutes of game time each. Read the `SUSTAINED_LOAD` lines. `held` is the memory in use after a full collection,
before and after the load. `dev/scenes/phase08-client-load` is the matching
client scene; NixOS draws in software, so it cannot judge frame time there. Limits
for both are in [Phase 08 readiness](../ROADMAP.md#phase-08-readiness-2026-12-24).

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
The second server must report `persistence_claim=restored`.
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
units after capture and verify no listener remains on 25575. Review the rendered
visuals, not just log markers. These synthetic cues are deliberately visible
without earning Field Sight.

## Production NeoForge GameTests

The ordinary Gradle `test` task runs JUnit and contract tests. The production
NeoForge GameTests must additionally run inside the real isolated GameTest
server on Hermes when their integration surface changes:

```bash
ssh ian-kengott@100.88.229.63 \
  'cd /home/ian-kengott/projects/vector-regnum && env JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin ./gradlew --no-daemon runGameTestServer'
```

The runner exits after the matrix completes. `scripts/hermes-test.sh gametests`
does the same under a memory limit. Current counts are in the
[latest build record](../ROADMAP.md#latest-build). The parity test compares
`data/vector_regnum/registration_parity.json` with the running registry, payload,
attachment, creative-tab and command state; update that file when an intended
registration changes. A real process stop and start is checked by the restart
scripts below.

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

## Today's Regnum pack

`scripts/pack-trial.py` starts a staged copy of the pack's server on NixOS three times: without
Vector-Regnum, with it, and again on the same world. The server gets a network of its own with only
loopback. The script prints the problems that appear only with the mod.

```bash
VR_LOCAL_MEMORY_GB=12 VR_LOCAL_SECONDS=2400 scripts/local-test.sh run python3 "$PWD/scripts/pack-trial.py" CANDIDATE.jar
```

`scripts/hermes-pack-client.sh send` copies that staged pack to `run/pack-client-trial` on Hermes, and
`scripts/hermes-pack-client.sh run CANDIDATE.jar` joins it with the pack's full client, casts, restarts and joins
again. It needs 19 GB of free memory. Pictures and logs come back to `visual-evidence/hermes-pack-client/`.
Neither script changes the September pack in `run/priority28-pack-*`.

`scripts/local-packaged.py` does the same on NixOS, with production servers and clients on the hidden
screen, and also checks upgrades. `pack CANDIDATE.jar` joins the pack, casts, restarts and joins again
with shaders. The server there runs without WorldEdit, whose block tables take 4 GB. `chain CANDIDATE.jar [alphas]` makes a world with each packaged alpha, opens it in the
candidate, and takes the last one back and forward again.

```bash
VR_SCENE_GPU=1 VR_LOCAL_MEMORY_GB=12 VR_LOCAL_SECONDS=5400 scripts/local-test.sh run python3 "$PWD/scripts/local-packaged.py" chain CANDIDATE.jar
```

The same script films the listing media from a packaged JAR:

```sh
VR_SCENE_GPU=1 VR_LOCAL_MEMORY_GB=12 VR_LOCAL_SECONDS=5400 scripts/local-test.sh run python3 "$PWD/scripts/local-packaged.py" film CANDIDATE.jar "$PWD/dev/films/duel" [shots]
python3 scripts/cut-film.py SHOTS dev/films/trailer.txt OUT.mp4
```

A reel is a folder in `dev/films/`: `duel`, `ruin`, `storm`, `workshop`, `grand` (three huge pages), and `eyes` and
`eyes_ruin`, which show what the caster sees. `lag` is a check, not media: it stalls the server while spells are in
view, and the picture must not turn white. `scripts/lib/film.py` describes the steps.
`python3 dev/films/make_spells.py` writes the functions that author the huge pages with player commands.
`arena` is one story with five actors. `dev/films/arena/make_shots.py` writes its shots from what each camera looks at.
Its cut list is `dev/films/arena.txt`. Five games need more memory than one computer can spare, so
`scripts/film-company.sh CANDIDATE.jar dev/films/arena "ACTORS" [shots]` films on NixOS while the named actors play from
Hermes through a loopback tunnel. Film the shots that `key`, `use` or `room` those actors without it first.
`VR_FILM_EYE_HEAP`, `VR_FILM_ACTOR_HEAP` and `VR_FILM_SERVER_HEAP` set the Java heaps.
Raise the mana of the actors once in each film world with the step `room`. `split` prepares a ritual that everyone
pays together, and `<actor>@<place>` moves somebody at another place than the camera's.
The camera is a hidden 1920 by 1080 client without HUD, with the Evo Era shader setup, and the actors are more clients.
It records at 60 pictures a second with the sound of the game. Clips and pictures go to
`~/.cache/vector-regnum-packaged/film/shots/`. A film run needs 4 to 9 GB. Actors that the
chosen shots do not name stay away, so film shots with fewer actors on their own. A busy computer shows as late pictures.
`cut-film.py` joins clips with captions and music that it makes itself, which `--no-pad` leaves out.
`score-film.py CUES OUT.wav` writes orchestral music to the cue times of a file such as `dev/films/arena-cues.txt`, with
the soundfont in `SOUNDFONT`, and `cut-film.py --score OUT.wav` lays it under the whole film. It runs on Hermes too.

Rehearse a reel on Hermes first. The pictures are small and slow and have no shaders, but commands, spells, places and
times are the same. Sync `dev/films/` and put the candidate at `build/film-candidate.jar` before. The clips come to
`run/film/shots/`, and reels with `eyes` show the chat there:

```sh
VR_HERMES_MEMORY_GB=12 VR_HERMES_HEADROOM_GB=4 VR_HERMES_SECONDS=1500 scripts/hermes-test.sh run python3 scripts/hermes-film.py build/film-candidate.jar dev/films/grand [shots]
```

The staged pack is in `~/.cache/vector-regnum-pack-trial`: `source` is a copy of the JARs and settings of
the pack's instance, and `server` is what `regnum-pack.py build` makes of it plus an installed NeoForge server.
Stage it again when the pack changes.

## Every alpha to a new build

`scripts/hermes-alpha-chain.sh CANDIDATE.jar [alpha numbers or beta.1]` makes a world with each packaged alpha, beta 1 and a real client,
opens it in the candidate and prints both sides' player data as `ANSWER` lines. At the end it opens the last
world in the version that made it again, and then in the candidate. It uses the launcher that `hermes-pack-client.sh` set up,
so run that first. It needs 10 GB of free memory and the packaged JARs under
`build/releases/`. Everything is in `run/alpha-chain` on Hermes, and logs come back to `visual-evidence/hermes-alpha-chain/`.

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
without failing the upgrade. Three changes since September are expected and checked exactly: the player data
schema goes from 3 to 4, capacity triples once, and mana falls by 20 to 60 seconds of the glow of held mana.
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

`mod_version` in `gradle.properties` is `0.1.0-beta.2`, and every script reads it
from there. Run the full guarded sync/build and production GameTest ladder first.
Then, on Hermes with Java 21:

```bash
scripts/verify-priority29.sh
scripts/hermes-diff-check.sh
python3 scripts/package-release.py
python3 scripts/package-release.py --check
```

The focused verifier checks English/Spanish key and format parity, translated
manual identity/unlock parity, Field Manual v28 and its delivery counter,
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

Record actual outcomes in `ROADMAP.md`, regenerate the
package after documentation changes, verify checksums again, and copy only
the final artifacts for review/distribution. Preserve raw recordings under
ignored `visual-evidence/`; curate only directly inspected in-game images
with accurate captions for the Regnum Hub. Stop both development units and
confirm loopback port 25575 is free. No Main-PC launch or visual inspection is
needed for this workflow.

## Showcase media

Media rendering and manifest bounds are documented in
[the showcase format](../docs/SHOWCASE_MEDIA_FORMAT.md), and
`scripts/build-showcase-media.py` builds it. Inspected evidence is recorded in
[the validation record](../docs/PRIORITY_30_VALIDATION.md).
