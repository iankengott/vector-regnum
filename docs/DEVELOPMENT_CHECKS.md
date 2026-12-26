# Vector-Regnum development checks

## Required verification ladder

Use verification proportionate to the change, but gameplay or visual work is
not complete without the full NeoForge ladder.

**Since December 23, 2026 this project is tested on NixOS or on Hermes, always under a
memory limit.** On NixOS use `scripts/local-test.sh` ([guide](../scripts/README.md#local-tests-on-nixos)):

```bash
scripts/local-test.sh check                        # Java tests and GameTests together
scripts/local-test.sh restarts [progression.jar]   # every restart check
scripts/local-test.sh scene dev/scenes/<name>      # hidden client and server, with pictures
```

`check` is step 1 and `scene` is step 2 below. Open and inspect the pictures. On Hermes
run `scripts/hermes-sync.sh`, then `scripts/hermes-test.sh units` and `gametests`. The
older commands below have no memory limit, so check free memory before you use them.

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

   The GameTest process must report all required tests passed (62 at the priority 29 release, see ROADMAP.md for current counts). Its live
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

- Never write a conditional in brackets of its own in a shader, as in
  `a + (b ? c : d)`. Veil rewrites every shader and drops those brackets, so the
  meaning changes without an error. Name the value first, or use `step` or `mix`.
  `CoreShaderSourceTest` checks this.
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
  unloaded-target, shutdown, and engine failures do not. A jump blocked after
  its mana is reserved spills that mana and returns the rest.
- Temporary world effects must survive restart safely through scheduled world
  ticks rather than process-local cleanup state.
- Mana never vanishes in a remote draw or jump. The inverse-square remainder,
  credit above capacity and unused jump mana become loose mana or heat, and
  tests account for every unit.
- A mana store mined by a player keeps its stock in the item. Every other way
  of losing the block or the item spills the stock. An upgrade needs an empty
  store.
- Loose mana moves only through loaded cubes, and through a sealed wall only
  past its strength (`ManaSeam`). Seepage leaves nothing in the wall and stops at
  the strength. Only `BlockStrain` cracks a block, and the load pays for every bond. A landing dents the ground only with motion beyond `Motion.fallen`, so ordinary falls and mob farms change nothing. One-block detail and cubes use one law.
  Instruments and loose mana read the same diverted current. Diverting it
  never creates or removes flow.
- A solid block's openness to mana follows its material and heat, for the cubes,
  one-block detail and the Resonance Lens alike. Most solids are half open at
  natural heat (`Energy.Material.openness`). Sealed blocks stay
  sealed however hot they are.
- Heat is a band of mana. Only a paid field that moves loose mana sweeps heat,
  and it pays for each unit from its own budget. Without loose mana nothing
  cools. Blocks that cannot give heat, such as water, do not use up the limit.
- Water and rain take heat by `Energy.diffuse` and never store it. What a block is
  made of comes only from the `vector_regnum:made_of/*` tags. Do not test block IDs.
- Every push goes through `BodyMotion`. Setting a player's velocity on the server
  moves nobody until the client is told, so tests read the packet it receives.
- A lasting force on a body is one law (`BodyForce`) that runs where the body really moves: on the server, or on a player's
  own client. The game drops speeds under .003 and leaves a resting body a tiny fall, so test the start with a heavy body.
- A body on the ground counts as at rest, whatever small fall the game leaves it. A player, and a mount with a player on
  it, are moved by that player's client only. On the server `isControlledByLocalInstance` is true for a player too, so
  exclude players by type. Without news of how far a body came, its fall distance stays.
- A spell that changes a place is a `SpellWell`. It holds quanta, pays for all it does from them, and lets the rest loose
  when it ends, also after a restart. An element that opens a well does not strike as well.
- Void takes held mana before life, and life only at `Strike.HEALTH` a point for health really lost. Bodies carrying
  more mana resist time (`TimeGrip`), so tests on living bodies read the rate reached, not the rate asked for.
- A well never earns from what the game does for free. `SpaceSpell` takes back from each body only motion that it lent to that body, and dark counts only
  fire that a spell paid for (`SpellStrikes.paidFire`). Test both with a source that the game renews every tick.
- A client adds its own push to any velocity the server sends a walking player. Send what drag leaves of their motion
  (`SpellForces.carried`), never the whole step, and measure a walk tick by tick on a client.
- Prices depend on the caster's natural element for every element now, Arcane too. Tests of a price fix that element.
- An effect on the caster alone may join any effect but a created form. It never
  hides an unsafe pair of effects on others, and a refused cast undoes it.
- Moving mana carries items, experience, projectiles and mobs, never players,
  and pays for the motion it gives.
- One-block detail in use is never dropped for another field. Idle detail is.
- Mana points (`ManaPoints`) must settle to the same result as one value a block,
  in open ground and through solids. Mana stays exact when boxes appear, move,
  end or lose a neighbouring cube. Two boxes never touch. Motion left when points
  are dropped is added to `FineMana.givenUp`.
- Where mana has points, drag trades motion both ways (`ManaDrag.share`). Body and
  mana together keep their motion, and lost energy becomes heat. Mana's mass comes
  from `FineMana.WORK_PER_MANA`, so change neither alone.
- Loose mana may be taken between a detail step and the glow of the same tick.
  `FineMana.glow` subtracts from the stock as it is then, never from its own copy.
- What an alloy can do comes only from its shares and its cooling (`Alloy`). Do not
  name mixes or add recipes for them. Melting needs a paid rise in heat, all drops
  must be the caster's, and mana in a remelted lump becomes loose.
- An alloy's grain takes exactly as much mana from its surroundings as it keeps
  (`Alloy.woven`), and gives it back when it loosens, melts or is destroyed. Only
  metal that is hot enough to sort takes a grain or sets for a person.
- A natural crystal gains only what the ley gives (`LooseMana.suppliedByLey`) or
  what leaves the loose stock. Sealed on all sides, it gains nothing.
- Only mana that streams on past a block takes heat from it (`FineMana.through`),
  never mana that arrives there and stays.
- Quantum sigils are never an item, mark, recipe or requirement. Their sum must
  match opening each gate in turn.
- A crop grows from loose mana only by using it. Without loose mana, crops keep
  their vanilla rate.
- A conduit's rate follows its source's charge. The share that arrives does not.
  A redstone signal closes a conduit without costing or creating mana.
- Mana lost on a route becomes heat in the conduits it crossed, one heat per
  mana. What cannot become heat becomes loose mana (`ConduitHeat.lose`). It never
  vanishes, and this heat never spreads or reacts.
- A cue that says an effect happened waits in `CueHold` until the cast settles. A
  refused cast shows its wind-up and nothing else. Add new effect opcodes to
  `CueHold.claimsAnEffect`.
- Heat a coupled cast paid for but did not make stays as loose mana.
- Every placeable device drops for a survival player with a pickaxe.
- A server crash refunds an unfinished cast exactly once on the next login.
- A refund never fails because the channel is full. It fills the channel and
  spills the rest, so the total is conserved and the server keeps running.
- A nested circle costs, times and behaves exactly like the same sigils written
  flat. All levels share one lifetime, work budget and stroke limit.
- Mana enters a cast through the outer ring at `RimCapacity.PER_SLOT` per slot
  each tick. The limit follows every discount, changes only the wind-up and never
  the price. Nested circles, inner rings and empty slots do not affect it.
- An empty slot between two sigils of one ring is a break. What escapes there is
  added after every discount, paid by the source and spilled as loose mana by the
  caster or device. The spell keeps its full amount, and a refund returns all.
- Balance lowers only the instability, before reagents. It never raises it.
- Heat that arrives on a block cannot leave it in the same tick, whatever order
  relays or casts run in.
- A block that stops a beam keeps `floor(units x (1 - map brightness))` as heat
  and scatters the rest into the lamp. Heat plus scattered light never exceeds
  the units that arrived. Corner grazes and range ends warm nothing.
- A shaped Thrust may weaken another's push on a body it did not select, never
  move that body or reverse the push. It pays at least the work it prevented,
  needs permission for the body, and leaves gravity and unshaped forces alone.
- Field sight shares its lines between overlapping fields. A nearer field must
  not use them all.
- Claims stop only hostile mobs from changing blocks. They never limit
  players, spells, mana sources, instruments or Goggles. Test both sides.
- Anyone may break a relay or a carved tablet. A broken tablet drops damaged:
  it keeps its spell and cannot be placed or cast until repaired. One strand of
  mana thread repairs it and changes nothing about its spell or history.
- A strand of mana thread holds 75 mana from a real store or from focused loose
  mana. What it cannot hold stays loose, and destroying it frees all 75.
- Running spells and compatibility visuals fail closed when their owner dies,
  disconnects, changes dimension, or leaves a loaded owner chunk. Player
  targets respect server PvP, spectator and team friendly-fire policy.
- Automation ingress carries only immutable bounded frames; only its claimed
  server tick thread may touch worlds, VMs, mana, or relay state. Unloaded
  relay chunks never execute. A relay may run without its owner only on mana
  from its linked node or reservoir, under the owner's permissions. It never
  debits an offline player.
- Relays with their own source never fill the server's cast slots, alone or
  together. One without room waits in the queue and is not rejected
  (`CastAbuseGuard.deviceHasRoom`).
- Limits on cues are per viewer and keep the nearest (`ServerTraces.nearest`,
  `NearestFirst`). Never add a limit that all worlds share or that drops the oldest.
- Presentation consumes compact authoritative events and is strictly cosmetic.
  LOD or accessibility settings may remove expressive layers but never the
  mechanics-derived truth telegraph or alter a gameplay outcome.
- Whatever is only drawn or heard on the client takes its age from `ClientClock`, never from the game time. A slow
  server sets the game time back, and a flash with an age below zero blinds. `dev/films/lag` shows that case.
- Nothing may change the brightness of the whole picture. Veil's `core/bloom` with an empty bloom buffer adds the picture to
  itself, so do not use it. Shaders with Iris hide such a fault, so look at bright spells with Veil and without Iris too.
- Veil is optional client presentation infrastructure only. It must never be
  required for dedicated-server startup, authoritative gameplay, or mandatory
  truth telegraphs; the built-in renderer and accessible low-LOD path remain
  functional when Veil or post-processing is unavailable.
- With Veil active, Veil/Quasar owns every Vector-Regnum particle-based
  animation except Minecraft enchanting-table particles. Built-in particle
  animation code remains available only for Veil-absent or failed fallback.
- In Veil 4.4.1 a torus turns about X, then Y, then Z, and its size is a radius. A
  cylinder or sphere uses a quaternion, its size is a full length or diameter, and
  it is centered on the emitter. Go through `QuasarShapes`. Every particle needs a
  color module with a constant interpolant, or it is white until its first tick.
- A mark that tells the player something must be looked at in a real client. A
  point at the center of a creature or block is inside it. A GameTest that sees the
  payload arrive does not prove that anyone can see the mark.
- Only what the caster's spell may see through walls is drawn through walls.
  `ClientSensedMarks` keeps creatures depth-tested.
- Tutorial changes require bumping the versioned guide attachment so existing
  players receive the revised manual.
- The Hermes automated showcase is gated by
  `VECTOR_REGNUM_VISUAL_CHECK=1`; normal local play must not stage it.
- Canonical NeoForge elemental identity is one permanent natural element;
  attunement remains mutable. Frost becomes Ice, Void is rare, Arcane is neutral
  raw mana, and affinity efficiency follows from `ManaBand` overlap, from 25 to 100%.
- Loose mana has one account, the eight-block cubes. One-block detail under a
  force must write its totals back exactly, may be dropped at any time, and must
  follow the cubes' law of spreading and drift. A new force on mana is paid from
  its own source's budget; do not add a rule for a particular shape or spell.
- Mana that becomes light or heat leaves that account by exactly the amount
  burned, and only its density decides how much. Tests that compare totals over
  time must use `LooseMana.accounted()`, which also leaves out what stores leak.
- Light that loose mana takes up becomes heat, never mana. Heat costs less than
  mana, so turning it back would make mana from nothing.
- Advancements follow a finished act and never gate anything.
- At the cube limit a spill stays where it fell and nearby cubes are not folded.
- The grimoire shows an edit at once, but the server's snapshot has the last word.
  Asking for the price sends no messages and reserves nothing.
- A blank page and a rename are single edits that Undo reverses.
- Every palette sigil has its own ink mark and belongs to one chapter.
- Persistent effects require versioned ownership, upkeep, endpoint/deadline,
  offline/unloaded/restart reconciliation, and idempotent cleanup. An effect past
  its deadline must leave the bounded ledger even when its player is offline or
  its chunk is unloaded, and must not load that chunk to do so. Failure to pay
  or conclude produces bounded deterministic Wild Magic.
- Parallel branches may share `Push`/`Pop`, but shared operations are atomic and
  branches advance in deterministic server-tick order. OS threads never mutate
  VM/world/mana state directly.
- Every cooperative ritual requires explicit approval from every contributor
  for that individual ritual and its exact maximum commitment.
- Only a split ritual may run energy or a jump, because its single result settles
  every share at once. `pooledProblem` decides at the proposal and at the start.
  A contributor who leaves after the start still pays from their saved escrow.
- Any effects share a circle, in drawn order. Until one has acted, a refusal
  refunds everything. Once `Batch.acted()`, nothing is refunded: an effect that
  finds nothing misses and its energy becomes loose mana. Never add a rule about
  which effects go together.
- A held opening is Teleport with a radius and a duration, no operation of its own
  (`SpatialPlan`, `SpatialOpening`). It is paid before it opens, holds nothing after its
  mana is used up, and every unit of that ends as loose mana or as height.
- Dense mana does more only because it is dense (`ManaCascade`). Never add a rule for a column, a storm or a large circle.
  What a carving is given equals what it sent, warmed, faded and let out, and the flow's own books balance the same way.
