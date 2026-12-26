# Emergent magic

Ian approved this design on 16 December 2026. It defines the next gameplay work in [the roadmap](../ROADMAP.md). The [alpha inventory](../README.md#confirmed-working-in-the-neoforge-alpha) describes what runs today.

**Players should invent spells the developers never wrote.** A player who learns a circle from a friend, reconstructs it from a ruin or invents it independently can attempt the same spell. What matters is the circle, the caster, the available resources and the world around them. A new character with an experienced player can outperform a novice with a full reservoir.

## Magic is a branch of physics

**Design direction, 17 December 2026.** A traveler borrows a spellbook, lights
a cave and spends the rest of their adventures using that spell exactly as
written. They may never learn what a sigil is. That is a complete way to play.

A friend notices the same spell burns less brightly across the river. They
swap books, then batteries, then banks. The difference stays with the place.
Now they have a question worth investigating. The world should offer clues
like this even to someone who has never opened the grimoire.

The inspiration is quantum field theory. In this fictional universe, a mana
field exists alongside the electron and electromagnetic fields. It has its
own dynamics and exchanges energy with other parts of the world. A spell
changes local conditions. The same laws keep running when the caster leaves.
The [world simulation](UNIFIED_MANA_SIMULATION.md#reading-an-invisible-current)
describes how to test that claim.

### One medium, many frequencies

Ian's decision, 22 December 2026. Mana behaves like the electromagnetic field:
one medium whose frequencies have different properties. Heat is one band, as
infrared is. How much energy a place holds in that band makes it hot or cold.
New properties should be further bands of the same mana with a shared cost, not
separate substances. [Heat is the first band built](../ROADMAP.md#heat-as-a-band-of-mana).

### Elements as physics

Ian's decisions, 25 December 2026. Void, space, dark and time have [laws of their own](#places-that-a-spell-changes) now.
Affinity is still a hand-written table. His words, spelling tidied:

- **Affinity** changes "only by admin control".
- **Time** "should be complex and should not be as simple as hit something and slow or speed it up. It should be easier to
  cast on objects but hard for people because of their naturally higher mana potentials", from the stores they normally
  carry. On someone who holds no more mana than normal it works better, "but it should still be complicated even then".
- **Space** "simply lets mana interface with space, like coupling quantum fields. So what's an excitation of space look
  like? I guess a gravity well."
- **Dark** is "the absorbance of light, to remove it from an external system", but "the energy has to go somewhere".
- **Void** drains mana, with "physics baked into it".

- **Healing** speeds up the body's own repair at 2.56 mana a health, with food as the material. **Forced Attention**
  becomes a bright or loud lure and never turns a player's camera. Ian: "this is good".

Real forces in place of the slow, featherfall and lift potion effects are approved too, and [built](#forces-that-last-on-a-body).

### Places that a spell changes

`SpellWell` holds what void, space and dark share: a strike of these elements opens a place with its energy instead of
hitting. All numbers are provisional.

- **Void** (`VoidWell`). Pushing the mana field open against its pressure takes half a mana for each mana of room. Whatever
  has more pressure flows in: loose mana, what a player holds, and life at 2.56 mana a health. Held mana shields a life while
  its pressure is above that in the hole. A store's wall passes a share of the difference in pressure each minute, which a
  vacuum hardly raises, so stores are safe without a rule for them.
- **Space** (`GravityWell`). An excitation of space is a well of gravity. All bodies get the same acceleration, the caster
  included, and so do thrown spells. The motion comes out of the well and returns to it. Deep wells slow time. The game counts a standing body as
  falling a little. That is left out, or a well could live off it.
- **Dark** (`DarkStore`). A patch that soaks up what is hotter than itself: hot blocks, the heat too much for a body, the
  fire on it. It holds four times the energy that opened it. Filling heats it, so it soaks up less and in the end glows.
  Everything returns as heat to the ground at the end. More in one blow than it has room for bursts it. Lamps inside it that
  shine with mana feed it, and beams lose light to it. Light that nobody paid for, such as the sun's, is hidden and not counted.
- **Time** (`TimeGrip`). Four mana resist a change of time as much as a block of empty space. A living body counts as 100
  mana, and everything a player holds and carries is added. The field pays one price for all it holds, so a mage inside
  weakens it for everybody. Being half inside strains a body, and that part of the energy goes into it. A strike of time is
  mana put into time at once with nothing to hold it. It loses a hundredth of what is left in every tick, so it fades.

### How a small act of will moves a large amount of mana

Humans can directly manipulate a little mana. A mage can use that small
signal to open or close a path from a high-potential source, much as a
transistor lets a weak input control a larger current. The battery supplies
the energy. An empty battery leaves the mage with only what they can supply
directly. Better control lets a mage direct more power without creating it.

| Layer | What it does |
|---|---|
| Quantum sigil | One gate, open or shut, that passes one quantum of mana (1/1024). Cheap alone, but a spell takes thousands. They explain magic and are never placed by hand. |
| Sigil | A god first arranged quantum sigils into reusable operations. A sigil plays the role of a function. Its internal arrangement determines how incoming mana behaves. |
| Circle | A physical program. Paths, orientation and connections route mana through those functions. A whole circle can itself serve as a component. |
| Spell | A working design someone can inscribe, bind, trade or use without seeing its internals. |

A curious player might change a parameter, replace a sigil, design a circle,
then look at a familiar sigil through a lens and learn what it is made of. Players can also learn from a teacher, a quest,
a ruin or a handwritten journal. These are choices about how deeply to study.
There are no ranks to unlock. Keep the divine history and underlying machinery
out of mandatory onboarding. Give operators the full explanation in the
Master Book, including diagrams of how an example expands into its parts.

**Implementation target.** Define the primitive operations, their physical
laws and the limits of the simulation in code. Represent higher-level magic
as inspectable compositions. Existing VM operations such as `VM_HEAT`,
`VM_FORCE` and `VM_SPIN` are starting points. Their presence alone proves
nothing about quantum composition. An optimized implementation must match
the expanded design in cost, timing, outputs, side effects and failure under
the same conditions. A new arrangement must work without registering a spell
name or writing a special interaction for each pair of spells.

### Physics all the way down and up

Ian's rule for the whole mod, 23 December 2026: "it should all be physics based all the way
down and up". It covers every spell, device and tool, not only attacks and movement.

- What a spell delivers in energy or matter is paid for, one for one. Nothing is free and
  nothing is charged twice.
- A number that a mass, an energy, a distance, a temperature or a hardness could decide comes
  from there, not from a table.
- Discounts from reagents or companion mods reach only the working around a spell, never the
  energy that comes out. Energy that has already acted is not refunded.
- Primitive operations, physical laws and simulation limits stay hard-coded.
- The books balance both ways. A spell that costs much more than it delivers is a fault too.
- When the physics allows more than one reading, or a fix changes play a lot, Ian decides.
- Limits have a physical reason. Ian, 24 December 2026: "There should be a physical reason for a
  max mana, no soft lock." Near an extreme, energy leaks, turns into heat or goes over into a
  form nobody sees. It does not just stop.
- Heat spreads. "Hot things should lose energy by sharing energy in all directions around them."
- Light costs mana wherever it comes from, natural glowstone included.
- A failed spell does the part that succeeded and pays for it. The rest spills as loose mana.

The [energy audit](ENERGY_AUDIT.md#ians-decisions) lists each decision and whether it is built.

The laws behind it, each in one class under `core/physics`:

| Law | Says |
| --- | --- |
| `Matter` | A block holds together by 2.56 mana for each point of hardness. Digging, changing and creating all use it |
| `ManaLight` | A full lamp gives off 2 mana a second, half for every 1.5 levels less. Held mana shines away over 40,000 seconds. An affinity turns part of a current to light |
| `ManaGlow` | Of gathered mana m, m / (1 + m / 600) is seen. The rest leaves in a form nobody sees |
| `HeatEngine` | Heat falling from a to b does at most a − b − 256 ln(a / b) of work. Lifting it back takes at least as much |
| `Energy.SIGNAL` | A redstone signal of strength 15 takes 0.1 mana a tick, from mana or from heat |
| `HotMetal` | Metal has its own heat capacity and shares heat with all its neighbours |
| `Conduit` | Mana that flows through something leaves heat there: the flow squared times its resistance |
| `HeldMana` | Of m mana in a body, m / 40,000 × (1 + (m / 2,000)²) leaves in a second, half as light and half as heat |
| `Reflected` | Mana that does not suit its caster is thrown back: half warms the body while it has room, the rest runs off |

Energy that finds nothing to do becomes loose mana. Sudden energy spills where it was sent. The
reserve of a lasting force, a barrier or a counterfield stays with the caster or device that
feeds it and spills there when it ends. Time costs mana only where a spell waits,
holds something in place that gives nothing off, or states a `VM_DURATION`.

### What a cast passes through

Ian's decision, 24 December 2026: players choose for good between fingers, a hand, a staff and
an orb, and every advantage follows the unified physics. One law, `Conduit`, covers all four.

- **Loss:** m mana in t ticks through resistance R leaves m² R / t heat. A cast takes the time
  its conduit needs to stay below the heat that hurts, so large spells take longer. The heat is
  paid from the working of the spell. Only a loss beyond that costs extra.
- **Resistance** is length over cross-section, divided by how open the material is. Flesh is
  the unit, metal of openness 1 conducts eight times better.
- **Settling:** a channel has to swing in before it carries anything, for a time that grows
  with the square root of the room in it.
- **Finger:** an eighth of a hand across. Settles in 7 ticks, overheats soon. A ring is a second
  path beside it, as good as its metal.
- **Hand:** 20 ticks. Threads in gloves are a second path, and leather keeps their heat off the skin.
- **Staff:** 28 ticks. It is long, so thin or poor metal is worse than a hand, but it is away from
  the skin and may get hot up to where its wood chars.
- **Orb:** as long to settle. The mana in it is already outside the body and passes no hand.

The heat stays where it was lost. A staff that just cast a great spell is warm metal like any other.
Scrolls, tablets, relays and rituals carry their mana themselves. The amounts are provisional.

### Mana in a body

Ian's decisions, 24 December 2026: "There should be a physical reason for a max mana, no soft
lock", then "do opus pick of radiation and burn off", and "mix" for what a cast outside the
caster's nature costs on top.

- **Held mana** leaves by `HeldMana`, solved exactly for each second, only while the player is in
  the world. About 54 a minute at 5,000, 50 a second at 20,000. After an hour at most about 4,500 is
  left. The number in the code that is still called a maximum only rejects damaged saves.
- **Light:** half of what left in the last second lights the block the player stands in, by the
  lamp law of `ManaLight`. Below about 200 mana nothing shows.
- **Heat:** the other half stays in the body. It holds 60 unharmed, ten times a hand, and gives off
  1 a second in air and 10 in water. Beyond 60 it burns at 2.56 heat for a point of health.
- **Off-element casts:** a price at efficiency e has 1 − e of itself on top of what the spell needs.
  That part is thrown back like a wave at a change of medium: half into the body while there is
  room, the rest off the caster as loose mana. So it never burns anybody, and nothing vanishes.
  What the hand lost already is not counted again. A cast that is called off returns whole. In a
  broken spell the thrown-back mana spills with everything else, less the heat.
- **Hot hands:** finger and hand share the heat of the body, so a hot caster is slow with large
  spells until they cool. A staff is not part of the body. A relay has none, so all of it runs off.

Arcane is unpolarized, so its overlap with other elements varies with how close their bands sit, roughly 45 to 58 percent. The extra part of the price comes back.

### Looks follow the physics

Ian's rule, 23 December 2026: "the looks of a spell should be somewhat physics based" and
"whatever the physics say". On a heavier earth spell: "this should really be decided by
physics so if you're changing the spell to do this great if you are hard coding it no
that's bad" (spelling tidied).

- Size, speed, brightness, timing and wear come from what the simulation knows: mass,
  energy, speed, temperature, mana, field strength. A number picked per element because it
  looks good is not enough.
- To make an effect look bigger, change what the spell does and let mana pay for it. The
  drawing then follows.
- Whether something can be seen follows from what it gives off, not from who owns it. Exact
  numbers belong to instruments and the owner's own interface.
- Sound follows too. Sound power goes with the energy, and pressure, which is what a volume
  sets, with its root: `Strike.loudness(E) = min(2, √(E / 96))`, times the share of its energy
  that such an event turns into sound. A power 4 bolt, 96 mana, is the measure.
- What stays styling, such as line width or the character of an element's ink, is listed as
  styling with a reason.

### What a strike does

Ian's decision, 23 December 2026: "yes, for all attack spells, let the physics decide". One
law, `Strike`, serves every element, the library, the older engine, relays and tablets.

- **Paid:** 6 P² mana of energy for power P, one for one. Discounts, reagents and
  companion modifiers do not touch it. Affinity still multiplies the price.
- **Harm:** what a body takes up, one health for 2.56 mana. That is what gravity gives a
  player over the one block of fall that costs a point.
- **Push:** `16 m v²`, the motion law. Thrown matter and the body go on together. What
  that loses hurts, the rest moves.
- **Heat and cold:** half at once, half over time as burning or slowing. A hold of level
  III costs 1.92 mana a second.
- **Lost:** a discharge heats the air, light is thrown back, sound spreads, gas goes past,
  a blast gives half the other way.
- **Shared:** an area gives each body its part. A blast thins with the square of the
  distance beyond a block. The parts never add up to more than what was paid.
- **On the way:** an eighth of a block of matter for each unit of power, with the density of
  its element. Its energy gives its speed. Nothing passes 3.8 blocks per tick, so a light
  spell with energy to spare lifts more.

Provisional numbers: the energy at power 1, the resistance of air, the spread of
sound, the price of a hold. Void, space, dark and time change a place
instead of hitting. The Master Book computes its table from the law.

### What a barrier holds

Ian's decision, 23 December 2026, as part of the same rule. A barrier is a pool of energy
around the caster.

- **Paid:** 6 P² mana for power P, one for one, like a strike. No discount reaches it.
- **Stops:** one health of harm for 2.56 mana. So a barrier stops exactly the bolt that cost
  the same energy, if all of that bolt arrives.
- **Ends** when the pool is empty or its time is over. What is left then is loose mana around the wearer,
  also when milk or death ends it.
- **Looks:** brightness comes from the energy in it, thickness and holes from the share
  that is left.
- Another barrier adds its pool. There is no percentage resistance any more.

### What movement costs

Ian's decision, 23 December 2026: "yes movement spells follow the physics too". Every spell
that speeds a body up pays for the motion it adds, `16 m v²`, one mana for one. No discount
reaches that part.

- **Pushing yourself:** power is the speed from rest, so it costs 16 P². Someone who already
  runs that way gains less speed from the same energy.
- **Free forces** (`VM_IMPULSE`, `VM_ACCELERATION`, `VM_MOVE_TOWARD`, `VM_FOLLOW_PATH`,
  `VM_KEEP_DISTANCE`): their first number is the energy they may spend and the price. It is
  used up by motion they add, tick by tick, and the force ends with it. Loops, branches and
  several targets share what the circle declared. What is not needed becomes loose mana.
- **Friction and weight** are paid for because they take motion away that the force has to
  put back. Dragging something over ground costs more than through air. One block up costs
  a player 2.56 mana.
- **Slowing down is free**, because a body that is braked gives motion up. That covers
  Featherfall and `VM_DAMPING`. They keep a small price for the working itself.
- **Force, Thrust, Gravity, Drive and Capture** already followed this law. Lift spends one
  heat for two ticks of rising, about four times the energy the rise takes.
- <a id="forces-that-last-on-a-body"></a>**Forces that last on a body** (`BodyForce`, 25 December 2026):
  - **Slow** brakes motion along the ground with 0.096 mana a tick. Walking is slowed by about 55 percent. Heavy bodies
    and hard pushes hardly notice. What it brakes is heat in the ground.
  - **Featherfall** thickens the air to six times its drag. A fall settles near half a block a tick, which does no harm. It
    needs a few blocks of way, so casting it just above the ground no longer saves anybody.
  - **Lift** bears the body's weight and works at the rate its heat pays for, so twice the mass rises half as fast.
- **Teleport** gives no motion. It stops the caster and pays the spatial price.
- **A push inside an attack** is part of the strike's own energy and is not charged again.

### Current, time and strain

Three laws of the [beta](BETA_PHYSICS.md) let old things meet in new ways. None of them names a device.

- **Current** runs from one block through everything connected that conducts, down to the earth. A pond, wet ground or a
  copper line changes a lightning spell only by lying in its way.
- **Local time** hurries or slows whatever is inside a field. A thing keeps its own speed, and its energy with it. Mana and
  heat from outside keep the time of the world, so a hurried source gives nothing free.
- **Strain** builds where heat, mana or a blow presses on one side of a block. Too much leaves cracks that stay and add up.
  Water on hot stone needs no rule of its own.

Mana that flows bare and dense also throws bolts and bends space, and a circle cut into the ground at a great size carries
more of it. See [dense and flowing mana](BETA_PHYSICS.md#dense-and-flowing-mana). Nothing there is scripted: a column with a
storm around it is what several hundred thousand mana does on its way up.

### One mountainside or thirty scrolls

Imagine a circle large enough to cover a mountainside. One section gathers
mana, another regulates the flow and a third distributes it. Zoom in on the
regulator and it is a complete circle containing smaller circles of its own.
Repeat as deeply as the available space, energy and simulation budgets allow.
Every stroke needs room. Drawing a tiny symbol for a complex regulator does
not make its machinery disappear.

Now imagine a player discovers how to make two inscriptions communicate.
They copy the regulator onto a scroll and connect its final sigil to a mark
where the regulator used to sit in the parent circle. They supply its inputs
through real paths or local sources. The parent receives the result through
the mark. Repeat across roughly **30 sheets of paper** and the same spell
can fit on a desk. The complexity still exists, spread across the sheets.
Thirty is an example, never a special item count or recipe.

Let players invent the link from ordinary operations. A signal can tell a
distant gate to open. Moving energy through the link requires a separate
account of where the energy goes. Distance, delay, capacity, loss and
interference follow the chosen mechanism. Any actual folding of space pays
the full spatial cost. A player could instead run a physical connection
between pages and accept the delay.

Make the arrangement legible. A pulse leaves the last sigil on one page and
arrives at the matching mark on another. A starved branch dims. Removing the
regulator sheet interrupts its contribution. A player can follow those cues,
replace the missing part and improve the design without an intent prompt.
The [acceptance tests](NEXT_ROADMAP_GATES.md#composition-and-discovery-trials)
cover both forms of the spell.

Both forms work today. [Circles nest](../ROADMAP.md#circles-inside-circles) until
their strokes become too fine to draw, and a smelting spell runs on
[thirty pages](../ROADMAP.md#more-pages) joined only by copper. Heat that arrives
on a block cannot leave until the next tick, so every page adds real delay. Take
one page away and only its branch goes cold.

## Current implementation

### Development status

Research removal and first-join notes are in the development source. The
Master Book opens with `/vectorregnum master` for operators at level 2 or
higher. Each page requires a fresh permission check. The second edition
combines live casting policy and command usage with exact editable library
sequences, typed parameters, the generated energy opcode reference, affinity tables,
recipes and explanatory chapters. Generated coverage is not a guarantee
that the book explains every emergent failure or third-party integration.

The one spatial operation is Teleport. Its surcharge is 2,500 mana plus
75 per started block after discounts, multiplied by the radius it is spread over.
Holding it takes the same work again every 400 ticks. See [held openings](#a-held-opening). This provisional rule puts even a
minimal jump above half a full reserve once ordinary costs are included.
Revisit balance after survival trials. A split ritual can fund one jump of
its leader. Multiple jumps in one cast stay disabled.

#### A held opening

Ian, 25 December 2026: "why cant they just make a tp spell then make it go over an area
then mentain it boom thats a portal". So a portal is no spell of its own:

- `SET_RADIUS` before Teleport spreads the same bend over an area. It takes along
  everything in that ball, once.
- `SET_DURATION` as well holds the bend. Duration alone changes nothing for one body.
- `AT_PLACE x y z` names where it leads in the same world, at any distance. The place is
  loaded for the cast and while the opening stands.

Space is flat inside the ball and outside it, so the work sits in the rim and along the
way between the ends: `(2,500 + 75 · blocks) · radius` (`SpatialOpening`). A bend springs
back in 400 ticks, so holding it for `t` ticks takes `t / 400` of that again. All of it is paid
first. The holding part gets loose at both ends while the opening stands. Both ends are
the surface of one ball: a body goes straight on, keeps its speed and leaves on the far side.
Anybody and anything can pass, both ways. Whoever comes out higher takes that energy from
the mana that holds it, 2.56 mana a block for a player, so it shuts sooner.

**One world.** The work goes into bending the distance between two places. Two worlds have
no distance between them, so there is nothing to bend. That is the rule. Crossing worlds is
also simply not built.

### Light and materials

A dedicated `VM_BEAM 40 → EXECUTE` circuit sends light along the caster's
aim. On installed media the beam leaves vertically above the installation.
Pay before release. Each emitted unit costs one mana, which covers the light
for as long as it lasts, in addition to ordinary overhead. The quoted total
includes caster modifiers and upkeep.
The solver traces up to 24 blocks and 64 boundary steps.
Entering air consumes one unit. Glass, ordinary ice and water consume two;
refraction changes direction at the interface. The indices are 1 for air,
4/3 for water, 1.31 for ordinary, frosted or conjured ice, and 1.5 for
clear or dyed glass. Packed ice and blue ice are opaque. Iron, gold and total internal
reflection redirect a ray for three units. Ordinary solids and tinted glass
stop it. Unavailable or protected routes cannot report hidden samples.
The solid block that stops the beam keeps part of it as heat, by how dark it
is on a map: black concrete 87 of 97 units, copper 41, snow none. The rest
scatters, and a free permitted endpoint lights for ten ticks per scattered
unit (1,200 max).

Horizontal comparison: start in cell 1; place full glass blocks at 3 and 4,
a white stop such as snow or quartz at 6. Air at 2, glass twice and air at 5 cost 1 + 2 + 2 + 1.
The plain pair leaves 34 of 40. Each stained block instead passes three
quarters of the post-entry energy, rounded down. The sequence is 39, 27,
18, 17, leaving a 170-tick light rather than 340. Neither loss is reclaimed.
Try an angled water interface or a gold reflector next.

A dry pane uses its connected collision boxes rather than occupying the
whole cell. A ray crossing its open side pays for air. Crossing glass pays
the glass fee instead (plus filtering for stained panes). A positive-length
path along a face counts; a single grazing point does not. These thin plates
do not model lateral refraction offset. Waterlogged panes remain opaque.
Only a free air endpoint may receive a lamp.

For a thermal light source, compare `VM_HEAT 40 → VM_RADIATE 40 → EXECUTE`
with `VM_HEAT 40 → VM_RADIATE 40 → VM_COLLIMATE 1 → EXECUTE` on fresh copper.
The first powers local light. The second sends the extracted energy outward
along the exposed face normal (up from a relay), with no second lamp. One
Collimate follows all unguarded radiation steps; do not combine it with a
separate Beam. The shared budget is capped at 120. With no surplus, a valid
cast pays but stays dark. A denied route refunds rather than publishing
heat. A single cosmetic `VM_CONTOUR telegraph`, `ward` or `illusion` may
follow the energy instructions immediately before Execute. It appears on
successful settlement. Arbitrary mutable native or semantic effects may not
ride on a thermal plan that could still fail.

### Field trials

Aim at a solid support. Center the experiment on one selected body with
`VM_BODY 3 → VM_ANCHOR 1 → VM_FIELD_RADIUS 8 → VM_AXIS 2 → VM_THRUST 40 → EXECUTE`.
A second caster can target the same body with axis 1. Both pay. When both
directions, strengths, positions and radii match except for sign, their net
push cancels. A shorter radius weakens sooner, so the counterspell need not
be perfectly balanced. This is force cancellation, not a universal dispel.

A counterspell does not have to select the body. A shaped Thrust is carried by
mana, so any shaped Thrust that drives the mana the other way at the body's
centre takes away that much of the push. `VM_BODY 4` selects nobody and leaves
only the mana:
`VM_BODY 4 → VM_ANCHOR 1 → VM_FIELD_RADIUS 8 → VM_FIELD_PROFILE 3 → VM_AXIS 1 → VM_THRUST 40 → EXECUTE`
stops shaped lifts within eight blocks of its support. The rules:

- It takes away at most the push that is there. It never moves a body it did not
  select, and a flow across the push does nothing.
- It pays from its own prepaid work, never less than the work the push would have
  done. A third field along the push can hold it off and pays for that too.
- All fields and bodies settle from the same tick, so casting order never decides.
- Gravity, single impulses and unshaped Thrust are not carried by a field and pass.
- The caster needs permission for the support and for the body. Without PvP or
  friendly fire, another player's own lift is left alone.

A single radius from 1 to 8 costs its square in base mana. It creates a
linearly fading footprint centered on the support's top face by default.
For a different profile, add one `VM_FIELD_PROFILE` after the radius.
Mode 1 is linear. Mode 2 squares the remaining linear strength. Mode 3
is uniform up to the rim. At half radius these give 50%, 25% and 100%;
all are zero outside. A profile adds its mode number to the base price.
It never enlarges the initial budget for mechanical work. There is no
area-wide target acquisition. Shaped pulses start together on the tick after
release. Previously authored unshaped forces keep their immediate first pulse.
Each contribution has its own lifetime, prepaid budget, target and permission
checks. At most four continuing forces per caster and 128 server-wide are
admitted. Rights lost by one player do not let them borrow another's permission.

After eight paid successful personal survival casts, **J** toggles innate
sight. Relays, retries, rejected casts and creative mode do not teach it.
Up to eight visible fields within 24 blocks refresh every five ticks. Only
permitted, visible influences contribute to an observer's interference cue.
The nearest 32 candidates are checked in bounded order. For shaped fields
both the anchor and affected body must be visible. Brightness reflects local
requested thrust before work limits, not the final motion. Interference
compares the fraction of each receiving sphere covered by the other; a
small field inside a larger one need not cancel both equally.
A Thaumometer offers beginners only a private yes/no reading within eight
blocks, not an exact location.

### Sharing an experiment

- **Clues.** Look at a villager librarian, cleric or cartographer within five
  blocks and use `/vectorregnum lesson ask`. Try `lesson inspect` at an ordinary
  bookshelf or occupied chiseled shelf. Neither path reads another player's
  books, enrolls you or grants a spell. Clues also work at player-built shelves.
- **Lessons.** `/vectorregnum lesson begin` opts into four optional comparisons.
  Change heat input, link direction, light budget or motion axis across two
  paid personal settlements. Heating needs an actual rise at the focus,
  routing needs nonzero transfer, and lighting needs a placed lamp. When
  several competing steps make the cause ambiguous the trial will not
  count. For motion, start from rest and try `VM_AXIS 6 → VM_FORCE 36`
  and then axis 2. Each cast must actually change your own velocity along
  that axis. A capped no-op, another body or a later combined field does not
  count. The lesson does not require measuring your final landing distance.
  Inspect `/vectorregnum lesson` for a question
  to copy and share. There is no reward that bypasses casting rules.
- **Peer teaching.** The learner runs `/vectorregnum lesson listen` for
  one private clue within 600 ticks; `lesson listen stop` revokes permission.
  An enrolled teacher aims at the nearby learner within five blocks and
  runs `lesson show`. It passes a fixed clue, not the teacher's design or
  progress, and never enrolls the recipient.
- **Transfer.** Use `/vectorregnum journal record` on one blank Book and Quill.
  Write on page one, preserve the ordered design pages and hand the book to
  another player. `journal inspect [page]` previews up to eight clockwise
  ring/slot entries privately without importing the design. It shows known
  sigil types and withholds free-form text, notes and parameter values.
  `journal compare [page]` aligns the journal with the current draft by
  ring and slot. It reports counts and up to eight changed positions per
  page, without revealing values or writing either copy. Added positions
  belong to the draft and removed positions only to the journal.
  `journal study` reads the held journal, signed or unsigned.
  `journal desk` reads the copy on a nearby lectern; `journal desk held` uses
  your book at that workstation. An import is an independent, undoable draft.
  A journal holds at most 48 design pages. Corrupt or oversized designs fail
  without replacing a draft. A journal cannot cast or grant mana.
- **Bound examples.** Use the grimoire's copy ribbon on an unused bound scroll or a
  spellbook. `library cast <id>` needs the matching typed plan in your draft;
  names alone do not supply it. `circle cast` runs your revision. Only an
  operator player can use `library template <id>` to install an example.
- **Combinations.** Build typed `VM_SEM_*` operations in one semantic circle.
  For example, follow `VM_SEM_CREATE_FORM ice barrier 5 120` with
  `VM_SEM_RENDER telegraph` and `EXECUTE`. A temporary shape requires the
  whole permitted volume to be empty. The legacy fifth parameter of
  `VM_CREATE_FORM` must be `false`; a saved `true` value remains readable,
  but cannot be cast for permanent stone.
- **Several effects in one circle.** Ian, 25 December 2026: "remember this should all
  be physics based this should be possible". Any effects may share a circle. They act
  in drawn order, and selection, shape, power and repeats may change between them.
  While nothing has happened, a refusal refunds the whole cast. What has happened is
  not taken back, so from then on an effect that finds nothing misses, is paid for and
  leaves its energy as loose mana. The energy sigils of a circle form one route, which
  acts where its last sigil is drawn. What remains are limits of the page and of the
  simulation: one jump a circle, 16 actions, 64 semantic sigils, 1,200 ticks of waits
  and a bound on block reads. Pulse, Counterfield, Exposed Link, Mana Coupling, Beam
  and Press still need their own circle. Jumps, loops and other positional VM
  instructions stay on stack pages.

### Rebuilding a library design

A voluntary loan is enough: hold the bound book, copy it in the grimoire, then
cast the new draft with `/vectorregnum circle cast`. The loan itself never
supplies the mana or accumulates activations when the independent draft is
cast. Copying is not equivalent to receiving a permanent unlock.

For a detection experiment, put an opaque wall between a visible creature
and the caster. Life Sense should not show the blocked target. Redstone
Oracle examines at most 32 nearby hostile candidates and signals only
when at least one is visible, in range and permitted. Hidden creatures
cannot be detected by watching its public output. Harvest Cycle checks a
bounded area around the caster for permitted mature crops; unlike Excavate
it does not require looking at a block.

### Payment and installation boundaries

A book or scroll must match its physical item and have a ready, intact
payload. Tablet and engraving activation checks the original block entity,
reach and permissions before use and during VM wind-up. Replacing the tablet
or losing permission aborts pending work. A settled field keeps checking
the original carving and caster permissions, but not the distance to click
the block. Replacing even an identical carving ends the prior field without
refunding work already delivered.

Redstone and remote requests refer to the original relay and program.
Reprogramming or replacing it drops stale queued requests before charging,
refunds pending work and stops future pulses of a settled field. This does
not erase the trigger cooldown or previously delivered work. External data
frames instead address a current endpoint; even rejection diagnostics require
a matching configured owner. Automation does not grant practice.

Aimed energy and spatial casts inspect only the loaded route to the first
surface. An unavailable section or its required outline neighbors cannot be
treated as empty air. A loaded near wall still works when distant columns
behind it are missing.
A typed authored quote uses the design name and the same affinity as execution;
legacy quotes use the compatibility context. Free casts of energy or spatial
circuits are refused, and so are replicated ritual copies. A split ritual
accepts them: one execution settles every share in the tick it happens. The
proposal is checked by the same rule as the start, before anyone sets
resources aside. Every contributor still gives bounded, explicit consent.
A bare console command cannot select the first connected player to approve
a ritual, spend mana or change a draft. A player command must refer to a
current login in the actual command dimension. A detached old login cannot
supply another player's permission by retaining the same UUID.

For a physical crystal or reservoir, ordinary hand use checks the current
player, device, world, reach and spawn protection. This covers drawing and tuning,
using a capacity shard at a crystal, and inspecting storage. An attuned
source can still supply mana beyond click range, but a current permission denial,
unloaded source or dimension change stops remote pulls. These checks do
not assign owners to passive conduits or suppress comparator output.

### Observation tools

| Tool | What to try |
|---|---|
| Mana Meter | Use in air for your reserve or aim at a visible permitted reservoir. Sample again with the same meter after 1–1,200 server ticks for signed net change and average per game second. Same-tick samples report the change without a rate. Personal and reservoir baselines are separate. |
| Resonance Lens | Compare heat throughput, light response and openness to mana on the first visible permitted surface. |
| Elemental Prism | Hold the prism in your main hand. Leave the other empty for a valid draft or hold a bound book or scroll to identify its elements. No cast is made. |
| Recording Crystal | Crouch and use after a terminal cast, then use normally to replay the private Ponder trace. The session keeps at most 64 steps and eight cues each. The crystal carries only a public marker. Sorting keeps the link; a new crystal or another holder cannot read it. An exact duplicate is an alias only in the original live session. Logout clears the clip. |
| Experimental platform | Use a copper block as a pad. Aim at it or a sample on top, use `/vectorregnum experiment mark`, change one variable, then `experiment compare` on the same face within 1,200 ticks. Compare reports signed net heat per simulated second when time has passed. It distinguishes no net change from no elapsed time. The baseline is private; `experiment clear` removes it. |

To measure a supply, read one reservoir, let it charge, then read that same
reservoir again. If it rises from 12 to 30 μ in 60 ticks, the net rate is
(30 − 12) × 20 / 60 = +6 μ/s. A draw between readings reduces that figure.
A zero net change does not prove the source was idle. The meter never draws
mana, even while sneaking. A refused read, another reservoir, a replacement
at the same position or a new session starts a fresh comparison. No reading
is written to the item or shared with another holder.

### Motion and force

Try catching a fall over an amethyst block. Aim at the block and finish
`VM_CAPTURE 100 → VM_INSULATE 200 → EXECUTE` before landing. A body of mass
one falling at two blocks per tick stops and deposits 48 heat. From ambient,
the crystal now reads 304. Cast `VM_AXIS 2 → VM_DRIVE 48 → EXECUTE` on it
from rest. The crystal returns to 256 and you rise at 1.5 blocks per tick
before ordinary gravity and collisions. Capture that motion again and only
27 units return. Other permitted solid blocks work too. Heat stays at the
site and follows the same rules as heat from mana.

| Sigil | Amount | Effect |
|---|---|---|
| `VM_BODY` | 1–3 | Choose once before applying motion. Use 1 for self, 2 for a living target in sight or 3 for the nearest living body in the two blocks above the focus or installation. Default self. |
| `VM_AXIS` | 1–9 | Down, up, north, south, west, east, aim, pull or repel in that order. Change axes between steps. |
| `VM_ANCHOR` | 1 | Send recoil into a permitted solid. Place before the first motion change. Installed circles already have a support. |
| `VM_FORCE` | 1–150 | Deliver up to this many hundredths of a momentum unit. Default direction follows aim. |
| `VM_SPIN` | 1–360 | Rotate relative velocity in degrees about the axis by the right-hand rule. A stationary pair stays still. |
| `VM_DRAG` | 1–100 | Remove this percentage of relative speed. |
| `VM_CAPTURE` | 1–100 | Apply drag and turn all the lost kinetic energy into heat, in whole units. Overflow dissipates. |
| `VM_DRIVE` | 1–256 | Spend up to this much heat above ambient at 75% efficiency. Maximum impulse 1.5. Round the charge up with a minimum of one for a change. |
| `VM_THRUST` | 1–100 | Apply 0.08 momentum per tick for the stated number of ticks. |
| `VM_GRAVITY` | 1–100 | Apply 0.08 acceleration per tick before work limits. Defaults upward to counter ordinary falling. |

A free target pushes back on the caster. The two bodies receive equal and
opposite momentum. Pull and repel use the caster as their center. For a
self-cast or anchored target they use the aimed focus. The spell field takes
the reaction for a self-cast without a physical anchor. Cyan strands taper
along the velocity change. A gold trail marks thermal conversion. Trails
describe the net impulse at release, so opposing steps can cancel.

Use standing width squared times height divided by 0.648, multiply by one
plus knockback resistance and clamp to 0.25–4 for mass. Both bodies count
toward the energy bill at 16 times mass times speed squared each. Speed is
in blocks per tick. Inputs above 3.8 fail. An impulse that would cross that
limit on either body skips both changes. Braking scales accumulated fall
distance by the square of the fraction of downward speed left.

Force reserves its amount in work units. Sustained operations reserve three
per tick and spend only on kinetic gains. Put one sustained operation last
among motion steps. Its direction locks on release. The first tick counts.
The budget, duration, support, loaded chunks, owner and target eligibility
limit further pulses. Four can run per caster and 128 across the server.
No force resumes after shutdown. Existing velocity follows vanilla physics.
The older stack-based VM physics commands retain their original semantics.

Hand casts use a 24-block sight ray. Installed circles can select self or
the platform occupant within three blocks of the device. The caster must
stay within 24 blocks of the body. PvP, friendly fire and line of
sight still apply. Attach redstone power at the side of a relay on a solid.
Try `VM_HEAT 32 → VM_BODY 3 → VM_AXIS 2 → VM_DRIVE 16 → VM_INSULATE 100 → EXECUTE`.
At rest a pig rises and 16 surplus units remain on the support. An empty
platform refunds the cast. Heat, targeting and motion share one settlement.

### Thermal engine in development

A hand cast uses the solid surface in sight at execution, within 24 blocks.
An installation uses its support block. Energy steps settle in order after
ordinary instructions, up to 64 steps per cast. Paid individual casts can
use them, and so can a split ritual. Free casts and replicated copies cannot.
Each cast reserves its full
quote even if a condition skips an operation. An explicit element sets affinity.
Otherwise the first heat or pump operation selects fire or ice respectively.
Other circles default to arcane. Routine thermal receipts stay out of chat.

| Sigil | Parameter | Effect |
|---|---|---|
| `VM_CHANNEL_WIDTH` | 1–8 | Narrow the shared transfer limit for this cast to 16 units per notch. Use once before the first transfer. |
| `VM_LINK` | 1–6 | Start at the focus and select down (1, default), up (2), north (3), south (4), west (5) or east (6). |
| `VM_SPAN` | 1–8 | Set the length of the current leg. Defaults to one. A new `VM_LINK` keeps this length. |
| `VM_TURN` | 1–6 | Keep the route so far and start a one-block leg in the selected direction. |
| `VM_HEAT` | 1–256 | Convert mana into heat. Excess escapes above 1,024. |
| `VM_CONDUCT` | 1–256 | Move up to this much heat between the target and the selected endpoint, capped at half the initial difference. |
| `VM_PUMP` | 1–256 | Force heat into the selected endpoint. Every four units moved, rounded up, add one unit of waste heat there. |
| `VM_INSULATE` | 1–1,200 ticks | Suspend ambient exchange on the target. |
| `VM_BELOW` | 1–1,024 | Run the next energy operation if the target is strictly colder. Consecutive tests must all pass. |
| `VM_ABOVE` | 1–1,024 | Run the next energy operation if the focus is strictly hotter than the threshold. |
| `VM_RADIATE` | 1–120 | Spend surplus heat for ten ticks of light per unit on the exposed face or above the installation. |
| `VM_LIFT` | 1–60 | Spend surplus heat on lifting the caster, by the work in that heat. Installed lift requires the caster within two blocks. |

Light and lift draw from the same surplus above 256. Each output limit
applies across the whole cast. For example, start at ambient and execute
`HEAT 30 → RADIATE 25 → LIFT 20`. Light lasts 250 ticks. Only five units
remain for lift, so it lasts ten ticks. Reverse the outputs to get 40 ticks
of lift and 100 ticks of light. End both circles with `EXECUTE`.

Width 3 sets a 48-unit limit for the entire cast. Sending 16 units east
leaves at most 32 units for a westward path, even if the next transfer
is in the opposite direction. A lower material limit still wins. Explicit
width adds one base mana per notch; omitting it keeps the old limits and
price. The grimoire previews capacity, not measured transfer. World-space
arrow direction follows actual net flow.

Declare width, radius, profile and collimation on a single path. A jump or
iterator cannot skip or repeat these modifiers; a forked program cannot
include them. Unrelated branches are still allowed. A thermal threshold
can still guard a transfer downstream of an unconditionally declared width.

Each block has one transfer limit per cast. Switching sides never resets it.
The focus shares its limit across all six directions. The entire path spends
the amount sent against each block’s remaining throughput, even if the next
transfer uses a shorter stretch of the same path. A skipped transfer leaves its path
untouched. If any attempted transfer fails permission or block checks, none
of the heat changes settle.

Place iron west of copper and oak planks east of it, all at ambient. Aim at
the copper and cast `VM_HEAT 200 → VM_LINK 5 → VM_CONDUCT 128 → VM_LINK 6 →
VM_CONDUCT 128 → EXECUTE`. The iron gains 64, the wood gains 8 and the
copper keeps 128. Each visible branch represents the net change on that side.
A stronger flow draws a thicker, higher arc. Sparks mark the receiving end.

Try four copper blocks in a straight row from west to east, all at ambient.
On the west end, cast `VM_HEAT 256 → VM_LINK 6 → VM_SPAN 3 → VM_CONDUCT 128 →
EXECUTE`. The first block sends 128 units. The next keeps 16 and passes
112 along. The third keeps 14, leaving 98 for the last block. Each intermediate
block absorbs one eighth of what arrives, rounded down, up to its free space.
Reverse the temperature gradient and the same rule applies in reverse order.
Pump waste arrives at the endpoint. Each span instruction costs one extra base
mana per block beyond the first, before modifiers and ordinary overhead.

For a bend, place gold east of the focus and copper south of the gold.
Cast `VM_HEAT 256 → VM_LINK 6 → VM_TURN 4 → VM_CONDUCT 128 → EXECUTE`.
The gold keeps 4 and delivers 124. Replace it with copper and the corner
keeps 16. Gold retains one thirty-second of passing heat, rounded down.
A turn adds one base mana. Routes can travel at most eight blocks in total.
A loop within a single path rejects the cast. Separate transfers can cross
or reverse. They share a maximum of 48 distinct blocks beyond the focus.

The whole path must be loaded, solid and permitted. A gap refunds the cast.
Obsidian blocks transfer and still counts as a valid path. Pulses advance one
block every four ticks. The heat itself settles in one transaction.

| Material | Transfer limit per cast | Hold granted to a neighboring block |
|---|---:|---:|
| Copper in any full-block form, or a gold block | 128 | — |
| Netherite block | 96 | 15 seconds |
| Iron block | 64 | — |
| Diamond block | 48 | 10 seconds |
| Logs or planks | 8 | — |
| Obsidian | 0 | 5 seconds |
| Wool, snow block or hay bale | 2 | — |
| Other eligible solids | 24 | — |

Block tags under `vector_regnum:made_of/` decide the row. A datapack can add to them.

### Measuring heat and warming a room

Crouch and use an amethyst shard on a permitted block. Aim into open air to
sample the air at eye level. A temporary dial shows cold on the left and heat
on the right when facing a wall. The top notch is ambient (256). The inner
marks on either side show freezing (160), melting (352), cooking (512) and
boiling (640). The two halves use different scales. The shard is reusable.

Each uninsulated site drifts one unit toward ambient every second. About
every five seconds, neighboring sites exchange up to half the difference.
Two solids exchange at most one sixteenth of the weaker throughput, rounded
up. Warm air rises and cold air sinks. When air participates, heat can move
16 units upward, four sideways or one downward, subject to solid throughput.
Obsidian blocks diffusion. Water on any face, or rain on an open top, takes
heat like a solid neighbor that never warms up: 8 units a visit from copper,
2 from stone and 1 from wool. A plate at 512 or hotter steams.
Use an exposed plate to warm air above it. A relay
on top covers the plate, so route heat to an exposed surface beside it.

Each dimension schedules up to 4,096 sites, processing at most 48 per tick.
Temperature belongs to the position and block ID. A new material reads as
ambient. Same-kind replacement between visits can retain residual heat.
Site owners and scheduled visits persist with the world. Unloaded chunks
are never requested. Unavailable owners, different owners on two active
sites, failed permissions and insulation prevent passive transfer. Explicit
permitted casts can share heat. Ambient drift continues while unattended.
Older sites without owner data drift until touched by a new cast.

### Heat acting on items

Drop one raw iron onto a solid block and let it settle. Aim at the block
and cast `VM_HEAT 256 → EXECUTE`. At ambient the block reaches 512 units.
The iron becomes an ingot and the block retains 312 units. Try sand on a
fresh surface. The same circle produces glass.

The server checks each block that gained heat, including conductors and
endpoints, after light and lift have drawn their shares. The surface must
reach 512 with air above it. A smelting recipe consumes one surplus unit per
cooking tick. The server replaces the drop in place on commit. There is no
furnace XP. An invalid sample leaves the heat in the block.

Use a single plain item dropped by the caster, or by the owner of a linked relay. Stacks, customized items,
multiple drops, pickup reservations for other players, occupied surfaces,
more than eight nearby entities in the sample area and recipes that leave
containers behind prevent conversion. Stored heat alone never triggers a
reaction. A later cast must raise the temperature again.

### Thermal containment

If a block ends a cast farther from ambient after cooking, each neighboring
obsidian face gives it five seconds of protection against ambient exchange
and passive diffusion. Diamond and netherite contribute ten and fifteen seconds.
Add the faces up to thirty seconds. The longer of this and existing insulation wins. Removing a wall affects future charges. The current
hold runs to its deadline. Cooling a block earns the same protection.

For a remote furnace experiment, run three copper blocks west to east.
Put a relay on the west block and obsidian beside the east block. Drop one
raw gold on the east block. As the same caster, run `VM_HEAT 128 → VM_LINK 6 →
VM_SPAN 2 → VM_PUMP 128 → EXECUTE` twice within five seconds. Each pulse
sends 112 heat through the middle block and adds 32 pump waste at the far
end. The east block reaches 400, then 544. Making the ingot leaves 344.

### Powered experiments

Program a relay with the current circle using `/vectorregnum automation program <x> <y> <z>`.
Set `/vectorregnum automation rule while_high <x> <y> <z> 1 <cooldown>`
and supply redstone. Use `/vectorregnum automation inspect <x> <y> <z>` to read
the last pre-cast support temperature in `thermal.heat`. Detailed diagnostics
are private to the current owner or operator, subject to present world
permissions. The comparator remains public and mirrors the last
reported input power, not a success flag.
A relay linked to a crystal or reservoir runs without its owner. Otherwise
the owner must be alive, online and in the same dimension. See
[linked relays](../ROADMAP.md#linked-relays). Cutting power stops new pulses. Each pulse needs mana.

**Refrigerator.** Place three copper blocks in an east-west row. Put the
relay on the middle block and contain one source of water on the west
block. Keep the east block free to receive heat. Set cooldown to 30 ticks.

`VM_LINK 6 → VM_ABOVE 156 → VM_PUMP 80 → VM_LINK 5 → VM_CONDUCT 48 → EXECUTE`

The pump moves heat east and adds waste there. The west plate shares its
heat with the chilled middle block. From ambient, the third pulse freezes
the source. Removing the sink rejects a requested transfer. A full sink
stalls pumping until it cools. The threshold lets the relay skip the pump
while the focus is cold.

**Thermostat.** Put the relay on exposed copper and set cooldown to 48 ticks.
Use `VM_BELOW 280 → VM_HEAT 40 → EXECUTE`. The relay waits while the copper
is warm and reheats it after cooling. Use a second, higher threshold before
a pump to control both ends of a temperature band.

**Water cycle.** A changing plate and scheduled visits check directly above
the surface. Source water freezes at 160 or less, returning 64 heat. An
occupied source stays liquid. Ordinary ice melts at 352 or more, spending
64 heat, except in ultra-warm dimensions. Source water evaporates at 640
or more, spending 320. Flowing water and waterlogged blocks are excluded.
A permission check covers both the surface and the block above.

## Procedural spell visuals

**Visual quality is a core requirement from the first prototype onward.**
Every spell a player can invent should look spectacular, including combinations
we have never seen. Generate the appearance of the whole cast from its geometry,
energy, timing, materials and interactions. A thin, steady stream might flare
at a junction, split into twisting strands and cast a moving glow across the
receiving surface. The player should be able to follow the energy by eye.

Test unfamiliar player designs alongside showcase spells. Change one connection
and check that the visible flow changes with it. Keep the silhouette and timing
readable when several mages cast together, even at lower particle settings.

## What a player sees

A novice copies a symbol from a damaged inscription. A thread of light runs around the circle, fades along a thin line and warms a copper plate. Reversing the symbol changes the flow. The plate cools and the sink warms. The novice has discovered a way to move heat. A second player copies the circle and adds a feedback loop to keep a room at a steady temperature.

The thermal prototype supports this feedback loop through shared operations. The visual and teaching goals extend to the other disciplines.

### Learn by doing

- Retire Crystal Harvest, Mana Storage, Combat Weaving, Defensive Weaving, Movement Weaving, Perception Weaving and Automation Weaving as discoveries. Eliminate the 25-mana research purchase, school prerequisites and locked manual pages. Retain the physical benefits of consuming shards and drawing mana.
- Treat the 20 library spells as reproducible designs. A player can copy, inspect, edit, bind, teach and cast a valid design without a learned flag. Keep examples in the world without revealing a complete catalog on first join. Knowing a name alone should never substitute for constructing or obtaining a circle in survival.
- Let players discover laws through experiments, ruins, fragmentary manuscripts, quests, authored NPC dialogue, apprenticeships and word of mouth. Players can publish, trade or keep their own findings secret. A journal records drawings, observations and hypotheses at the player's discretion. Its contents never authorize a cast.
- Keep character skill meaningful through perception, efficiency, control and capacity. Class talents can improve relevant operations, such as a necromancer's efficiency with necromancy. Keep origins, classes, quests and story content in their companion projects. They use the same magic rules as everyone else.
- Replace the first-join encyclopedia with sparse practical guidance. Teach basic interaction and accessibility controls while leaving magical laws open to discovery. Keep detailed traces, exact compiler messages and diagnostics available on demand. Never interrupt ordinary casting with intent questions, recurring chat messages or modal confirmations. Preserve explicit consent for each contributor's bounded cooperative ritual commitment and existing protections for other players.

### Transition from the alpha

Remove the research command and its suggestions, tutorial tasks, advancement prerequisites, locked library UI, guide restrictions and checks in every casting path. Retire or version the integration API for granting research and migrate any callers. Old save data must load without conferring an advantage or deleting unrelated progress. Preserve circles, spell media, mana, capacity, affinities and world installations. Migrate existing manuals and keep legacy data readable where needed. Update examples, translations, fixtures and showcase scripts that assume unlocked research.

Test a new character and a migrated character with identical inputs. Each must be able to use the same borrowed spellbook, copy and modify its circle and attempt a valid advanced spell. Failures must reflect actual constraints such as insufficient power, invalid geometry or world permissions. Check the test without creative mode, operator commands or unlock shortcuts.

## Laws shared by every spell

The [unified mana simulation design](UNIFIED_MANA_SIMULATION.md) governs
both passive world evolution and active spells under
[Priority 32](../ROADMAP.md#priority-32-unified-mana-simulation-open).
Carried stores participate even when nobody casts: actual potential and
permeability determine transfer, and the same ledger accounts for
depletion and redistribution. [Vials and cells](../ROADMAP.md#carried-mana)
do this in ordinary play. The copper trial below is an older, narrower proof.

**Energy and information have sources.** Account for mana drawn, transferred, stored, spent and lost. Charge for work, distance, duration, sensing, memory and computation. Recirculation cannot create energy. A target requires evidence such as line of sight, a sample, a signature, a prior link or a detection result. Respect occlusion and permissions. Track the reaction to applied force through recoil, an anchor or paid compensation.

**Matter has an origin.** Prefer moving available matter. Transmutation carries a substantial cost. Temporary forms need prepaid energy or upkeep and predictable cleanup. Leave permanent creation from pure mana unavailable until its conservation and economy rules are settled.

**Affinities affect efficiency.** Keep the permanent natural element distinct from adjustable channel attunement. Fire affinity can make heating efficient. Any caster who understands the process can attempt it. Model mana conversion into heat, motion, light, electricity, gravity, sound, material forms, spatial and temporal effects. Every conversion needs a defined input, output, efficiency, waste destination and failure behavior. Make heat transfer between existing bodies cheaper than generating equivalent heat from mana.

**Mana barely couples to sound.** Mana is one field alongside thermal, sound, and other fields. Use electrical current as the analogy: mana current density is **J = ρv**, where ρ is the measured mana density and v the measured flow velocity. Flux through a surface S is **∫ₛ J·n dA**. This is a rate of transport, not power; power would need a defined energy conversion and units. Motionless mana is silent at any density. A very dense flow can carry strong current at low speed, while a broad, fast ley stream at moderate density can produce enough local flux to make a faint, low spatial grumble. This can be a player's first natural clue. Ordinary slow or diffuse flows stay quiet. Use localized measured current and flux, with weak coupling and a subtle cap. Do not derive the grumble from a spell name, hidden samples, or a constant soundtrack. Keep the separate cues for casting, release, travel where shown, and impact distinguishable and adjustable. This is a rule for mana acting on sound, not for sound changing mana.

**All spatial distortion is extremely expensive.** Even a one-block teleport, a tiny fold or a brief portal carries an exceptional minimum total cost. Price the spatial operation itself, including indirect uses through artifacts, rituals, automation and custom circles. Apply the minimum after all discounts. Scale further with distance, affected volume or mass and duration as applicable. Charge for sustaining openings. Pooling can distribute the bill. Repeated short hops, nested circles, stored media and class or relic bonuses must never bypass it. Keep ordinary movement by force distinct. Set numerical costs against measured survival capacity and supply, then document the effective minimum in the Master Book.

**Interactions follow shared properties.** Evaluate local changes to matter, energy and fields without looking up pairs of spell names. Heat can evaporate water, cooling can freeze it, water changes electrical conduction, warm air expands, solids vibrate, opposing forces combine, and water or gravity can bend light. A pond and player-made rain should affect conduction through the same rules. A new source of water should work without changes to lightning spells.

### Causal coupling trial

The ambient mana field should affect the behavior of actual magic, not run as a
parallel effect drawn over it. A paid spell must still obtain and account for
its mana through authorized casting and storage. It can route that mana into
heat, force, light, or another field under a conservation rule. The goggles
should show that same ambient model. Visual cues and any coupled sound read the
same authorized, settled transport, never merely the rule the player requested
or a fabricated effect signal. Do not create mana by sampling a ley line.

The first proposed trial is one opt-in authored thermal route at two measured
current orientations. Keep authored heat, confirmed mana debit, geometry length,
and materials the same. Compare how alignment changes the fraction of paid
input that becomes heat; account for conversion loss separately from heat
subsequently moved or lost to the actual material route. The prototype only
reduces or removes a bounded conversion loss; it cannot give more heat than an
otherwise identical legacy cast or supply free mana. Start with mirrored
single-link copper routes and an unchanged ordinary heat cast as control.
Observe the actual goggles reading, post-settlement heat and direction cues,
and faint audio only when the signed, permitted current qualifies. Also check
static, opposing and accessibility cases. The conversion envelope is
provisional until the same authored case passes the full guarded comparison.

#### Implemented direction of coupling

The tested thermal route is one way: a permitted Middle current sample
changes the retained fraction of already-paid Heat. The thermal solver
then commits heat to real material cells and publishes the signed transfer.
Neither the debit nor the heating in that filmed ordinary route writes
to ambient mana. The
[finite experimental model](RECIPROCAL_MANA_VERTICAL_SLICE.md) has a
separately verified private cast that spends the exact real reserve,
deposits finite mana, and warms the approved copper pair in one
transaction. Its real passive step can also change a second paid cast
one tick later. That private proof is not a normal gameplay rule, a
continuous ambient withdrawal around the player, a heat-to-mana
generator, or a visible wake in the goggles. It does not establish the
[passive carried-store and larger world model](UNIFIED_MANA_SIMULATION.md).

A finite node can supply a conduit and device reservoir; an ordinary draw
credits the player's finite stored balance. Paid casting escrows that
balance. A natural crystal fills from the ley, the world's own counted supply,
and from [loose mana around it](../ROADMAP.md#where-a-crystals-mana-comes-from),
which loses what the crystal gains. Charge changes can change
the local Middle or Fine observation because the sampler includes a
permitted visible node's actual charge. This is a charge-dependent
perturbation of the observation, not a moving reservoir-to-player stream.
The regional Coarse background excludes those local nodes. The captured
paired demonstration uses an already funded test caster; the separate
node-to-conduit-to-reservoir funding trial proves that resource path as
accounting, not as a rendered wake, draw path, or debit path.

### Fields and innate sight

Represent a field by its position, shape, strength, direction where applicable, elemental composition, duration, supply, falloff and stability. Combine overlapping influences in a deterministic order. Levitation, barriers, attraction, disruption and counterspelling should arise from the forces and flows present. Simulate active regions with bounded shapes, nearby queries and per-tick limits. Preserve server authority, chunk boundaries, upkeep, collapse, Wild Magic and restart-safe cleanup.

As mages become more skilled, they develop **innate field sight**. They can toggle it at will without an item, spell, research purchase or chat command. Give beginners an instrument for early observation. With sight on, let a mage distinguish edges, direction, relative strength, overlap and interference through contours, motion and texture. Switching it off restores the ordinary view. Avoid opaque overlays, permanent clutter and information about hidden targets the caster cannot perceive. The proficiency measure and tuning remain open.

### Geometry players can read

Keep clockwise execution from the outer ring inward. Connections describe transfers alongside that order. Use the actual simulated flow to animate the inscription so players can diagnose a design by watching it. The cues below are art directions to test in game. Several can share one visual language.

| Feature | Physical meaning | Suggested cue |
|---|---|---|
| Circumference | Maximum throughput | The rim brightens toward saturation |
| Rings | Processing stages | A pulse advances inward as each stage runs |
| Orientation | Flow direction | Light travels along the stroke |
| Separation | Loss and delay | Long paths dim and arrive later |
| Connections | Energy or information transfer | Continuous flow or distinct pulses |
| Stroke width | Capacity of a link | A narrow junction brightens upstream |
| Closed loops | Recirculation | A returning pulse weakens with loss |
| Symmetry | Stability | Balanced arcs settle into rhythm |
| Intersections | Shared operations or flow | Streams join or divide at the junction |
| Nested circles | Reusable subspells | The inner design lights during a call |
| Broken rings | Leakage | Wisps escape at the break |

Circumference works today: [the outer ring limits how fast mana enters a
cast](../ROADMAP.md#the-width-of-the-rim). So do broken rings and symmetry: [mana escapes at a gap in
a stroke, and a balanced page is steadier](../ROADMAP.md#breaks-and-balance).

Favor restrained, beautiful linework, clear silhouettes and consistent timing. Leave idle circles quiet. Show most relationships through a few legible cues rather than labeling every property. Use sound and motion as optional reinforcement. Preserve non-color cues, reduced motion and particle limits. Inspect in daylight, darkness and crowded multiplayer scenes. Ask a new player to locate a leak and a bottleneck without opening a text panel.

### Materials and instruments

Give materials conductivity, capacity, resistance, stability, permeability, elemental affinity and resonance. Use the same values for world blocks, conduits, inscriptions and artifact components. Starting hypotheses for tuning follow.

| Material | Role |
|---|---|
| Copper and gold | General conduction and low-loss transmission respectively |
| Iron and obsidian | Grounding and containment respectively |
| Amethyst and quartz | Storage and resonance, focusing and precision |
| Diamond and netherite | High-pressure containment, thermal and magical stress resistance |
| Redstone, wood and glass | Signaling, natural affinity and optical transmission |

A staff's core, handle, insulator and focus should explain its behavior. Let players compare samples under the same load and infer those properties.

A mana meter measures flow and reserves. A resonance lens reveals structure. A thaumometer detects local activity. An elemental prism separates components. An experimental platform supports controlled trials. An inscription table lets players copy and revise designs. A recording crystal uses the existing Ponder trace to replay a cast for study. A research journal lets players record and share interpretations. Each tool answers a question without automatically explaining the underlying law.

## The administrator's Master Book

**Very low priority.** Eventually add illustrations to the admin edition. Annotated circles and side-by-side views of working and failing spells could help admins recognize what they see in the world.

Provide a complete, searchable, versioned in-game reference for administrators. Never give it to ordinary players on join, through crafting, loot, trades, drops, copying or transfers. Check permission on the server at every access, including after permission changes. Keep restricted content out of ordinary client synchronization. Test direct access, copied items and revoked permissions.

Document every implemented mechanic, including hidden ones. Cover the following in each release.

- Every sigil, parameter, type, unit, legal range, default, execution rule, geometric interaction, evaluation order, limit and error. Include annotated circles and traces from simple through advanced.
- All equations, coefficients, cost floors, caps, modifier order, affinities, conversions, material properties, field interactions, sight progression, spatial costs and conservation checks. Show worked examples using active server settings.
- All sources, capacities, transport, reagents, offerings, crafting, devices, spell media, rituals, roles, library designs, artifact and companion hooks. Describe how players can find clues and reproduce each design.
- Every visual and audio cue, failure mode, Wild Magic outcome, refund rule, upkeep path, persistence behavior and recovery procedure. Include commands, permissions, configuration, diagnostics, migration, troubleshooting and known exceptions.

Generate reference entries from the same registries and configuration used by gameplay where possible. Require coverage for each registered feature and verify worked examples against the running engine. Document new rules in the same change that introduces them. Distinguish live behavior from planned features. Admins must be able to explain an unfamiliar cast from its inputs and trace.

## First playable proof

For a human trial, give the two players only the
[spoiler-free task sheet](SURVIVAL_TRIAL_PLAYER.md). Keep the
[moderator protocol](SURVIVAL_TRIAL_MODERATOR.md) separate. The optional
[two-plate station](HEAT_LOSS_STATION.md) and [light station](LIGHT_STATION.md)
can be placed manually in an approved test map as follow-up exercises.
Neither generates automatically. Save the control values for the moderator.

Build mana transfer, heat, motion, light, containment, conductivity and conservation together. Have players construct a flashlight, refrigerator, furnace, levitation platform and self-regulating heating system from the same primitives. No device-specific behavior, spell-name checks or pairwise recipes may be required. Swap a conductor, reverse a link, remove the heat sink and interrupt the supply. Each change should produce a predictable, observable result.

Then have one player teach another a design through a handwritten book. The second player must be able to modify it and produce a new working application. Record what they inferred unaided, which cues misled them and whether the Master Book explains every outcome.
