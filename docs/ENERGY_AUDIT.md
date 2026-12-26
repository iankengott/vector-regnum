# Energy audit, 24 December 2026

Every spell and device checked against [Ian's rule](EMERGENT_MAGIC.md#physics-all-the-way-down-and-up).
Read from the code, with prices from the cost model before affinity. One heat is one mana,
one health of harm is 2.56 mana, one block up is 2.56 mana for a player, a full lamp is
2 mana a second. The working around a spell (steps, range, sensing) costs a few mana more.

The tables describe the mod **after** Ian's decisions were built. What it was before stands in
brackets where it changed.

**Verdicts:** *even* pays for what it gives, *free* gives more than it takes, *twice* pays
twice, *dear* takes more than it gives, *fixed* has a number that matter or energy should set.

## Spells

| What | Costs | Really gives | Verdict |
| --- | --- | --- | --- |
| Attacks, slowing, pushing | 6 P² or the hold's energy | the same, less losses on the way | even |
| Barrier | 6 P² | absorbs 6 P² | even. What is left at the end is loose mana (was lost) |
| Moving yourself or others | 16 m v² | the same motion | even. Unused energy is loose mana (was lost) |
| Featherfall | 8.5 for 10 s | braking, which gives energy up | dear, a little: it pays only for time, 0.025 a tick, once |
| Slow | 0.096 a tick | brakes at most that much motion a tick along the ground | even. What it brakes is heat. What a still body leaves unused is spent on holding |
| Healing | no spell heals | | none exists |
| Teleport | 31 + 2,500 + 75 a block, times the radius | no motion, at most 2.56 a block of height | fixed |
| Held opening | a jump, and the same again every 400 ticks | height, taken from the mana that holds it | even |
| Mage Light, 1 minute | 61 at the library's power 0.4, level 13. A full lamp takes 134 (was 82 for full light) | 48 or 120 of light | even |
| Redstone Oracle, 5 s | 14 (was 8.5) | 10 of signal | even |
| Excavate | 112 (was 20) | 96 of digging: 25 stone, 75 dirt, no obsidian. The library spell reaches 27 blocks | even. What finds nothing to break is loose mana |
| Harvest Cycle | 14 (was 22) | ripe crops, which nothing holds | even |
| Stoneweave | 29 | 15.4 to undo one block and bind stone in its place, so nothing harder than 4.5 | even. The rest is loose mana |
| Created stone, ice, water | 3.8, 1.3, 0.8 a block, its light, and time | that much matter, as hard to break as any | even |
| Life Sense, Ore Resonance | 9, 18 | knowledge | even. Sensing moves no energy |

## Circuit operations

| What | Costs | Really gives | Verdict |
| --- | --- | --- | --- |
| Heat, Conduct, Anchor, Beam's light | n mana for n heat or light | the same or less | even |
| Capture | nothing, the motion pays | all the motion it takes, as heat (was three quarters) | even |
| Pump | a quarter of the heat asked for, as work | what that work lifts over the gap: 62 of 80 between even blocks, 7 of 80 at a gap of 650 | even, from the first unit of heat (that one was free). Work it had no use for is loose mana |
| Pump, then Drive or Lift | that work | never more than that work back | even (was up to 576 of motion for about 155) |
| Drive | the least heat that holds the work | 1 − 256/h of each unit of heat h | even (was 3/4 at any heat) |
| Lift | n heat | the work in that heat, at 0.116 a tick of rising | even. Poor from lukewarm blocks |
| Force | n | at most 36 for a player at n = 150. The rest is loose mana (was lost) | even |
| Thrust, Gravity | 3 n | what the body needed. The rest is loose mana (was lost) | even |
| Counterfield | 16 + 2 n | takes up to 0.08 n of push away. What it had no use for is loose mana (was lost) | even in mana. How much push a mana buys is fixed |
| Pulse | 0.1 of work a tick, from the heat | the same signal as the Oracle's, at the same rate | even |
| Radiate, Lift, Pulse, Beam lamps | the heat or light | the heat or light | even (time was charged on top) |
| Any lasting block or force | time once, as upkeep, and only where nothing else is given off | one lasting effect | even (was twice, up to 30 mana a minute) |

## Costs, discounts, refunds, failures

| What | Now | Verdict |
| --- | --- | --- |
| Reagents and companion modifiers | cut only the working around a spell | even since this audit. They cut heat and light too |
| Refund after a push acted | keeps what the push spent | even since this audit. It was free, up to 231 mana |
| Split and replicated rituals | each energy paid once, by everyone together | even since this audit. A failed ritual returned every share whole, also after a push or a finished copy. A server crash halfway still does |
| Wrong element | 1.3 to 4 times the price | even since December 24. Half of the extra warms the caster while there is room, the rest is loose mana. It vanished |
| A spell that breaks off | does what it had finished and pays for it. The rest is loose mana around the caster | even. No fixed damage |
| Mana held by a player | leaves as light and heat, faster the more there is | even since December 24. It kept forever and stopped at 5,000 |
| Class discounts | none exist in this mod | |

## Devices and tools

| What | Now | Verdict |
| --- | --- | --- |
| Crystal nodes drawn by hand, by link, by relay | losses by distance and channel become heat or loose mana | even |
| Vial, cell, vault drawn by hand | the same law | even since this audit. A wrong channel cost nothing |
| A crafted crystal node | placed empty, fills from the ley (was 800 mana for nothing) | even |
| Retuning a node | only while empty | even |
| Conduits | loss becomes heat. Flow follows the difference in fullness | even. Loss does not grow with length |
| Vessel size and leak, thread, relay purse | set per item | fixed |
| Glow of nodes, vessels, conduits, relays, tablets, glowstone | paid from what they hold or from the mana that flows through them | even |
| Alloys: pouring, weaving, melting | conserved. A lump has the heat capacity of its metal and shares heat with everything around it. Freezing returns the 16 heat an ingot that melting took (was lost), and hot ingots keep their heat when picked up (was lost) | even |
| Hammers at the forge | 80 mana of work per unit of hunger | even |
| Hammers and maul as weapons, wear, slowness | set by hand, approved by Ian | fixed |
| Relays, scrolls, books, tablets, engravings | pay the full price of the spell | even |
| Goggles, lenses, meters, clothes | only read or look | even |

## Ian's decisions

December 24. For every one of them: the physics is universal and unified, with no special
cases or exceptions. **Built** means the code and its tests are in the working tree.

| # | Decision | State |
| --- | --- | --- |
| 1 | **Healing** costs 2.56 mana per health, once a spell heals | nothing to build yet |
| 2 | **Teleport** keeps 2,500 plus 75 a block, as a law of space | as it is |
| 3 | **Mage Light** pays for the light it gives. Dimmer costs less | built |
| 4 | **Redstone signals** all cost one rate, about 0.1 mana a tick | built |
| 5 | **Heat pump and engine**: pumping costs more as the gap in heat grows, and an engine gets no more than the gap allows | built |
| 6 | **Crafted crystal nodes** start empty, or with mana that went into the crafting | built, empty |
| 7 | **Retuning a node** only when it is empty | built |
| 8 | **Breaking and creating blocks** costs about 2.56 mana per point of hardness, nearest first until the energy runs out | built |
| 9 | **Failed spells**: "Definitely should spill out and not just vanish." What succeeded before the fault still happens and spends its energy. The rest spills as loose mana. No fixed damage | built |
| 10 | **Glow costs mana.** "nope its gotta cost for example even glowstone should need mana since it emits light so glowstone is a natural material with decent mana affinity." Nodes, vessels, conduits, relays and tablets pay from what they hold or draw, and dim or go dark without it. Glowstone draws from the mana around it | built |
| 11 | **Conduits** flow by the difference in fullness, never uphill | built |
| 12 | **Lasting effects** pay for time once, and Lift its real energy | built |
| 13 | **Hot metal**: "hot things should lose energy by sharing energy in all directions around them" | built |
| 14 | **Brightness and the most mana**: "There should be a physical reason for a max mana, no soft lock." The glow gets a physical law. For the 5,000 a player can hold, Ian first wanted a short [proposal](MAX_MANA_PROPOSAL.html), then: "do opus pick of radiation and burn off" | built |
| 15 | **Wrong element**: "mix". The extra price goes partly into loose mana and partly into the caster as heat | built, [half and half](EMERGENT_MAGIC.md#mana-in-a-body) |

## Energy that finds no use

Added December 24, for the small remains this audit had left open. A spell pays for all the
energy it sends out, and what does nothing comes out as loose mana.

- **Sudden energy** (a push, a blast, digging) spills where it was sent.
- **The reserve of a lasting force** stays with whoever feeds it, the caster or the device,
  and spills there when the force ends. The same goes for a barrier and a counterfield.
- A barrier washed off with milk, or left by a death, spills too. A golden apple's hearts were
  never mana, so they spill nothing.

Tests follow each one to the last unit: a force of 150 is 36 of motion and 114 loose, a barrier
of 54 takes one blow for 5.12 and leaves 48.88.

## Jams, beams and mana that carries things

Added later on December 24, after a review of the parts nobody had checked. Each of these was wrong in alpha 8.

| What | Was | Now |
| --- | --- | --- |
| A mob resting in dense mana | its resting speed counted as falling, which made up to 0.7 heat a second from nothing | only real motion counts |
| Moving mana that carries a mob, item or arrow | the motion could be free | it comes out of the heat the field's work left there, then out of the mana. A slowed body leaves its motion as heat |
| The last tick of a field with little energy left | it heated the mana with work nobody had paid for | heat only from paid work |
| Light lost in glass and mirrors, or past what a lamp can show | vanished, up to the whole beam | loose mana where the beam ends |
| Fields that push against each other, and a counterfield holding a push off | the work vanished | loose mana where it was done |
| Motion braked away by Force, Drag or a lasting push | vanished | heat in the blocks around the body |
| Motion that Capture had no room for | vanished | heat in the blocks around the body |
| Light taken up by mana too thin to shine | vanished | warms the blocks around it |

Heat with no solid block near it still blows away with the air. Not covered: vanilla hunger, companion mods in other repositories.

## Current, time, strain and iron

Added late on December 24 with the [beta laws](BETA_PHYSICS.md). Tests check each sum to the last unit.

| Part | Where the energy comes from | Where it goes |
| --- | --- | --- |
| Current from mana | the caster or device | heat in blocks, harm to bodies, a redstone signal and heat that water carries off. What finds no way or room comes loose |
| Dynamo | surplus heat of the block, at the limit of a heat engine | the same, and the part no engine can use runs down to the surroundings |
| A natural thunderbolt | the storm, 460.8 mana from outside | the same. A rod and a Dynamo can collect some of it as heat |
| A field with its own rate of time | paid in advance for the whole time | loose mana where it was done. Speeds inside stay what they were, so no motion is made |
| A void well | the strike's energy opens it | that energy, and all the mana and life that flowed in, is loose mana there when it shuts |
| A patch of dark | the strike's energy, which comes loose at 0.5 mana a second and keeps it open | what it soaked up goes into the ground as heat, in a burst into bodies too, the rest is loose |
| A strike of time | the strike's energy, a hundredth of the rest in each tick | loose mana there, and strain in whoever stands across the rim |
| A gravity well | the strike's energy | motion of what it draws in. The rest is loose mana as space relaxes |
| Bare flowing mana, from Jet | the caster, or the stores at the rim of a carving | work on what it drags along, light and heat on the ground and in the air, bolts, bent space, and loose mana far above |
| A carving | the caster pays for cutting it, and the stores pay for what flows | heat in the grooves, loose mana at broken places, and the rest is the flow |
| Strain at the rim of a time field | a part of the field's own price | heat in a player, harm to others. What a full body cannot take is loose mana |
| A driven landing | motion beyond what falling that far gives | half harms the body, half breaks the ground, and it was paid for as motion |
| Strain in a block | the heat difference, the mana or the blow that presses | what breaks bonds is taken out of the load, and the rest goes on |
| A draw that a body has no room for | the crystal or cell | the body takes what fits. The rest of a crystal's charge comes loose, and a reservoir issues about what fits |

A thunderbolt is the only new source from outside, like sunlight and ley current.
