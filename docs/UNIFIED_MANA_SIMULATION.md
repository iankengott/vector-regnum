# Unified mana simulation

[Priority 32](../ROADMAP.md#priority-32-unified-mana-simulation-open) sets
this as a gameplay requirement. Its checklist there says which parts run in
ordinary play. The trials below are the record of how each part was proved.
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

## Levels of detail

Loose mana is one account at three levels. Quiet places keep one stock per
8×8×8 cube. Where a paid field acts, each block has its own. Around the field and
in dense mana, each block has 27 points with their own velocity. A finer level
always writes its result back to the coarser one, so detail can end at any time
without changing the total. See [the measurements](../ROADMAP.md#mana-finer-than-blocks).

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
[Built on December 23](../ROADMAP.md#ground-over-a-ley): strong natural currents warm
open ground that resists them. Gold and sealed blocks stay cool.

**Plenty of mana, little captured.** Place identical empty stores in slow and
fast currents of equal density. Measure incident flux, time in contact,
uptake, downstream flow and losses. A fast stream may pass a collector too
quickly to couple efficiently. Test whether slowing or redirecting it, or
lengthening the contact surface, changes the amount actually stored per
second. Distinguish a smaller fraction captured from a smaller total yield.
A flat speed penalty would hide the very mechanism players could engineer.
[Measured on December 22](../ROADMAP.md#drifting-mana-and-dams): the fast stream
gives up a smaller share but a similar amount, and a hand-built dam helps.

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
The [first pure trial](../ROADMAP.md#december-22-verification) covers six
source potentials and a disconnected battery.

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
Enforce ownership, permission and consent on active manipulation and privacy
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

**Superseded on December 22 for ordinary play.** [Carried stores](../ROADMAP.md#carried-mana)
now hold their mana in the item itself, so no separate ledger has to be
trusted after a restart. The text below describes the private trials.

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

The proposed rule compares three records written at different times:

| Record | Saved with | What it adds |
| --- | --- | --- |
| Ledger | The dimension | The stock, and whether the last session closed |
| Witness | The player's inventory file | Which balance the held item last belonged to |
| Journal | Outside the world folder | A mark that never moves backward |

Opening raises the generation and writes the journal first. Closing writes
the journal, then the witness, then marks the ledger suspended. Stock may
resume only when all three marks match, the ledger closed cleanly, and the
recorded owner holds the only visible copy. Any other state stays suspended.

After a crash the balance therefore stays suspended even if nothing was
wrong. Restoring only the world, only the player file or only the journal is
caught. Restoring all three from the same backup is not, because that is
exactly how the earlier moment looked. Keep the journal out of world backups.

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
live evidence. Drawing loose mana together with an ordinary shaped field
[now works in the world](../ROADMAP.md#focusing-loose-mana), with the source
region, limits, cost and release measured. Dense mana also
[gives light and heat](../ROADMAP.md#light-and-heat-from-dense-mana), and what
burns leaves the mana account. Colder surroundings are not implemented.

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

Claims denied access in the fixtures below when they ran. Claims have since
been [limited to mob griefing](../ROADMAP.md#ians-decisions-2026-12-22), so the same
tests now withdraw permission through a test-only region.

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

### Flow across a loaded chunk boundary (December 19)

The isolated idle test now runs the same experiment within one chunk and
across the boundary of two adjacent chunks. Both chunks must already be
block-ticking. The server checks both original chunk objects, both air
blocks and current claim permissions before publishing a transfer.

| Tick after enrollment | Event | Source | Receiver |
| ---: | --- | ---: | ---: |
| 0 | Initial stock | 4,608 | 0 |
| 4 | Transfer 384 | 4,224 | 384 |
| 8 | Transfer 320 | 3,904 | 704 |
| 12 | Foreign claim on receiver blocks transfer | 3,904 | 704 |
| 16 | Access restored, transfer 266 | 3,638 | 970 |
| 20 | Owner has stopped the experiment | 3,638 | 970 |

In the two-chunk case the owner retained access to the source throughout
the denial. The receiver alone blocked publication. No missed step ran
when access returned. A third case found a real
unloaded neighbor using a bounded search over existing chunks. The server
refused to open the funded pair. The neighbor stayed unloaded, the exact
original row stayed clean, and the player gained nothing.

In the fourth case a survival player moved 16 chunks from the test origin,
enrolled a pair and left after the first transfer. Normal player tracking
allowed the site to unload. The test observed the original chunk's unload
event and confirmed its absence. Returning to the same permitted air blocks
in a new ticking chunk gave the old session no read or transfer access.
Both ten-tick observation windows included at least eight consecutive real
server Post callbacks. The player's mana and reservations stayed unchanged.

All four cases passed at four different origins on Hermes. Each return
showed revision 1 with 4,224 and 384 quanta in the two cells and zero
in the carrier. The test compares against the actual row at unload.

### Explicit return within the same server session

The private test can now transfer the existing ambient ledger to a new
pair of contacts after chunk replacement. The original owner must remain
connected and return to a contact. Both blocks must be permitted, ticking
and in the same air states. The server requires the original active idle
handle and the exact current row held in memory. At least one chunk object
must have changed. A copied row, foreign player, claim or remote request
cannot renew the contacts.

The new session takes the same registry slot and ledger. The old handle
stops permanently. Renewal cannot spend on that tick. Explicit enrollment
starts a fresh four-tick interval without replay. In four Hermes runs,
the first new step moved 320 quanta. The two cells went from 4,224 and
384 to 3,904 and 704, with the full 4,608 conserved. Neither an item lease
nor a nonzero carried balance qualifies. These private cells still depend
on an online owner and a test listener.

Closing the fixture or retiring its physical token disables writes to
the backing record, including direct replacement with an otherwise valid
successor. This leaves the encoded balance and dirty flag unchanged.

The same test removes the owner from the player list after the resumed
step and logs the identical UUID back in before the next server Post.
The replacement connection stands at the same site. Neither connection
can read the old fixture. The idle callback retires the backing record
on detecting the missing original owner. Eight consecutive Post callbacks
leave revision 2 unchanged at 4,608 quanta. An attempted direct transfer
of one quantum also fails without marking the record dirty. An observed
clock reversal retires the scope too. A server restart, reconnection after
logout and recovery of a carried item still need independent proof of
custody before transfers can resume.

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

### Suspended stock across a graceful restart (December 19)

The [two-process trial](../scripts/README.md#carrier-restart) closes the
live fixture and removes the temporary item before saving the third
revision through the GameTest world's dimension storage. After that JVM
exits, a second GameTest server opens the same world. The runner passes
the original owner, token, generation and two positions independently
from the first process log. It checks that both processes pass and that
the saved file stays byte-identical through the second shutdown.

On the build before the idle logout test, all five isolated GameTest
namespaces passed separately on Hermes, covering
the contact, idle tick, backing, physical token and linked transfer. Both
phases of the additional restart trial passed on the same build as 698 Java
tests and two 307-test ordinary runs.

The second process recovered 382 quanta in the carrier, 3,872 at the first
contact and 354 at the second. All 4,608 were present. It refused a proposed
transfer of two quanta even with the exact restored row. Before initial
binding, the live test also rejects a restored copy of the opening record
with the genuine held token. Only a fresh fixture issue can authorize
writes. The disk format has no field that can grant that authority.

This trial stops at suspension. A log from the test runner cannot establish
freshness after rollback. The experiment does not recover a physical item,
resume a lease, simulate an interrupted write or establish durability of
unflushed ticks. Reopening a saved balance for gameplay still requires
independent evidence of custody and revision.

An ordinary node, conduit and reservoir now
[fund a paid spell](../ROADMAP.md#december-22-verification) with every unit
accounted for through rejection, a cut link and an unloaded source. Those
are placed stores, separate from the private ledgers above. Mana lost on the
way [warms the conduits](../ROADMAP.md#warm-conduits).

Next, show that the private accounts can supply a paid spell and that
measured state can change another field and feed back lawfully. Verify
ordinary gameplay with heat, force and light separately before wider
adoption. One private aligned copper trial does not satisfy this
whole-world acceptance gate.
