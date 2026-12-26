# New laws for the beta

Ian, December 24, on the first capacity: "first mana capacity could be done with iron as it's conductive and would just
be worse." On the scope: "Beta scope: include electricity,time,stress."

These join the one physics in [Emergent magic](EMERGENT_MAGIC.md) and the [energy audit](ENERGY_AUDIT.md). Numbers are
provisional until Ian has played with them. Laws, primitives and limits are fixed in code. No spell, device or recipe is
named in a law, and no pair of spells is looked up.

**Units.** One heat is one mana. One health is 2.56 mana (`Strike.HEALTH`). Motion is `16·m·v²` with v in blocks a tick.
Every law says where each unit comes from and where it goes. What finds no use comes loose as mana or becomes heat.

## Iron capacity

- An iron shard is made from an amethyst shard, lapis lazuli and an iron ingot. It is used on a mana crystal like the
  ordinary shard, which keeps its recipe and its 300.
- Mana passes iron a quarter as well as gold (`Energy.Material.IRON.openness`). So an iron shard gives a quarter of the
  room, 75, and holds it a quarter as quietly.
- A body has one quality `q`: its room weighed by the openness of what gave it, 1 for crystal only and 0.25 for iron only.
  `HeldMana` uses `LIFETIME·q` and `QUIET·q`. With `q = 1` nothing changes. What leaves is light and heat, as before.

## Electricity

- A conductor has a conductance, and metals conduct worse as they warm. Water conducts, dry stone and wood barely do, glass
  and wool do not. Earth is the ground. An open end takes no current.
- A discharge puts an amount of energy into one block. It spreads over the connected conductors to the ground as current
  does: the network is solved, and each part takes `I²R` of the energy. All shares add up to what went in.
- A discharge follows up to 256 blocks. It looks through 4,096 for the way to the ground first, so a large metal roof still
  leads lightning down.
- What a block takes becomes its heat. What a body takes harms it at the usual price. Redstone parts take theirs as a signal.
- Sources: mana (new step `CURRENT`), surplus heat through `HeatEngine` (new step `DYNAMO`), lightning spells, and natural
  lightning. A pond, rain-wet ground or a copper line changes the result through the network alone.

## Time

- A field gives the matter inside its own rate of time, from a quarter to four times. Creatures, things in flight, furnaces
  and crops all do what they do anyway, only sooner or later. A thing keeps its own speed, so its energy does not change.
- Only what is inside runs at the new rate. Ley current, light, stores of mana and heat between blocks come from outside or
  are shared with it, and keep the time of the world. So hurrying a source gives nothing free.
- Holding a volume V at rate r takes power in proportion to `V·(ln r)²`, paid in advance for the whole time. As with other
  things held, that work ends as loose mana where it was done.
- Players feel it through how fast they move, fall, strike and dig. PvP, team and claim rules apply. New steps: `TEMPO`
  (percent) and `LAST` (ticks) after `ANCHOR` and `FIELD_RADIUS`.

## Stress

- A block is strained by a difference in heat to its neighbours, by mana pressing on one side, and by blows. Each material
  has a stiffness, an expansion and a toughness. Water poured on hot stone is only a large difference in heat.
- Strain up to the limit goes back when the load goes. Beyond it, damage stays and adds up. Heat near melting heals metal,
  as it does in `Alloy`. Diamond, obsidian and netherite bear the most.
- A block with full damage breaks and drops what mining would. Breaking takes its fracture energy out of the load, and the
  rest goes on. Its heat and any mana behind it stay in the world.
- A body that magic drove down lands with more than its fall gave it. Half of that goes into the body and half into the
  ground, which breaks from the nearest block outward until one holds. An ordinary fall has nothing to spare.
  The server does not know how fast players really move, so they leave no dent.
- Damage shows as the ordinary cracks. Claims, protected blocks and mob griefing rules apply. New step: `PRESS`, work put
  into the aimed block.

## Dense and flowing mana

Mana is one field beside heat, charge and space, and touches each of them a little. Thin mana only loses light and heat, half
each. The pull on the other fields grows faster than its density. At 64 mana in a block a quarter of what burns is charge, and
at 640 a quarter is bent space (`ManaCascade`). Mana of one channel pulls in step, so mixed mana acts as if it were thinner.

`ManaFountain` is bare mana sent one way, from the Jet sigil, as layers one block thick that move one block a tick. Currents
that run the same way draw together, so a strong flow closes to a narrow core and turns faster as it does. It drags along what
stands in it. Its light and heat fall on the ground, its charge leaps to whatever is easiest to reach, and bent space becomes
a gravity well. All of that comes out of what was poured in. What is left comes loose far above.

A **carving** is a placed circle cut into the ground, 3 to 24 blocks from the middle to the rim (`Carving`). Each groove is as
deep and wide as the drawing is large. A circle twice the size lets twice as much mana through its rim and resists half as
much, for any spell. Cutting takes an eighth of the bonds of each block. Where the ground under a groove is gone, one part in
32 escapes. The flow can break its own ground: what its bent space hurls back down [dents it](#stress).

A hand on the rim of a carved Jet circle is a small signal that opens a large flow. Every store that touches the rim empties
through it, the faster the fuller it is. A wide carving takes longer to open. Nothing in the code knows about a column or a
storm. The strengths are provisional.

## How the code is divided

Pure arithmetic goes in `core/physics` with unit tests, and the world side in `neoforge` with GameTests. Every world side has
a fixed limit on places, bodies and work a tick, keeps nothing loaded, and survives a restart or ends cleanly.
