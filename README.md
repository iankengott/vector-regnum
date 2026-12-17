# Vector-Regnum

> **Platform status (2026-09-27):** this is the active Vector-Regnum NeoForge
> 1.21.1 repository. The Fabric implementation is deprecated and frozen in its
> own archived repository. Priorities 20a–28 have coherent end-to-end alpha
> passes. Priority 29 packages the first release-ready NeoForge alpha, with
> Hermes automated, restart, target-pack and direct visual gates. Priority 30 publishes the inspected showcase.
> Priority 30a (Modrinth publication) is the first unfinished item.
> Release artifacts and verification limits are recorded in
> [the priority-29 handoff](docs/PRIORITY_29_HANDOFF.md).
> The frozen Fabric repository and all companion projects are listed in
> [docs/REPOSITORY_MAP.md](docs/REPOSITORY_MAP.md).

*The Realm of Direction* is a programming-magic mod. Players arrange sigils on
geometric circles, read clockwise around
the outer ring and then inward. Valid circles become server-authoritative world
effects; invalid programs fault at an exact physical sigil and may collapse into
Wild Magic.

The packaged 0.1.0-alpha.1 playable alpha predates this development tree.
See the [development checkpoint](ROADMAP.md#development-checkpoint-for-priorities-3135-2026-12-16)
for changes and verification limits. The packaged alpha
implements the first coherent working pass of priorities 1–28: typed/ticked
execution, authoring and diagnostics,
safety-bounded control flow, perception, physics, cost accounting, three spell
media, six quoted casting methods, bounded reagents and escrow, durable upkeep
and effect conclusions, finite crystal progression, Ponders, the visual Field Manual, the
server-backed circle editor, natural crystal progression, GameTests,
multiplayer/security policy, programmable automation, and compiler-driven
client presentation, plus bounded shared variables, iterators, collision,
watchers/signals/output, deterministic logical branches, explicitly approved
split/replicate cooperative rituals with durable exact escrow, and a bounded
optional v1 API for the six separate SMP integration domains.
Priority 28 adds server-owned casting configuration, reproducible balance and
work reports, observed compile timings, stricter ingress and entity-query
bounds, scripted survival/multiplayer coverage, true process-restart proof,
and an isolated production target-pack gate.

## Item and block art

The [local 3D art pass](docs/ITEM_BLOCK_ART.md) covers each registered item and
each corresponding player-placeable block. It is separate from procedural spell
effects and from the published alpha. The linked ledger lists the coverage and
the actual in-game views checked on Hermes.

## NeoForge baseline

Roadmap priority 20 is complete. Its implementation, automated coverage,
Hermes gates, and human-controlled Main-PC desktop-launch visual gate all
passed. The final local run joined the explicit IPv4 endpoint, rendered
Vector-Regnum content and items in-world, closed normally, and left the
development unit inactive and port free. The repeatable visual workflow is
`scripts/priority20-local-visual-wizard.sh`; the execution record lives in
`docs/NEOFORGE_PORT_PLAN.md`.

| | |
|---|---|
| Build | NeoForge 21.1.248, ModDevGradle 2.0.141, Mojang official mappings |
| Loader surface | NeoForge `@Mod`, deferred registries, attachments, SavedData, payloads, events, custom-feature worldgen, client subscribers |
| Automated suite | 513 JUnit tests and 240 production NeoForge GameTests |
| Live parity | Registries, payload directions, attachments, creative tab, command root, and integration API metadata checked against a manifest |
| Launch workflow | Guarded NixOS launcher and guarded Hermes server/client mirror on loopback port 25575 |

The production matrix queries the running game rather than inferring loader
health from compilation. A deliberate broken registry ID was confirmed to fail
the parity GameTest before the source was restored.

## Optional Veil renderer

The priority-20a implementation pins Veil 4.4.1 as an optional client-only
dependency. One reflectively loaded adapter maps the bounded presentation
program and compact authoritative world traces into 59 Quasar emitter
motifs (element motes, torus rings, cylinder beams, bursts, sparks, smoke, and
light), at most 8 deferred lights, at most 16 emitters, and optional bloom.
Every mapped visual geometry family receives a capped Quasar motif. The
built-in renderer remains the only renderer on the default runtime and
dedicated server, and the mandatory Veil-absent/failure fallback.

With Veil active it owns every Vector-Regnum particle-based animation; the sole
vanilla-particle allowlist entry is the enchanting-table truth cue
(`VanillaParticleAllowlist`), enforced at the single guarded emission choke
point in `ClientPresentationRuntime`. Servers no longer spawn vanilla
particles at all: `SpellVisualManager`, `NeoForgeVmService`, and
`SemanticSpellExecutor` emit compact `presentation_trace`/`circle_preview`
payloads through the budgeted `ServerTraces` choke point, and each receiving
client renders them through its own backend. A source-scan test
(`ParticleAllowlistSourceScanTest`) proves every emission flows through the
guarded choke point, a vocabulary test proves every requestable Quasar motif
exists, and payload/factory tests cover the wire bounds.

`scripts/verify-priority20a.sh` proves the dependency boundary and focused
policy tests. The exact target-pack matrix passed with Create 6.0.10, Sodium
0.8.13-beta.2, Iris 1.8.14-beta.1, and Bliss 2.1.2. The inspected matrix image
`visual-evidence/main-pc-priority20a-create-matrix-safe.png` shows the staged
Create mechanical press and cogwheel beside the spell scene.
Iris compatibility mode keeps Quasar but disables Veil deferred lights and
bloom, avoiding invalid instanced draws.

For the completed priority, the full automated ladder passed (212 JUnit tests,
18 GameTests, JSON/script checks), guarded Hermes clients booted with Veil
present (all 19 motifs loaded, checkpoint staged, live trace capture in
`visual-evidence/hermes-window-20260821T141107Z.png`) and absent (built-in
backend, checkpoint staged), and both Hermes dev units were stopped with port
25575 free. Ian then passed the human-controlled Main-PC desktop attestation on
the final artifact through `scripts/priority20-local-visual-wizard.sh`.
Authored and library casts, F3+T reload, minimal LOD, reduced motion,
photosensitive mode, and mandatory truth cues passed under Veil. Minecraft
closed normally, the owned unit unloaded, and port 25575 was free.

## Magic design

[Emergent magic](docs/EMERGENT_MAGIC.md) records the approved 16 December 2026
design. Players discover shared physical laws and invent circles they can teach
to others. The packaged alpha still uses research unlocks. In the working tree a
new player receives a short note and starter tome. Use `/vectorregnum guide`
to request Field Manual v16. No research purchase or flag is required. All 20
library designs can be authored and edited; knowing a name alone does not
supply a survival cast. Older save flags are inert.

### Current development build

Start with [the light experiment](docs/EMERGENT_MAGIC.md#light-and-materials):
aim at a clear corridor and cast `VM_BEAM 40 → EXECUTE`. Compare glass,
colored glass, water and a mirror. A paid circle creates a temporary light
only if the endpoint is permitted, free and still has energy.

For [field experiments](docs/EMERGENT_MAGIC.md#field-trials), add one
`VM_FIELD_RADIUS` after `VM_ANCHOR` and before a final `VM_THRUST` or
`VM_GRAVITY`. The sphere changes how far the influence reaches; it never
selects extra bodies. To compare the same radius at different strengths,
add `VM_FIELD_PROFILE 2` after the radius for quadratic falloff, or 3 for
a uniform field. Opposing paid forces on the same body can cancel.
Use a Thaumometer before learning innate sight. After eight successful paid
personal casts, toggle it with **J** (remappable).

Try the [Mana Meter](docs/EMERGENT_MAGIC.md#observation-tools) on the
same reservoir before and after a draw. A second reading within 1,200 ticks
shows the net change; a positive interval also gives its average rate.
Using the meter in air tracks your own balance separately.

[Craft Mana Goggles](docs/AMBIENT_MANA_GOGGLES.md) to inspect ambient density
and direction. Wear them in the head slot, then use **G** to switch on or
**Shift+G** to change scale. In the verified fixed-camera demonstration,
changing one visibly charged node changed the Fine reading but not Coarse.
This is separate from the learned **J** view of paid force fields. The
goggles do not grant armor, night vision, or mana.

The [paid mana current trial](docs/MANA_THERMAL_CURRENT_TRIAL.md) opts one
bare thermal route into current dependent conversion loss. The guarded live
comparison paid the same amount for both directions and delivered 113 versus
110 heat. Real storage funded a separate zero-reserve survival cast. This
does not verify natural audio or settle survival balance.

For [teaching and recording](docs/EMERGENT_MAGIC.md#sharing-an-experiment),
place a design in a Book and Quill with `/vectorregnum journal record`.
Use `journal inspect` to preview the held design or `journal compare` to
find differences from the current draft. Neither imports it.
A reader can copy it with `/vectorregnum journal study` and revise it without
changing your book or circle. The editor's **Copy held** does the same for
bound spellbooks and unused scrolls. Lessons, NPC clues and field trials are
optional; none is an unlock. For an unaided run, give players just the
[survival trial](docs/SURVIVAL_TRIAL_PLAYER.md), not the worked examples.
The [moderator sheet](docs/SURVIVAL_TRIAL_MODERATOR.md) and
[optional heat station](docs/HEAT_LOSS_STATION.md) and
[light station](docs/LIGHT_STATION.md) are separate.

Try [motion and force](docs/EMERGENT_MAGIC.md#motion-and-force) from rest.
Place `VM_AXIS 6 → VM_FORCE 100 → VM_AXIS 2 → VM_SPIN 90 → VM_DRAG 50 → EXECUTE`.
The eastward impulse turns north, then loses half its speed. Change the
rotation or remove the drag and watch where you land. Ordinary gravity and
collisions still apply.

Try the [thermal engine](docs/EMERGENT_MAGIC.md#thermal-engine-in-development)
with two copper blocks stacked vertically. In the circle editor, put
`VM_HEAT 120`, `VM_CONDUCT 80` and `EXECUTE` in order. Aim at the top
block and cast. Each block should gain 60 units from a cold start at ambient.
Repeat on fresh blocks with obsidian underneath. All 120 units stay on top.
A different caster can spend that heat with `VM_RADIATE 12` and `EXECUTE`
on an exposed face.

Use `VM_CHANNEL_WIDTH 3` before transfers to cap the whole cast at 48 heat
units, or omit it to keep the material limits. Use `VM_LINK` before a
transfer to choose a different neighbor. You can split
heat across all six faces in one cast. The focus shares its transfer capacity
among them. Add `VM_SPAN 3` to reach three blocks away. Each intermediate
block keeps one eighth of the passing heat, or one thirty-second for gold,
rounded down and capped by free space. Use `VM_TURN` to add a bend.
The entire route can travel up to eight blocks.

Crouch and use an amethyst shard on a block or in open air to see a temperature
dial. Heat spreads through solids and air. Warm air rises, cold air sinks,
and insulation slows exchange. See the [powered experiments](docs/EMERGENT_MAGIC.md#powered-experiments)
to build a refrigerator and thermostat with a relay. The same heat system
can freeze water, melt ice and boil source water away.

To try [surface smelting](docs/EMERGENT_MAGIC.md#heat-acting-on-items), drop
one plain raw iron on a fresh copper block, wait for it to settle and cast
`VM_HEAT 256 → EXECUTE` on the copper. Each adjacent obsidian face holds
the remaining heat for five seconds. Only the caster’s own drop can react.

To turn stored heat into a directed ray, try
`VM_HEAT 40 → VM_RADIATE 40 → VM_COLLIMATE 1 → EXECUTE`.
The ray leaves the exposed face, or rises vertically from an installation.
It spends the radiation budget instead of duplicating it as a nearby lamp.
For a cosmetic cue, insert one `VM_CONTOUR telegraph` just before Execute.
Other immediate effects cannot piggyback on a pending energy transaction.

In the editor, **Ctrl+F** searches locally, **Down** enters the palette,
and **Enter** picks a sigil or places it in the highlighted slot. Use
**Alt+Left/Right** inside a compound value to select an argument. Check
the proposed value, then choose Apply. In particular, a suggested radius
does not change a draft until applied.

Use matching development clients and servers. The current force sight prototype
uses per-channel snapshot protocol 3; previously archived development builds
may use older formats.
Operators with permission level
2 or higher can open `/vectorregnum master`. Search with Enter, turn pages
with Back and Next and use the mouse wheel for long entries. The server checks
both the command source and the actual reader for each request. There is no
inventory item. The second edition includes exact editable library programs
and generated reference entries for every energy operation. The player
guide remains separate.

Teleport adds 2,500 mana plus 75 per block of 3D displacement, rounded up,
after all ordinary discounts. An eight-block jump adds 3,100 mana. The
24-block targeting ray starts at the eyes. Pricing measures from the feet
to the bottom center of the destination. A longer jump than the reserved
band cancels and refunds the cast. A shorter jump retains the original price.
Free, pooled and multiple-jump programs are refused. Vector Step remains
ordinary movement. These values are initial balance choices for a personal
capacity ceiling of 5,000 mana.

Routine casts omit the automatic quote and success chatter. Request
`/vectorregnum circle quote bare` for an authored circle or
`/vectorregnum library list` for costs with the currently staged reagents.

## Confirmed working in the NeoForge alpha

- GameTests exercise a flashlight, refrigerator, furnace, self-regulating
  heater and powered lift using ordinary energy sigils. The isolated survival
  teaching test also transfers a handwritten heater design to a migrated
  player, who changes one parameter and pays to get a different result.
  All 20 library examples also passed a survival copy-and-cast test: a
  borrowed book supplies the design, not permission or mana. These are
  server fixtures, not a blind five-device trial with human players.

- NeoForge 21.1.248, ModDevGradle 2.0.141, official/Parchment mappings,
  Gradle 9.2.1, and Java 21.
- **513 passing JUnit tests** covering the compatibility engine, typed VM,
  static stack analysis, semantics/presentation, circle authoring, media,
  guide/Ponder models, geology, transport, multiplayer policy, automation
  ownership, progression, spell-library contracts, priority-20a particle
  allowlist/trace wire/Quasar vocabulary, and priority-21 elemental matrix,
  migration, tuning, guide, presentation, casting-method, reagent-quote,
  escrow, persistent-effect ledger, SavedData, and five-spell expansion checks,
  plus **240 passing
  production NeoForge GameTests** on an isolated headless server, including a
  real Vector Step parent-settlement regression, seven priority-23 persistence
  cases, five priority-25 cooperative consent/escrow/split/replicate cases, six
  priority-27 API metadata/snapshot/provider/disruption/mana/story cases, six
  priority-28 config/survival/multiplayer/admission/lifecycle/crowding cases, and
  live Fireball, Tidal Prison target-cap, and Teleport execution. The separate
  frozen Fabric alpha at `c7371ca` retains its 170-test/16-GameTest record.
- A Minecraft-independent `vm2` with numbers, booleans, points, vectors,
  entity references, immutable lists and text, Push/Pop/Dup memory, typed
  variables, one-item-per-tick iterators, collision, watchers, signals,
  owner-only output, deterministic logical branches, arithmetic, logic,
  bounded loops, delays, durations, and exact source locations.
- Hard limits for stack depth, per-tick work, total work, spell lifetime,
  selection size/range, loop count, and effect duration. Per-tick exhaustion
  yields instead of freezing the server.
- Selection and block-occluded entity raycasts through a read-only world
  adapter. The VM emits validated impulse, acceleration, damping, ordered path,
  move-toward, and keep-distance commands; only the NeoForge adapter mutates the
  world.
- A named mana quote covering physical work, quadratic range/inverse-square
  falloff, duration, rarity/material difficulty, memory, perception, and
  control-flow repetition. Loop quotes conservatively repeat their body cost.
- Persistent player circles with a bounded undo history, deterministic
  checksummed saving, and animated previews. The command editor supports both
  the original compatibility sigils and direct `VM_` bytecode circles.
- Exact ring/slot compiler feedback. Ring `0` is outermost; slot `0` is north;
  slots increase clockwise; execution then advances inward.
- Six server-quoted casting methods: bare, ritual, engraving, spellbook,
  scroll, and installed circle. Spellbooks and anchored media are reusable;
  scrolls enter escrow and are consumed on success or genuine spell fault.
  Four optional vanilla reagents reduce mana, casting time, upkeep, or
  instability within server-configured floors and caps. Quartz is a separate
  ritual offering and never grants a discount. Escrow refunds exact mana,
  items, offerings, and scrolls on policy, unloaded-target, owner-lifecycle,
  shutdown, and internal failure, including absent-owner fallback settlement.
- Cooperative ritual leaders freeze one compiled circle and choose split or
  replicate. Create and invite commands name exact per-contributor maximum
  mana, reagent/offering units, and upkeep; every contributor stages their own
  exact typed loadout and explicitly approves that individual ritual. A
  versioned SavedData ledger and checksummed player escrow make reservations
  auditable, retry-safe, and restart-reconcilable. Split combines the approved
  pool into one execution; replicate starts one bounded copy per contributor
  in stable server-tick order. Successful copies consume only upkeep actually
  transferred to durable continuing effects; unused upkeep is refunded. If a
  later copy makes the batch refundable, any earlier persistent copies enter
  durable idempotent cleanup before contributor escrows refund. Their effect
  IDs derive from ritual and contributor identity, so restart reconciliation
  can find them even if a crash precedes the completion callback; failed
  finalization remains registered and retries on the authoritative tick.
  Pre-start
  decline, disconnect, expiry, policy, invalid launch, shutdown, or
  inconsistent recovery refunds all valid reservations exactly once. Use
  `/vectorregnum ritual status` to inspect the ledger.
- Continuing status, force, and temporary-block effects register one bounded,
  versioned contract per successful cast in per-dimension SavedData. Each
  contract records its owner, program hash, opaque cleanup handles with their
  own deadlines, a cast-level natural/hard deadline, and prepaid upkeep. Loaded contracts debit exact scheduled
  upkeep. Continuing VM forces keep ticking during pre-halt delays and transfer
  only their unexpired remainder into the contract. A failed synchronous save
  restores and re-saves the prior ledger before escrow refunds. Unloaded chunks pause reconciliation, while offline owners cannot
  drive mutations. Natural expiry cleans exactly once. Unpaid or overlong
  effects persist deterministic collapse and emission states before bounded
  Wild Magic and idempotent cleanup. `/vectorregnum effect status` exposes the live ledger.
- Players begin with **0 mana and 0 capacity**. Capacity grows from crystal
  shards; finite source nodes hold eight charges; the last used same-dimension
  node can feed a cast while its chunk remains loaded. Draw strength uses
  inverse-square distance and source/channel elemental compatibility.
- Source nodes can be tuned to every canonical element with fourteen explicit
  vanilla tuning items. Player channel affinity remains mutable through
  `/vectorregnum mana attune ...` and controls source-conversion efficiency.
- Every character has one deterministic permanent natural element persisted in
  schema 3. Natural identity governs spell affinity cost/stability; the separate
  channel does not rewrite identity. The JSON-backed symmetric matrix admits
  only 100/75/50/25% bands, with Arcane neutral, rare Void, and a 25% floor.
- Crystal/media recipes, optional field lessons, and sparse first-join notes.
  The requested v16 book opens a searchable, scrollable visual manual with three original
  illustrated plates, contextual links, tooltips, live shaped/shapeless recipe
  grids, bounded recipe-alternative cycling, and item icons. Its Ponder cards
  and the `K` key request the latest
  server-authoritative completed trace, including actual vm2 ticks, effects,
  runtime faults, compatibility failures, and Wild Magic categories.
- Natural crystal generation has deterministic buried veins, grade/depth/host
  rules, scheduled maturation/recharge, persistent progress, and competition
  balance. Crystal Vials, Runed Cells, and Resonant Vaults connect through
  matching Raw, Runed, and Resonant conduits with bounded loaded-chunk search,
  tiered range/throughput/loss, restart-safe in-flight mana, upgrades,
  interactions, and comparator output.
- Press `V` in a connected world for the server-backed graphical circle editor;
  its responsive layout exposes a typed/searchable sigil palette, drag
  placement and movement with preserved parameters, right-click/Delete removal,
  quoted parameter editing, diagnostics, undo, compile, explicit
  Scroll/Book/Tablet binding, and a server-validated fixed block-face anchor.
  Static stack analysis rejects invalid vm2 programs before execution. All 20
  curated spells lower through one complete opcode-driven semantic backend;
  authored `VM_CREATE_FORM` programs create bounded permission-checked material
  forms, and the presentation IR receives authoritative VM events.
- Twenty playable spells across combat, defense, movement, utility,
  detection, and automation. Their semantic programs are quoted through the
  same vm2 cost dimensions; Vector Step and Kinetic Ward use live vm2 physics.
  Fireball adds a bounded non-block-breaking explosion, Storm Arc and Tidal
  Prison cap their hostile selections at six, Stone Aegis provides a timed
  barrier, and Teleport validates its loaded collision-free destination.
- Temporary Mage Light and Redstone Oracle blocks remove themselves through
  persisted scheduled block ticks, including across a normal server restart.
- Formal multiplayer lifecycle and security: running spells cancel on owner
  disconnect/death/dimension change or an unloaded owner chunk; PvP and team
  friendly-fire policy is enforced; private/team chunk spell claims compose
  with vanilla/NeoForge protection callbacks; per-player casting is rate- and
  concurrency-bounded; and versioned player/claim state migrates safely.
- A persistent programmable Automation Relay can bind the current circle to
  rising, falling, changing, or sustained redstone, accept owner-only remote
  requests, expose bounded read-only data bridges/comparator output, and feed
  immutable requests through a bounded many-producer/single-server-thread
  scheduler. Offline owners and unloaded relay chunks never execute.
- Every semantic or authored VM spell compiles into a bounded, versioned client
  presentation program driven only by actually executed server events. The
  runtime composes deterministic rings, beams, ribbons, particles, atmosphere,
  spatial sound, material response, screen treatment, and aftermath with
  distance/quality LODs. Press `O` for independent particle, darkness/fog,
  flash, chromatic, camera, audio, reduced-motion, and photosensitivity controls.
- The original Sigil Tome, Firebolt, Ice Nova, collision/damage/status
  effects, mana starvation, and context-sensitive Wild Magic remain available.

The full NeoForge workflow has been exercised on Hermes: remote Java 21
tests/build, loopback-only server, quick-joined client, automated in-game
preflight, and direct inspection of the priorities 1–19 showcase in
`visual-evidence/hermes-window-20260820T071914Z.png`. The latest process restart
logged `persistence_claim=restored`, `player_schema=2`, and `unlocks_added=0`;
both guarded units were stopped afterward. The real Main-PC shortcut then
exposed and drove a fix for `localhost` resolving to IPv6 while the server
listens on IPv4. The explicit `127.0.0.1` endpoint passes local build and
Hermes client verification. The post-audit Hermes run again joined through the
explicit IPv4 endpoint and displayed the amethyst/copper showcase with
Vector-Regnum items in the hotbar. Ian then passed the human-controlled
Main-PC visual gate through `scripts/priority20-local-visual-wizard.sh`,
confirming in-world content, rendered items, normal shutdown, and clean
development-unit and port state.

Priority 20a added two more inspected Hermes runs. The built-in capture
`visual-evidence/hermes-window-20260820T152855Z.png` retained mandatory
geometry and particles with Veil absent. The Veil capture
`visual-evidence/hermes-window-20260820T153048Z.png` showed the same readable
scene with Quasar motes, bloom, and local lighting. Both clients reached
`VISUAL_CHECKPOINT_READY`; both remote units were stopped afterward.

Priority 21's final Hermes runs reached `VISUAL_CHECKPOINT_READY` with player
schema 3 and the four affinity bands, then logged
`ELEMENT_PALETTE_READY ... count=14` after the earlier cues expired. The
inspected Veil frame
`visual-evidence/hermes-window-20260822T065044Z.png` showed the clean bounded
Quasar scene with no missing textures; the built-in frame
`visual-evidence/hermes-window-20260822T065259Z.png` showed the distinct
canonical fallback motifs. Veil loaded all 59 emitter definitions. Both owned
Hermes units were stopped and port 25575 was free afterward.

The final post-guide-fix Hermes frame
`visual-evidence/hermes-window-20260822T175002Z.png` visibly retained the
authored circle and priority-21 checkpoint while Veil loaded all 59 Quasar
emitters. The Main-PC guide audit compared
`visual-evidence/guide-audit/00-inventory.png` with
`visual-evidence/guide-audit/05-final-guide.png`: dark text no longer has a
duplicate shadow, the complete source illustration is scaled rather than
cropped, and compact layouts fit the whole plate inside the opening viewport.
The live search overlay was also inspected. Minecraft then closed normally,
the temporary input binding was restored, the local unit became inactive, and
port 25575 was free.

Priority 23's final Hermes run registered three continuing effects, debited
their prepaid upkeep, and logged `PERSISTENT_EFFECT_CHECKPOINT_READY` with
three live contracts and 12.15 mana remaining. The directly inspected frame
`visual-evidence/hermes-window-20260829T064530Z.png` showed the authored scene,
active spell particles, all three natural endpoints and prepaid balances, and
the matching escrow total. No malformed-contract quarantine occurred. All 59
Quasar emitters loaded, both isolated Hermes units were stopped, and port 25575
was free afterward. This runtime and visual closeout was Hermes-only.

The five-spell expansion then passed 267 JUnit tests, all 34 production
GameTests, the guarded Hermes overlay diff, and a second Hermes-only client
checkpoint. The server reported `library_spells=20`, `field_manual=11`, and
`five_spell_expansion=5` while Veil loaded all 59 Quasar emitters. Direct
inspection of `visual-evidence/hermes-window-20260829T111619Z.png` showed the
bounded vertical Stone Aegis ward layer centered on the staged scene and the
three-contract/12.15 μ escrow status. Both development units stopped and port
25575 was free.

## Build and test

Java 21 is required. Hermes is the default execution host. From the canonical
checkout, use the guarded transport/build wrappers, then run the real NeoForge
GameTest server on Hermes:

```bash
scripts/hermes-sync.sh
scripts/hermes-build.sh
ssh ian-kengott@100.88.229.63 \
  'cd /home/ian-kengott/projects/vector-regnum && env JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin ./gradlew --no-daemon runGameTestServer'
```

The automated suite must report 513 JUnit tests and the GameTest server must
report all 240 production tests passed.
`scripts/hermes-build.sh` also validates every checked-in JSON file and shell
script on Hermes. Run `scripts/hermes-diff-check.sh` in the guarded Hermes
mirror for the overlaid Git whitespace check documented in
`scripts/README.md`. Counts must be updated whenever the suite changes.

## Main-PC play is approval-only

Do not open the executable
`/home/iank/Desktop/Vector-Regnum.desktop`, Minecraft, or a visual artifact on
NixOS unless Hermes cannot prove a required fact. Tell Ian exactly what must
run or open and wait for explicit approval. After approval, the desktop
launcher runs `scripts/local-play.sh`, stages only this mod on loopback port
25575, and cleans up its private server when the client closes. It never touches
the normal launcher, saves, modpacks, or port 25565.

## Hermes development workflow

The scripts exercise the active NeoForge repository through guarded services.

```bash
scripts/hermes-sync.sh
scripts/hermes-build.sh
scripts/hermes-client.sh restart
scripts/hermes-client.sh logs
scripts/hermes-screenshot.sh window
scripts/hermes-client.sh stop
```

The guarded target is
`ian-kengott@100.88.229.63:/home/ian-kengott/projects/vector-regnum`. Only the
two transient `vector-regnum-dev-*` user services and port 25575 are controlled.
Hermes sets `VECTOR_REGNUM_VISUAL_CHECK=1`, which stages an automated 15-second
milestone scene. Normal local play does not run that fixture.

## In-game commands

Start with:

```text
/vectorregnum guide
/vectorregnum mana
/vectorregnum circle
/vectorregnum library list
/vectorregnum lesson
```

Circle authoring:

```text
/vectorregnum circle new <id>
/vectorregnum circle starter
/vectorregnum circle vm_starter
/vectorregnum circle place <ring> <slot> <SIGIL>
/vectorregnum circle parameter <ring> <slot> <number>
/vectorregnum circle params <ring> <slot> <comma-or-space-separated-values>
/vectorregnum circle remove <ring> <slot>
/vectorregnum circle undo
/vectorregnum circle show
/vectorregnum circle compile
/vectorregnum circle cast
/vectorregnum circle bind scroll|book|engraving|tablet
```

For `circle params`, numbers become typed numbers, `true`/`false` become
booleans, and `text:<value>` becomes text (for example an entity UUID).

Research tools, experiments and teaching:

```text
/vectorregnum lesson begin
/vectorregnum lesson ask
/vectorregnum lesson inspect
/vectorregnum lesson listen
/vectorregnum lesson listen stop
/vectorregnum lesson show
/vectorregnum lesson teach <topic>
/vectorregnum journal record
/vectorregnum journal inspect [page]
/vectorregnum journal compare [page]
/vectorregnum journal study
/vectorregnum journal desk
/vectorregnum journal desk held
/vectorregnum experiment mark
/vectorregnum experiment compare
/vectorregnum experiment clear
```

Spells and templates:

`library cast` checks the ordered sigils and typed parameters in your draft.
Use `circle cast` for an edited design. Only operator players can install
a template directly by ID with `/vectorregnum library template <spell-id>`.

```text
/vectorregnum mana attune water|fire|air|earth|lightning|time|space|light|dark|nature|ice|sound|void|arcane
/vectorregnum library cast <spell-id>
/vectorregnum vm probe
/vectorregnum vm demo
/vectorregnum vm control_demo
```

Multiplayer security and automation:

```text
/vectorregnum security
/vectorregnum security claim private|team
/vectorregnum security release
/vectorregnum automation give
/vectorregnum automation program <x> <y> <z>
/vectorregnum automation rule rising|falling|change|while_high <x> <y> <z> <threshold> <cooldown>
/vectorregnum automation trigger <x> <y> <z>
/vectorregnum automation inspect <x> <y> <z>
```

The library IDs are `ember_lance`, `chain_ice`, `gravity_slam`,
`aegis_shell`, `kinetic_ward`, `vector_step`, `featherfall`, `mage_light`,
`excavate`, `stoneweave`, `life_sense`, `ore_resonance`, `sentry_pulse`,
`harvest_cycle`, `redstone_oracle`, `fireball`, `teleport`, `storm_arc`,
`tidal_prison`, and `stone_aegis`.

Admin/development commands include `mana refill`, `mana give_source`,
`devkit`, `showcase`, `give_tome`, and the three
`miscast` variants.

## Typed circle sigils

Useful direct-vm2 sigils include:

- values/memory: `VM_PUSH_SELF`, `VM_PUSH_ORIGIN`, `VM_PUSH_LOOK`,
  `VM_PUSH_NUMBER`, `VM_PUSH_BOOLEAN`, `VM_PUSH_VECTOR`, `VM_PUSH_POINT`,
  `VM_PUSH_ENTITY`, `VM_PUSH_POINT_LIST`, `VM_POP`, and `VM_DUP`;
- arithmetic/logic: `VM_ADD`, `VM_SUBTRACT`, `VM_MULTIPLY`, `VM_DIVIDE`,
  `VM_EQUALS`, `VM_LESS_THAN`, `VM_GREATER_THAN`, `VM_NOT`, `VM_AND`, `VM_OR`;
- control/time: `VM_JUMP`, `VM_JUMP_IF_FALSE`, `VM_LOOP`, `VM_DELAY`, and
  `VM_DURATION`;
- perception: `VM_SELECT_RADIUS`, `VM_SELECT_HOSTILE`, and
  `VM_RAYCAST_ENTITIES`;
- physics: `VM_IMPULSE`, `VM_ACCELERATION`, `VM_DAMPING`, `VM_FOLLOW_PATH`,
  `VM_MOVE_TOWARD`, and `VM_KEEP_DISTANCE`;
- motion and force include `VM_BODY`, `VM_AXIS`, `VM_ANCHOR`, `VM_FORCE`,
  `VM_DRAG`, `VM_SPIN`, `VM_CAPTURE`, `VM_DRIVE`, `VM_THRUST` and `VM_GRAVITY`
- terminal: `EXECUTE`.

Run `circle vm_starter` for a working delayed, costed Vector Step example.
The original seven compatibility sigils remain supported for older circles.

## Spell presentation system

See [the separate Fireball presentation checkpoint](docs/FIREBALL_PRESENTATION.md)
for the approved path, actual two angle capture and native game audio proof.
Its visual flight does not delay damage or create a gameplay projectile.
The forward development renderer instead uses [shared settled impact cues](docs/SETTLED_PRESENTATION.md), not the archived recipe selector.

Spell presentation is compiler-driven rather than limited to a hand-authored
animation for each library spell. Shared spell semantics produce authoritative
VM behavior and a bounded client presentation program, with runtime events
keeping branches, loops, delays, targets, and paths in sync.

Every spell combines many restrained, coordinated
layers: readable form and telegraphing, particles and procedural geometry,
illumination and dynamic/shadow response, darkness/fog and air movement,
spatial sound, camera/screen response, material interaction, and lingering aftermath. Those
examples are a floor rather than a closed list. The priority-20a work added
[FoundryMC Veil](https://github.com/FoundryMC/Veil) as an optional modular
rendering backend for reusable particles, beams, ribbons, meshes, lights,
framebuffers, and post effects. Veil 4.4.1 consumes the existing bounded
presentation program and compact authoritative traces rather than replace the
spell grammar. Essential effects remain scalable, accessible, mechanically
truthful, and functional through the built-in renderer when Veil or a
compatible shader path is unavailable.

See [SPELL_PRESENTATION.md](SPELL_PRESENTATION.md) for the presentation IR,
semantic-generation rules, sensory choreography standard, runtime boundaries,
budgets, compatibility, and accessibility requirements.

## Recovered SMP design decisions

The recovered SMP notes have been reconciled with the implemented alpha in
[docs/SMP_INTEGRATION_DECISIONS.md](docs/SMP_INTEGRATION_DECISIONS.md). The
canonical direction is:

- NeoForge 1.21.1 replaces Fabric for active development; Fabric remains a
  separate explicitly deprecated backup.
- Each character has exactly one permanent natural element. Frost becomes Ice;
  the ordinary twelve are Water, Fire, Air, Earth, Lightning, Time, Space,
  Light, Dark, Nature, Ice, and Sound; Void is rare, while Arcane is neutral raw
  mana rather than a natural element. Mutable attunement uses data-driven
  affinity distance with 100/75/50/25% efficiency and a 25% opposed floor.
- Rituals, engravings, books, scrolls, and other casting methods may commit
  reagents to reduce mana, casting time, upkeep, and instability. Genuine spell
  faults consume committed resources; policy or engine failures do not.
- Persistent magic owns a restart-safe upkeep/cleanup record and a natural
  endpoint. If it cannot pay before concluding—or never concludes before its
  hard cap—it resolves through bounded deterministic Wild Magic and atomic
  cleanup.
- Parallel branches retain a shared atomic `Push`/`Pop` stack but advance in a
  deterministic authoritative server-tick order.
- Every cooperative ritual requires explicit approval from every contributor
  for that ritual's exact bounded commitment.
- Dangerous and coercive mechanics retain their identity behind permission,
  rate/range/lifetime, deterministic-randomness, telegraph, cleanup, and
  accessibility boundaries.

Origins, precision melee, general progression, story/world systems,
administration, and the modpack are separate repositories connected through
the optional loader-neutral v1 contract in
[docs/INTEGRATION_API_V1.md](docs/INTEGRATION_API_V1.md). See
[docs/REPOSITORY_MAP.md](docs/REPOSITORY_MAP.md) for ownership.

## Still not finished

The [gameplay plan](docs/EMERGENT_MAGIC.md) calls for full Master Book
coverage, including troubleshooting, visual cues and edge cases. The second
edition generates the registered vocabulary and editable library examples. Future
spatial operations must pay for their own volume, duration and distance.
The current field model combines sustained forces on one body. Richer
geometry, cross-domain conversions beyond the implemented circuits, scripted
story content in companion mods, and real multiplayer balance remain open.
The visual showcase is not a blind invention or teaching trial.
See [priorities 31–35](ROADMAP.md#next-priorities-canonical-order).

Priority 30 is complete: eight labeled in-game images and a 65-second staged
progression video are [public on the Regnum Hub](https://iankengott.github.io/regnum-hub/#progression-showcase).
The creative world, development mana and unlocked research are disclosed.
See [showcase validation](docs/PRIORITY_30_VALIDATION.md). Priority 30a covers
Modrinth publication and is next.
Further balance, presentation polish and a human complete-progression
multiplayer playthrough remain beyond the packaged alpha's scripted checks.

Priority 29 completed the original art, v15 survival manual, partial Spanish
localization, installation/migration documentation and versioned release files.
Runtime-fault visuals, the matching production-pack candidate and an extracted
source build producing the identical binary passed. See
[INSTALLING.md](INSTALLING.md), [CHANGELOG.md](CHANGELOG.md), and
[release validation](docs/PRIORITY_29_VALIDATION.md).

See [ROADMAP.md](ROADMAP.md) for the detailed status.

## Continuing development

A fresh AI or developer should begin with [AGENTS.md](AGENTS.md). It records
the machine boundaries, canonical priority queue, Hermes-first verification
ladder, approval-gated NixOS opening rule, regression invariants, and
documentation handoff rules. In a new session, asking for "the next unfinished
Vector-Regnum priorities" is sufficient; the numbered queue in
[ROADMAP.md](ROADMAP.md) controls the order. At this handoff, priorities
20a–28 have coherent end-to-end alpha passes. Priority 28's final Hermes
candidate passed 341 JUnit tests, all 59 production GameTests, the focused
verifier, balance and profile reports, true process restart, the public-clone
overlay diff, and an isolated production target-pack client/server run. Direct
inspection of `visual-evidence/hermes-window-20260907T081202Z.mp4` and
`visual-evidence/hermes-window-20260907T082239Z.mp4` found the priority-28
checkpoint readable over the staged world. Both guarded units stopped and
port 25575 was free. Priority 29 subsequently passed 353 JUnit tests and 62
GameTests, matching-JAR pack and visual checks, reproducible source packaging,
and inspected Hub media. Priority 30a is the first unfinished item.
`AGENTS.md` also records Ian's current subagent rule: use OpenAI Codex subagents using gpt-6-luna at
max reasoning only. If GPT-6 Luna max is unavailable, keep the work in the parent
unless Ian explicitly approves another profile. The parent owns integration,
documentation, and the complete verification ladder.

---

Inspired by hard science and high fantasy.
