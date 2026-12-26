# Vector-Regnum

> **0.1.0-beta.2** is the second beta, for Minecraft 1.21.1 on NeoForge. See [installation](INSTALLING.md), [changes](CHANGELOG.md) and [save precautions](MIGRATION.md).

This is the active NeoForge repository. The Fabric alpha is deprecated and
frozen in its own archived repository. See the [repository map](docs/REPOSITORY_MAP.md)
for that and the companion projects.

*The Realm of Direction* is a programming-magic mod. Players arrange sigils on
geometric circles, read clockwise around the outer ring and then inward. Valid
circles become server-authoritative world effects; invalid programs fault at an
exact physical sigil and may collapse into Wild Magic.

## Item and block art

The [local 3D art pass](docs/ITEM_BLOCK_ART.md) covers registered items and
player-placeable blocks separately from procedural spell effects. Since alpha.7
the packaged mod includes the enchanted block and tool models, three sets of
wizard clothes with staffs, and hammers, a maul and an alloy staff that
[act as the alloy they are made from](ROADMAP.md#what-the-gear-does). See
[enchanted shapes](ROADMAP.md#priority-36-enchanted-shapes-2026-12-23) and
[still needing a model](docs/ITEM_BLOCK_ART.md#still-needing-a-model).

## NeoForge runtime and optional Veil renderer

Vector-Regnum targets Minecraft 1.21.1 on NeoForge 21.1.248 with Java 21.

[FoundryMC Veil](https://github.com/FoundryMC/Veil) 4.4.1 is an optional
client-only rendering dependency. One reflectively loaded adapter maps the
bounded presentation program and compact authoritative world traces into 74
Quasar emitter motifs (element motes, torus rings, cylinder beams, bursts,
sparks, smoke, and light), at most 8 deferred lights and at most 16 emitters. The built-in renderer remains the default runtime, the only
renderer on dedicated servers, and the mandatory fallback when Veil is absent
or fails. With Iris active, compatibility mode keeps Quasar and essential
telegraphs while disabling Veil deferred lights.

## Magic design

[Emergent magic](docs/EMERGENT_MAGIC.md) records the design. Players discover
shared physical laws and invent circles they can teach to others. A new player
receives a short note and starter tome. Use `/vectorregnum guide` to request the
Field Manual. No research purchase or flag is required. All 20 library designs
can be authored and edited; knowing a name alone does not supply a survival cast.

### New in 0.1.0-beta.2

- Several effects can share a circle and act in the order you draw them, with waits between.
- A jump can be [held open as a portal](docs/EMERGENT_MAGIC.md#a-held-opening), and At Place leads it to any coordinates in the same world.
- Slow, Featherfall and Lift are real forces. Void, space, dark and time [change the place where they land](docs/EMERGENT_MAGIC.md#places-that-a-spell-changes).
- Two elements go together as well as their bands of mana overlap.
- Jet sends mana out bare, and `/vectorregnum circle carve` cuts a placed circle into the ground up to 49 blocks wide.
  Enough mana through one makes [a column with a storm around it](docs/BETA_PHYSICS.md#dense-and-flowing-mana).
- Casters who share a ritual show their mana streaming into the circle, and one person can give up to 1,000,000.

### New in 0.1.0-beta.1

- Blocks strain and crack from heat, hard blows and extreme mana pressure, and electric current runs through everything
  that conducts. Tempo and Last make places where time runs faster or slower ([the laws](docs/BETA_PHYSICS.md)).
- An Iron Shard gives a first bit of capacity before you find glowstone.
- The Casting Ring, Linked Rings, Threaded Gloves and Casting Orb have sculpted shapes, and worn gloves cover each finger.
- Written library scrolls can be found in some village, temple, desert and jungle
  temple, stronghold library, shipwreck, mansion and ancient city chests.
- The recipe book shows the mod's recipes as you find their materials.
- The Casting Orb leaks at a vial's pace, one percent a minute when full.
- The grimoire has sigils for all 14 elements and Force Attention, which draws the
  nearest player's eyes toward you under PvP and team rules.
- Chat and screen messages are translated, and Spanish covers rituals, reagents,
  lessons and Ponder.
- The Field Manual and Master Book match the current rules. The manual is version 28.
- `/vectorregnum cast` and `/vectorregnum vm` are for operators only.
- Light that nothing shows and the work of opposing fields come loose as mana. A body
  that a spell brakes warms the ground ([energy audit](docs/ENERGY_AUDIT.md)).

### Already in the alphas

- A claim keeps hostile mobs from changing blocks in its chunk. It does not
  limit players or their spells.
- A relay can be linked to a crystal or reservoir and to a spell kept in a
  book, chest, tablet or engraving. It then works while its owner is offline.
- Anyone can break a relay or a carved tablet. The tablet drops damaged and
  keeps its spell. Mend it by holding a mana thread in your other hand and using
  the tablet. Use string on a charged crystal or reservoir to wind a thread.
- Mana from a short or blocked jump, or lost in a remote draw, stays in the
  world. Crouch to gather loose mana.
- A mana store mined with a pickaxe keeps its mana. Vials and Runed Cells leak
  slowly into their surroundings, placed or carried. Vaults are sealed.
- Obsidian walls seep under extreme pressure and shut again afterwards. More
  layers, or a diamond or netherite lining, hold more. Far more pressure cracks them.
- Blocks bear strain up to a limit. Water on very hot stone, hard blows and extreme mana
  pressure leave cracks that add up. Metal heals near its melting point. The Press
  sigil puts work straight into a block.
- Strong natural currents warm the ground. Sneak-use an amethyst shard on it to find a
  ley without Goggles.
- Loose mana drifts with the ley current. Obsidian walls hold it back, and
  Goggles show the current going around them. Other solids slow it, less when
  hot and more when cold, so a chilled block shuts a gap and a hot one opens it.
  Gold and copper let more through than stone, iron and netherite less. The
  Resonance Lens shows how a block treats mana.
- A shaped Thrust field moves loose mana as well as bodies. Pull gathers it at
  the anchor and repel clears it away.
- Dense loose mana shines and warms the blocks around it, and is used up as
  it does.
- Dense loose mana also stops light. A ball held in a beam's way takes the light
  and turns it into heat.
- A strong pull takes heat along with the mana. It warms the ball and leaves a
  cold ring around it, where water freezes and crops stop growing.
- Moving mana carries items, experience, projectiles and mobs with it. A dense
  ball catches arrows.
- Water and rain cool a hot block, copper quickly and wool hardly at all. A hot
  plate in a pond steams.
- Copper, gold, iron and netherite melt into alloys on a heated block. Their mix
  and cooling decide how well they conduct and hold mana, and how hard they are.
  Warmed in dense mana they improve in every way. Warmed while full of your own
  mana they set for you alone.
- Players choose once how they cast: a finger snap, an open hand, a staff or an orb.
  Each has its own movement and its own strengths, which follow from what mana passes
  through. A Casting Ring, Linked Rings, Threaded Gloves, a better staff or a full Casting Orb carry more.
- Mana around a field has momentum. It can be flung, swirls on after a push and
  sloshes in a small sealed room.
- The Resonance Lens on a planted tablet or engraving shows how many tiny gates
  its spell is made of.
- Crops in loose mana can use it to grow.
- A redstone signal closes a conduit. Mana flows from fuller to emptier, faster
  the greater the difference. Mana lost on the way warms the conduits, one heat per mana.
- Light, signals, digging and heat work all cost [the energy they are worth](docs/ENERGY_AUDIT.md).
  Crystals and glowstone need mana to shine. A spell that breaks off keeps what it had
  finished and spills the rest.
- A server crash during a cast returns what it had reserved at the next login.

Automated restart tests cover lasting effects, relays, tablets, player files and
claims. Human onboarding, older multiplayer saves and safe resumption of carried
mana stores remain open ([remaining work](ROADMAP.md#remaining-priority-31-work)).

Start with [the light experiment](docs/EMERGENT_MAGIC.md#light-and-materials):
aim at a clear corridor and cast `VM_BEAM 40 → EXECUTE`. Compare glass,
colored glass, water and a mirror. A paid circle creates a temporary light
only if the endpoint is permitted, free and still has energy.
The block that stops the beam warms by how dark it is, so a lamp on snow lasts
longer than one on stone, and a dark receiver can feed another page.

For [field experiments](docs/EMERGENT_MAGIC.md#field-trials), add one
`VM_FIELD_RADIUS` after `VM_ANCHOR` and before a final `VM_THRUST` or
`VM_GRAVITY`. The sphere changes how far the influence reaches; it never
selects extra bodies. To compare the same radius at different strengths,
add `VM_FIELD_PROFILE 2` after the radius for quadratic falloff, or 3 for
a uniform field. Opposing paid forces on the same body can cancel. To stop
someone else's shaped push, drive the mana around it the other way:
`VM_BODY 4` makes a field that selects nobody and moves only mana.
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

One opt-in sigil, `VM_MANA_COUPLING`, lets the ambient current change how much
heat a paid route delivers. It never supplies free mana. See the
[current trial](docs/MANA_THERMAL_CURRENT_TRIAL.md).

For [teaching and recording](docs/EMERGENT_MAGIC.md#sharing-an-experiment),
place a design in a Book and Quill with `/vectorregnum journal record`.
Use `journal inspect` to preview the held design or `journal compare` to
find differences from the current draft. Neither imports it.
A reader can copy it with `/vectorregnum journal study` and revise it without
changing your book or circle. The grimoire's copy ribbon does the same for
bound spellbooks and unused scrolls. Lessons, NPC clues and field trials are
optional; none is an unlock.

Try [motion and force](docs/EMERGENT_MAGIC.md#motion-and-force) from rest.
Place `VM_AXIS 6 → VM_FORCE 100 → VM_AXIS 2 → VM_SPIN 90 → VM_DRAG 50 → EXECUTE`.
The eastward impulse turns north, then loses half its speed. Change the
rotation or remove the drag and watch where you land. Ordinary gravity and
collisions still apply.

Try the [thermal engine](docs/EMERGENT_MAGIC.md#thermal-engine-in-development)
with two copper blocks stacked vertically. In the grimoire, write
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
Heat that arrives on a block waits one tick before another cast can move it on.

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

In the grimoire you can write a whole spell from the keyboard: type a sigil's
name and press **Enter**, then its values with **Enter** after each. The arrow
keys move over the page and **Delete** erases. A grey suggestion in a field
does not change the spell until you accept it with **Enter**.

Use matching client and server versions.
Operators with permission level
2 or higher can open `/vectorregnum master`. Search with Enter, turn pages
with Back and Next and scroll long entries with the wheel or Page Up and
Page Down. Outside the search field, Home and End jump to the first and
last lines. The server checks
both the command source and the actual reader for each request. There is no
inventory item. The second edition includes exact editable library programs
and generated reference entries for every energy operation. The live policy
page includes the reserve for activating an installed circle. The player
guide remains separate.

Teleport adds 2,500 mana plus 75 per block of 3D displacement, rounded up,
after all ordinary discounts. An eight-block jump adds 3,100 mana. The
24-block targeting ray starts at the eyes. Pricing measures from the feet
to the bottom center of the destination. A longer jump than the reserved
band, or a landing that becomes obstructed after mana is reserved, cancels the
cast and spills that mana where the caster stands. A shorter jump keeps the
original price and spills the unused part where the caster lands. A spent crystal
charge stays spent. Set Radius before Teleport spreads the jump over an area, and
Set Duration as well holds it open as a portal both ways. At Place names coordinates in the same
world. The price is multiplied by the radius, and holding it takes the same again every
400 ticks. Free, replicated and multiple-jump programs are refused. A split ritual can fund its leader's jump. Vector Step is
ordinary movement and pays for the motion it gives. These values are initial balance choices. There is no
ceiling on personal capacity, but [packed mana leaves a body fast](docs/EMERGENT_MAGIC.md#mana-in-a-body).

Routine casts omit the automatic quote and success chatter. Request
`/vectorregnum circle quote bare` for an authored circle or
`/vectorregnum library list` for costs with the currently staged reagents.

## What works

The beta 2 source passed **1,180 JUnit tests** and **722 production NeoForge
GameTests** ([release verification](ROADMAP.md#beta-2-package)). These are
automated and server tests, not a blind trial with human players.

- Ordinary energy sigils can build a flashlight, refrigerator, furnace,
  self-regulating heater and powered lift. A borrowed library design supplies
  neither permission nor mana.
- A typed spell language with numbers, booleans, points, vectors, entities, lists,
  text, a shared stack, variables, iterators, collision, watchers, signals,
  branches, arithmetic, loops, delays and durations.
- Hard limits for stack depth, per-tick work, total work, spell lifetime,
  selection size/range, loop count, and effect duration. Per-tick exhaustion
  yields instead of freezing the server.
- Selection and block-occluded entity raycasts through a read-only world
  adapter. The VM emits validated impulse, acceleration, damping, ordered path,
  move-toward, and keep-distance commands; only the NeoForge adapter mutates the
  world.
- A mana quote covering physical work, quadratic range/inverse-square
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
  ritual offering and never grants a discount. No discount reaches the energy a
  spell puts out. Escrow refunds exact mana (less what a push already spent),
  items, offerings, and scrolls on policy, unloaded-target, owner-lifecycle,
  shutdown, and internal failure, including absent-owner fallback settlement.
- Cooperative ritual leaders freeze one compiled circle and choose split or
  replicate. Create and invite commands name exact per-contributor maximum
  mana, reagent/offering units, and upkeep; every contributor stages their own
  exact typed loadout and explicitly approves that individual ritual. A
  versioned SavedData ledger and checksummed player escrow make reservations
  auditable, retry-safe, and restart-reconcilable. Split combines the approved
  pool into one execution, which may heat, light, move or jump; replicate starts one bounded copy per contributor
  in stable server-tick order. Successful copies consume only upkeep actually
  transferred to durable continuing effects; unused upkeep is refunded. If a
  later copy makes the batch refundable, any earlier persistent copies enter
  durable idempotent cleanup before contributor escrows refund. What the copies already did stays paid
  by everyone in proportion to their share. Their effect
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
  the player record (schema 4). Natural identity governs spell affinity cost/stability; the separate
  channel does not rewrite identity. The JSON-backed symmetric matrix admits
  affinities that follow from bands of mana, with unpolarized Arcane, rare Void, and a 25% floor.
- Crystal/media recipes, optional field lessons, and sparse first-join notes.
  The Field Manual is searchable and scrollable, with three original
  illustrated plates, contextual links, tooltips, live shaped/shapeless recipe
  grids, bounded recipe-alternative cycling, and item icons. Its Ponder cards
  and the `K` key request the latest
  server-authoritative completed trace, including actual vm2 ticks, effects,
  runtime faults, compatibility failures, and Wild Magic categories.
- Natural crystal generation has deterministic buried veins, grade/depth/host
  rules, scheduled maturation/recharge, persistent progress, and competition
  balance. A crystal fills through its six sides from the ley and from loose mana
  beside it, so sealing it stops it. Crystal Vials, Runed Cells, and Resonant Vaults connect through
  matching Raw, Runed, and Resonant conduits with bounded loaded-chunk search,
  tiered range/throughput/loss, restart-safe in-flight mana, upgrades,
  interactions, and comparator output.
- Press `V` in a connected world to open the grimoire. The circle fills the right
  page and the sigils are listed on the left, each with its own mark. Pick one and
  click a place to draw it, drag to move it, right-click to erase it. Every value
  has its own field, the cost stands below the circle, and a red mark says what is
  wrong with it. The page zooms up to eight times. You can start on a blank page,
  copy the spell in your hand, rename it, undo, write it on a scroll, in a book or
  on a tablet, and fix it to a block face. The server checks every edit.
  Invalid programs are rejected before they run. `VM_CREATE_FORM` creates
  bounded, permission-checked material forms.
- To use a finished circle inside another, hold its spellbook or scroll, choose
  Nested circle in the grimoire and draw it. It appears there in miniature. It runs exactly as if its sigils were
  written there. Shift+click it to open it. An ordinary page has room for two
  levels inside it.
- The − and + buttons below the circle resize the page: up to 16 rings
  and 64 slots per ring. A wider outer ring carries more mana each tick, so very
  expensive spells such as jumps wind up faster on a wide page.
- Mana escapes where a ring has an empty slot between two sigils, and the caster
  pays for it. Sigils on opposite sides of the page steady it, which shortens the
  channel lock after a fault.
- Twenty playable spells across combat, defense, movement, utility,
  detection, and automation. Their semantic programs are quoted through the
  same vm2 cost dimensions; Vector Step and Kinetic Ward use live vm2 physics.
  Fireball adds a bounded non-block-breaking explosion, Storm Arc and Tidal
  Prison cap their hostile selections at six, Stone Aegis provides a timed
  barrier that holds the energy paid into it, and Teleport validates its loaded collision-free destination.
- Temporary Mage Light and Redstone Oracle blocks remove themselves through
  persisted scheduled block ticks, including across a normal server restart.
- Formal multiplayer lifecycle and security: running spells cancel on owner
  disconnect/death/dimension change or an unloaded owner chunk; PvP and team
  friendly-fire policy is enforced; chunk claims stop hostile mobs from
  changing blocks; per-player casting is rate- and
  concurrency-bounded; and versioned player/claim state migrates safely.
- A persistent programmable Automation Relay can bind the current circle to
  rising, falling, changing, or sustained redstone, accept owner-only remote
  requests, expose bounded read-only data bridges/comparator output, and feed
  immutable requests through a bounded many-producer/single-server-thread
  scheduler. Unloaded relay chunks never execute. An offline owner's relay runs only
  from a linked crystal or reservoir. Relays always leave room for casting by hand.
- Every semantic or authored VM spell compiles into a bounded, versioned client
  presentation program driven only by actually executed server events. The
  runtime composes deterministic rings, beams, ribbons, particles, atmosphere,
  spatial sound, material response, screen treatment, and aftermath with
  distance/quality LODs. Press `O` for independent particle, darkness/fog,
  flash, chromatic, camera, audio, reduced-motion, and photosensitivity controls.
- Using the Sigil Tome casts Firebolt. Running short of mana or writing a faulty
  spell can end in Wild Magic.

## Development and testing

Java 21 is required. Follow [AGENTS.md](AGENTS.md), [the scripts guide](scripts/README.md)
and the [development checks](docs/DEVELOPMENT_CHECKS.md). Players should install
the packaged JAR with their own launcher as described in [INSTALLING.md](INSTALLING.md).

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
/vectorregnum circle open <ring> <slot>
/vectorregnum circle size <rings> <slots>
/vectorregnum circle undo
/vectorregnum circle show
/vectorregnum circle compile
/vectorregnum circle quote bare|ritual|engraving|spellbook|scroll|installed_circle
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
```

For testing, there are also ready-made spells that need no circle (operators
only):

```text
/vectorregnum cast <preset>
/vectorregnum vm probe
/vectorregnum vm demo
/vectorregnum vm control_demo
```

Multiplayer security and automation:

```text
/vectorregnum security
/vectorregnum security claim
/vectorregnum security release
/vectorregnum automation give
/vectorregnum automation program <x> <y> <z>
/vectorregnum automation rule rising|falling|change|while_high <x> <y> <z> <threshold> <cooldown>
/vectorregnum automation trigger <x> <y> <z>
/vectorregnum automation inspect <x> <y> <z>
/vectorregnum automation link <x> <y> <z> held|<x> <y> <z>
/vectorregnum automation unlink <x> <y> <z>
```

Casting style, reagents, rituals and active effects:

```text
/vectorregnum casting
/vectorregnum mana nature <player> <element>   # operators only
/vectorregnum casting ask
/vectorregnum casting choose finger|hand|staff|orb
/vectorregnum casting take_off
/vectorregnum reagents
/vectorregnum reagents stage <reagent|offering> <count>
/vectorregnum reagents clear
/vectorregnum ritual create split|replicate <max_mana> <max_reagents> <max_upkeep>
/vectorregnum ritual invite <id> <player> <max_mana> <max_reagents> <max_upkeep>
/vectorregnum ritual approve|decline|cancel|start <id>
/vectorregnum ritual status
/vectorregnum effect status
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

## Spell presentation

Effects are built from what each spell does, so your own designs are drawn too,
with branches, loops, delays, targets and paths kept in step with the server.
Press `O` to set particles, darkness, flashes, camera, audio and reduced motion.
The built-in renderer keeps essential telegraphs when Veil or a compatible shader
path is unavailable. See [SPELL_PRESENTATION.md](SPELL_PRESENTATION.md) and
[settled impact cues](docs/SETTLED_PRESENTATION.md).

## Design and companion mods

Each character has one permanent natural element, and mutable attunement follows
affinities from 25 to 100 percent that follow from bands of mana. Origins, combat, progression, story,
administration and the modpack are separate repositories that connect through the
optional [integration API](docs/INTEGRATION_API_V1.md). See the
[SMP decisions](docs/SMP_INTEGRATION_DECISIONS.md).

## Still not finished

The [gameplay plan](docs/EMERGENT_MAGIC.md) calls for full Master Book
coverage, including troubleshooting, visual cues and edge cases. Future spatial
operations must pay for their own volume, duration and distance. The current
field model combines sustained forces on one body. Richer geometry,
cross-domain conversions beyond the implemented circuits, scripted story
content in companion mods, and real multiplayer balance remain open.

Human onboarding, blind unaided playtests, real multiplayer save migration, a
complete human multiplayer playthrough, and a full run in the current modpack
are not yet verified. Beta readiness (priority 38) is in progress. Public
Modrinth release (priority 30a) remains on hold for moderation, signed-out
download verification, cinematic screenshots and Ian's approval.

## Continuing development

Contributors and agents should begin with [AGENTS.md](AGENTS.md) and the
numbered queue in [ROADMAP.md](ROADMAP.md#next-priorities-canonical-order).

---

Inspired by hard science and high fantasy.
