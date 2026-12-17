# Unified mana simulation

[Priority 32](../ROADMAP.md#priority-32-unified-mana-simulation-open) sets
this as a gameplay requirement, not a description of the current build.
It extends the [shared spell laws](EMERGENT_MAGIC.md#laws-shared-by-every-spell);
the [proved private copper slice](RECIPROCAL_MANA_VERTICAL_SLICE.md) is
one bounded test of the approach, not completion.

## One world model, even without casting

Ambient density and moving ley currents, natural nodes, reservoirs,
conduits, stored and carried mana, caster reserves, and paid spell routes
all exchange through one conservation model. They can use different
solvers and update budgets, but a transfer at a boundary has one
accountable source and destination. The world evolves in authorized
loaded regions without requiring a spell or active player action.
A procedural background may provide a reference or a defined world
source with explicit accounting; sampling it must not create stock.
Replenishment, overflow, losses and conversion products must have
declared sources or destinations, not disappear or return as free mana.

A charged crystal in inventory can have higher mana potential than its
surroundings. A permeable boundary lets a real amount leak at a bounded
rate: the same amount leaves the crystal and enters nearby ambient cells
or an explicitly accounted boundary destination. As the carrier moves,
new accepted exchange perturbs the cells actually visited. Old accepted
deposits stay in their world cells and evolve under the same transport
law; they do not follow the wearer as an item-specific shader trail.
Define the potential gradient, permeability, surface/contact, limits
and equilibrium for each material or container under the shared law.
At equilibrium or an impermeable boundary there is no net exchange;
there is no passive gain from nothing. Exact rates, units, materials,
stacking rules, whether a given boundary admits uptake, and balance
limits are design decisions to measure before adopting them in play.

## Reading an invisible current

These are proposed experiments for the [physics of magic](EMERGENT_MAGIC.md#magic-is-a-branch-of-physics).
The field, its sources and the materials it passes through determine what a
player encounters. Use the same transport rules in a wilderness stream, a
battery, a sigil and the aftermath of a battle.

**A warm, humming stretch of road.** A traveler without goggles feels warmth
and hears a faint rumble where an invisible ley current crosses the road.
Compare flowing and stationary mana at the same density. Then change the
material through which the current passes. Account for heat from dissipated
energy and sound from weak coupling to the moving field. Fast flow alone
does not guarantee either. A nearly lossless stream could be cool. The
traveler should be able to map the crossing by its effects.

**Plenty of mana, little captured.** Place identical empty stores in slow and
fast currents of equal density. Measure incident flux, time in contact,
uptake, downstream flow and losses. A fast stream may pass a collector too
quickly to couple efficiently. Test whether slowing or redirecting it, or
lengthening the contact surface, changes the amount actually stored per
second. Distinguish a smaller fraction captured from a smaller total yield.
A flat speed penalty would hide the very mechanism players could engineer.

**The meadow after a battle.** A spell leaves behind a barrier or alters the
permeability of the ground. Mana pools upstream and the old channel receives
less. Over time, temperature, available mana and plant growth may diverge on
opposite sides. Compare an untouched meadow with one where a player builds
the same obstruction peacefully. Remove the obstruction, measure recovery,
and revisit after save and reload. The plants respond to sustained local
conditions. No battlefield flag, named curse or scripted vegetation swap is
needed. A lasting effect must have a lasting physical cause or a measurable
relaxation time.

**Control and supply.** Repeat a gate operation with the same weak human
input and vary the source potential, then disconnect the battery. Track
control expenditure, source depletion, delivered work and waste separately.
The signal controls the route. It cannot pay for a larger output by itself.
Apply this test across nested circles and linked scrolls as well.

## Coupling and evidence

Authorized paid release can route finite mana into heat, force or light.
Define the conversion, conservation and loss terms and any reciprocal
effect on the mana state or transport; do not assume other fields
automatically recharge mana or that every conversion is reversible.
Use the same settled values and paths for measurements, visual cues
and any audible effect. In photosensitive, reduced-motion or muted
settings, the underlying numerical accounting must still be the same.
Mana current density is J = ρv and flux is its integral across a
surface, not power. Audio coupling stays weak: motionless mana is
silent, ordinary flow is effectively quiet, and only sufficient
permitted measured current or broad coherent flux can produce a faint
local sound. Cast and impact cues remain independently controllable.

## Conservation, authority and kill conditions

Use deterministic, bounded work on active loaded regions, with explicit
per-step limits, storage caps, and a rule for contention between
players, channels and stores. Do not force load chunks or reveal hidden
sources, carriers or private inventories. An unknown, unloaded or
denied boundary must not move stock as if it were empty space; lock or
explicitly account for any in-flight stock. Observe only the public or
otherwise authorized local result, not hidden source identity or path.
Enforce ownership, claims and consent on active manipulation and privacy
of readouts. Denial, cancellation and unused escrow must not leave a
new effect or erase earlier settled transfers.

Specify versioned persistence and exact-once handling for load and
unload, server restart, logout, dimension changes, and item movement,
splits, merges, drops and pickup. Never recreate starting stock on an
unhandled transition. If an authoritative step cannot be proved, pause
it without inventing catch-up, transferring during an unknown interval,
or deleting state. Stage any migration and balance changes separately
before ordinary-world adoption.

### Restart and custody boundary

The server ledger is the single authority for a carried balance. A
physical item can transport an opaque reference, not its stock or
permission to reopen it. A live lease can prove the actual owner,
connection, slot and item instance only within that server session.
An inventory save and a regional stock save may not finish together.
Do not treat matching item data, a syntactically valid old row or a
vanilla save invocation as proof that custody or issuance survived.

Design a restart checkpoint around one complete conserved stock record
with a generation, an exact revision, and explicit issued, suspended
and retired authority state. On a graceful stop, block new transfers,
complete and verify the checkpoint, and retire old live leases. After
a restart, restore verified stock as suspended; resume only with
independently proved server custody and an exact authoritative prior
revision. Missing, corrupt or ambiguous state pauses instead of
reissuing, moving stock or running missed ticks. If the authority record
itself can also be rolled back, its own checksum or revision cannot
prove freshness; use separately trusted monotonic evidence within the
chosen threat model or do not automatically resume. State the save
ordering and what the chosen durability boundary does and does not
protect. No such recovery and handoff path is enabled today.

## Future acceptance: a large draw and temporary containment

An authorized large, costly spell should be able to draw from a bounded
surrounding ambient region and concentrate some of the real stock in
one area. The source region's measured stock must decline as transfers
settle. Compare the same region with the draw off, with a draw that
outpaces replenishment, and after the draw stops. Neighboring stock can
move inward along permitted potential gradients. Depletion can continue
while the draw exceeds replenishment; neither instant refill nor a
fixed recovery curve is assumed. A finite source that runs dry limits
the draw. Track the paid work of drawing and sustaining confinement
separately from the stock moved or lost.

Treat confined mana, genuinely stored reserve, and converted output
as distinct outcomes. Ending confinement releases only the unconverted
stock through actual permitted paths and gradients; it is not a
guaranteed outward surge, and it cannot empty through an unloaded or
denied boundary. Mana converted into heat, force or light is not still
in the mana account, so stopping that conversion does not release it
again. Mana deliberately settled into a real reserve remains spendable
later under ordinary authorization and cannot be counted twice as
ambient stock. Record any transport or conversion losses explicitly.
Measure the depleted source, the concentrated or stored stock, and the
settled outputs before claiming a cue or refill. Draw size, rates,
confinement costs, release and recovery need separate design and
live evidence. The world scenario is not implemented.

### First finite draw proof (pure)

A 3 to 5 cell experiment passed six unit cases (**692 Java tests and
two ordinary 301-test runs**). Its finite stock and provisional funding
are distinct ledgers. In a matched 5-cell comparison, two native,
funded-hold, and funded-lift paths ended with 1,182, 1,200, and 1,100
quanta respectively outside the chamber. A third draw failed without
consuming work or moving stock when the intake lacked enough, despite
plenty of paid-work allowance. It could proceed only after actual
permitted feeder steps supplied enough. Another control opened the
gate and released stock down the modeled gradient; leaving the gate
blocked kept the chamber full while other open faces still evolved.
Matching potential, not raw stock, made unequal cells stay still.
This is a detached solver, not a world or player-mana transaction,
heat/light conversion, or the proposed giant sphere.

### Cross-field consequences and controls

Aim for a very bright and hot confined sphere and a colder surrounding
zone where vegetation can suffer or disappear after sustained stress.
These are acceptance outcomes under defined conditions, not inevitable
properties of high or low mana density. Use the same general coupled
laws everywhere: no special sphere or depleted-zone flags, scripted
bursts or plant removal, or item, spell-name or recipe selectors.

- **At the sphere:** measure real settled light with Goggles off, the
  illumination of ordinary nearby surfaces, and actual temperatures or
  heat transfer. The light and heat must come from identified conversion
  of confined mana or separately paid confinement work under a defined
  mapping, with every cost counted once. If stock converts, its amount
  falls; if separate paid work produces light or heat, account for that
  input separately. Do not keep or release the same quanta as mana after
  counting them as light, heat or loss. Compare the same confinement
  geometry with both outputs off, each on alone, and both on. In each
  case, report the finite stock before and after, plus independently
  funded confinement work. Read ordinary block light on the same nearby
  surface with sky light measured separately, and use the actual thermal
  receiver, not a colored effect. Existing Mage Lights emit level 15;
  more optical energy currently extends the lease, not its brightness.
  A variable-light test must verify genuinely distinct ordinary light
  levels and expiry instead of treating duration, upkeep, or bloom as
  emitted energy.
- **Around the sphere:** compare the actual thermal balance against
  matched geometry, moisture, light and weather. Cooling requires an
  identified pathway, for example reduced ongoing mana-to-heat input
  while ordinary heat losses continue, or explicitly paid heat transport.
  Missing mana by itself is not a temperature change; heat radiated
  from the sphere can counteract cooling and must count in the balance.
  Confirm an isolated depletion control with the heat-coupling pathway
  disabled does not manufacture cold.
- **Vegetation:** use ordinary modeled plant stress from sustained
  temperature or other measured conditions, with material or species
  thresholds and lag. If the design later gives plants a real general
  mana dependency, specify its source, demand and thresholds and compare
  plants at matched temperature, light and moisture. Test unaffected
  matched vegetation, a cold control without mana depletion, and return
  toward suitable conditions. Depletion alone must never script plant
  deletion. Record what recovered or did not, rather than impose a preset
  response or timetable.

Record both fields before the draw, during the funded hold, and after
release or conversion, plus the later plant observation. Check the
joint ledger before claiming a result or tuning for the expected
contrast. Which general pathways and coefficients achieve these
outcomes remains open; none has been verified in this scenario yet.

## No-cast carried-crystal witness

In a disposable authorized arena, observe the same path and cadence
with no casts or other untracked supply: no carried crystal, uncharged
crystal, a measurably charged permeable crystal, and a charged
equilibrium or sealed control. Include a stationary interval followed
by real movement, then measure the path after the carrier has passed.
Read the actual carried stock and the same authorized ambient cells
before, during and after. The charged run must show a physical local
perturbation and persistent accounted redistribution, with depletion
equal to gained stock plus any measured outward transfer or explicit
loss. The control runs must not manufacture an item-specific signature
or count background change as exchange. Check a denied and an unloaded
boundary, plus save/restart and shared-carrier ownership transitions,
for no leaks, duplicated stock or unseen information. Show only the
settled authorized readings on the goggles. Make sound only if
measured flux qualifies; silence is a valid outcome.

### First passive proof (pure, not a device)

A detached one-contact model passed four new unit tests, bringing the
build to **673 Java tests and two ordinary 301-test Minecraft runs**.
It moves equal and opposite integer amounts between explicitly finite
fixture stocks, leaves a prior deposit in its original cell when
contact moves, and allows real conservative diffusion of that deposit
in the model. Empty, sealed, equilibrium and stale-contact controls
produce no exchange. These tests neither register an inventory item
nor change the server world. A legitimate carried balance, persistent
custody and a loaded world witness remain required. A planned fixture
can start with its one declared finite issue in the first world cell
and an empty holder, then charge the holder by actual authorized
exchange. Seal it while the two permitted world cells equilibrate,
then reopen it for the moving-carrier comparison. This makes the
charged starting observation a real prior transfer, not a new stock
assigned when the player starts walking. Neither fixture provision nor
a numerical reference is a default gameplay source.

A detached complete-row format separately passed six new unit cases
(**679 Java tests and two ordinary 301-test runs**). It checks an
independently provisioned finite holder and two adjacent cells as one
conserved record, keeping references separate from physical stock.
It refuses absent, corrupted, mismatched and invalid-baseline rows
rather than minting a replacement. A later dormant SavedData wrapper
passed four additional in-memory NBT cases (**683 Java tests and two
ordinary 301-test runs**), restoring either complete old or complete
new rows without mixing stocks. Neither gate connects SavedData to
gameplay. A separate **686 Java / 301 ordinary live twice** gate used
Minecraft's actual writer in disposable test directories. Fresh readers
loaded exact completed old and new carrier rows without mixed balances;
missing data stayed absent and corrupted inner stock remained inert
without a rewrite. Completed file conservation is verified in that
scope, not crash survival of a pending tick, full game restart, migration
or item custody.

### First world-contact proof (private fixture)

The same candidate passed **679 Java tests, the 301-test ordinary
Minecraft suite twice, and the one isolated no-cast contact case
twice**. A connected Survival test actor used two actual loaded and
permitted cells. The finite first cell supplied 384 quanta to the
fixture holder; a sealed step moved 352 from the first cell to the
second, and after actual carrier movement the holder deposited 2 into
the second cell. A claim denied both the read and the relevant
attempts. The private ledger retained its earlier stock and the
ordinary caster balance, escrow and spell status never changed. The
balancing amounts are scoped to the real positions in this fixture,
not yet ordinary ambient world state, an inventory item, a scheduler,
a restart recovery result or visible Goggles evidence.

### First real idle tick proof (private fixture)

With no cast, held source transfer, player contact or polling after
enrollment, actual server Post ticks moved 384 and then 320 quanta
between two permitted air contacts. The owner stood idle away from both;
total stock stayed 4,608. A foreign claim stopped the due step, restoring
rights did not replay it, and disarming stopped later steps. The exact
build passed **683 Java tests, two ordinary 301-test runs and two
isolated one-case Minecraft runs**. The test uses a scoped listener with
the same authorized live owner and loaded chunk, not a registered
ordinary-world scheduler, offline evolution, or production persistence.

### First backed contact proof (in-memory record)

A separate exact build passed **683 Java tests, two ordinary 301-test
runs and two isolated one-case Minecraft runs**. Actual movement selected
a permitted contact and committed the same complete private row to the
carrier fixture and its backing. Old and new NBT bytes restored
independently; a fresh claim denied the next attempt without changing
the row, payer, dirty state or bytes. This couples the tested private
world contact to one in-memory backing rather than two independent
sources. It does not activate item custody, set a global scheduler,
or prove disk or restart durability.

### First physical custody proof (private fixture token)

The exact held-item test passed twice alongside **686 Java tests and
two ordinary 301-test runs**. A count-one vanilla test stack held an
opaque reference, not a stock number. Same-token copies, selection or
count changes, replacement, and a real drop followed by a foreign
pickup did not transfer private authority or issue new stock. This
does not make the existing item a reservoir. The standalone token
proof pins one exact ledger revision; joining its physical identity
to legitimate advancing revisions is a separate fixture gate, and
ordinary inventory and world behavior remain unchanged.

### Physical custody and actual stock together (private fixture)

The linked fixture passed **686 Java tests, two ordinary 301-test runs
and two isolated one-case Minecraft runs**. The same count-one held test
item stayed valid while the authorized first cell supplied 384 quanta,
redistribution moved 352 between actual loaded cells, and a real step
to the second contact released 2 quanta. All 4,608 quanta remained
accounted for in the same backing record. A real drop and foreign pickup,
followed by a selected lookalike in the original holder's hand, could not
write a later revision. The most recent settled row and encoded bytes
stayed exact; neither player's normal mana, escrow, or spells changed.
This joins the private physical role to the conserved fixture row. It
does not register a charged gameplay item, enable linked idle exchange,
save this particular interaction to an ordinary world, recover a previous
item lease after restart, or render a public wake.

Next, show that the same accounts supply an actual paid spell and that
measured state can change another field and feed back lawfully. Verify
ordinary gameplay with heat, force and light separately before wider
adoption. One private aligned copper trial does not satisfy this
whole-world acceptance gate.
