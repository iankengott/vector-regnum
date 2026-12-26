# Changelog

## 0.1.0-beta.2

The second beta. Several effects can share a circle, jumps can be held open as portals, and elements act by physics.

- The new Jet sigil sends mana out bare, along your aim or up from a placed circle. It shines and drags along what stands in
  it. Dense mana also throws bolts, and at the densest it bends space.
- A circle placed on the ground can be cut into it up to 49 blocks wide with `/vectorregnum circle carve <3 to 24>`. A wider
  circle lets more mana through. Cut a Jet circle, let mana stores touch its rim, and touch the rim to let it all out.
- Any effects can share a circle now. They act in the order you draw them. If the first one cannot act you get
  everything back. After that, an effect that finds nothing misses: you pay for it, and its mana gets loose.
- Waits work between effects, so one spell can strike, wait and strike again.
- You can hold a jump open. Set Radius before Teleport spreads it over an area, and Set Duration as well keeps it
  open as a portal that anyone and anything can walk through, both ways. It is paid in advance, and a split ritual can share the price.
- When someone else jumps, you see them leave one door and stand in the other. They no longer slide across in between.
- The new sigil At Place names the coordinates a jump leads to, at any distance in the same world.
- One person can give a ritual up to 1,000,000 mana. It was 5,000.
- A body that a spell drives into the ground dents it. What it has beyond an ordinary fall goes half into the body and
  half into the blocks below. Ordinary falls stay as they were. Mob griefing rules and claims apply.
- Casters who share a ritual show their mana on its way: a stream runs from each staff to the circle for as long as the
  spell winds up. More mana makes it wider, brighter and faster.
- Slow, Featherfall and Lift are real forces now, not potion effects. Slow brakes walking about as much as before, but heavy
  creatures and hard pushes hardly notice it. Featherfall needs a few blocks of way to brake a fall, so cast it early.
  Lift raises a heavy body slower than a light one. All three work on a horse you ride.
- Void no longer hits. It opens a hole that drains loose mana, the mana players hold, and life. Holding plenty of mana
  protects your health. When the hole shuts, everything it took lies loose there.
- Space no longer hits. It opens a gravity well that pulls in everything near it, you included.
- Dark no longer hits. It opens a patch that hides what is inside, cools hot blocks and puts out burning creatures. What it
  soaked up comes back as heat when it ends. Ordinary fire goes out in it too but gives no energy.
- Time no longer hits. It slows the place where it lands for some seconds.
- Gravity wells bend the way of thrown spells. Lamps and beams of mana feed a patch of dark.
- Fields of time work best on things. People resist them, the more so the more mana they hold and carry. Standing half
  inside one hurts.
- How well two elements go together now follows from how much their bands of mana overlap. Values lie anywhere from 25 to
  100 percent. Neighbours such as fire and air, or nature and earth, go well together. Some pairs changed noticeably.
- Players still keep the element they were born with. Operators can change it with `/vectorregnum mana nature <player> <element>`.
- A thrown spell that is broken off on its way lets go of the mana it carried. It used to be lost.
- You get the new manual, version 28, when you join.

## 0.1.0-beta.1

The first beta. It is alpha 8 with cracking blocks, electric current, fields of time, new shapes for casting gear and
many fixes.

- With Veil and without Iris, spells near you no longer double the brightness of the whole screen for a moment.
- In first person your hand turns when you snap your fingers, so you see the snap and not the back of the hand.
- `/vectorregnum circle quote ritual` without a staged offering tells you what is missing. It ended in an error.
- Written spell scrolls can be found in village cartographer and temple chests, shipwrecks, stronghold
  libraries, desert and jungle temples, woodland mansions and ancient cities. Dangerous places hold costlier
  spells. A found scroll works like any written one, and a pack can change the places and chances.
- The recipe book now shows the mod's recipes as you find their materials.
- The Casting Orb leaks at the same pace as a vial, one percent a minute when full. It was six times as fast.
- The editor has sigils for all 14 elements, and a new Force Attention sigil. It draws the eyes of the
  nearest player toward you for up to two seconds. PvP and team rules apply. Players who turned
  camera movement or all motion off keep their view and only see the ring at their feet.
- Chat and screen messages are translated. Spanish now covers sigil names, rituals,
  reagents, lessons and Ponder. You can search sigils in Spanish, with or without accents.
- The Field Manual and Master Book match the current rules, with new pages on casting gear, mana around
  you, alloys, wards and light. You get the new manual, version 27, when you join.
- Ready-made test spells (`/vectorregnum cast` and `/vectorregnum vm`) are for operators only. They
  skipped the circle, and one of them cost nothing.
- Servers do less work for loose mana, warm ground, idle stores and lasting spells. The mana totals stay exact.
- Loose mana keeps to its limit of 4,096 places in each dimension. Strong pulls could leave more behind each time.
- Mana Goggles and spells notice a crystal in a chunk with many chests, furnaces or other machines.
- A charge that a mana crystal has begun keeps its mana when you place or break another crystal nearby.
- More of the mana and heat that used to vanish now stays in the world. Light that nothing shows, and the work of
  fields that push against each other, comes loose. A body that a spell brakes warms the ground around it.
- Mobs that stand still in dense loose mana no longer make heat out of nothing, and mana that carries something
  pays for it.
- New: blocks strain and crack. Water on very hot stone, hard blows and extreme mana pressure leave cracks that add
  up until the block breaks. Metal heals near its melting point. The new Press sigil puts work into a block.
- New: electric current. Lightning and the new Current and Dynamo sigils run to the ground through everything that
  conducts, heat it, harm whoever touches it and light redstone. Water spreads a strike and a copper line draws it
  away. Thunderstorms follow the same rules. Current and Dynamo count as lightning, Tempo as time.
- New: Tempo and Last. After Anchor and Field Radius they make a place where time runs from a quarter to four times as
  fast, for creatures, items, furnaces, plants and players. A ring marks the edge, and a wave runs out to it as fast as
  time runs inside.
- New shapes for the Casting Ring, Linked Rings, Threaded Gloves and Casting Orb, in your hand, in frames and on the
  ground. Worn gloves cover each finger, and their thread shines with the mana that passes through it.
- New: the Iron Shard. Without glowstone, craft one from an amethyst shard, lapis lazuli and an iron ingot. It adds
  75 capacity instead of 300, and mana leaks faster from the room it gives.
- A draw that is more than you have room for now fills you, and the rest comes loose at your feet. It was refused.
- A spell no longer flashes blinding white when a slow server corrects the clock of your game while you see it.

## 0.1.0-alpha.8

- Casting moves your fingers. A finger caster snaps the middle finger off the thumb and then
  points, an open hand spreads, and an orb rests in a cupped hand. The
  [Fingers](https://modrinth.com/resourcepack/fingers) resource pack is used if you have it, and
  without it casters get fingers in their own skin.
- Rings are real rings on real fingers, in the colour of their metal. The Casting Ring is a plain
  band.
- New: Linked Rings, four crowned rings chained to a jewel on the back of the hand and a bracelet.
  They take 3 or 4 ingots, so they carry more mana than one ring. The chains hang from the
  fingers and follow them.
- Mana a spell could not use no longer vanishes. What a push, a force, a barrier or a
  counterfield has left spills as loose mana, where you can gather it again.
- `VM_CAPTURE` turns all of the motion it takes into heat, up from three quarters.
- Spells, boiling, quenching and hammer blows are as loud as their energy. A tether tightens with
  the force it really applies, and a counterfield's ring fades as it is used up. Effects without
  Veil follow the same numbers.
- Without Veil, warm ground steams as much as it is warm, a counterfield has a visible edge, and a
  spell that blows up in your hands no longer covers your screen in white puffs.
- Fixed warm air, water and bent space hiding the flames and lights behind them.
- Melted metal gives back the heat that melted it, so it takes longer to set and sorts itself
  better when it cools slowly. Hot ingots keep their heat when you pick them up.
- Light beams that end right in front of your eyes no longer white out your view.
- Drawing a crowd of spells with Veil leaves about half as much memory for Java to clean up.

Back up worlds before upgrading. Human multiplayer progression and older
saves still need testing.

## 0.1.0-alpha.7

- Strong natural mana currents warm the ground they cross, so you can find a ley
  line without Goggles. Sneak-use an amethyst shard on the ground to read it, or
  watch for faint wisps of steam. Rain and water cool the ground, a dam shuts the
  warmth off, and it never burns you. Servers can turn it off with
  `ley_warms_ground`.
- Blocks and tools have new models: carved stone, bound wood and hanging
  crystals in place of the foundry look.
- Three sets of wizard clothes, Starfall, Rootbound and Emberglass, each with a
  staff. They are sewn from wool and are for looks only.
- Craft a Smith's Hammer, a Goliath Maul or an Alloy Staff from a lump of alloy.
  The lump keeps its mana, grain and bond on the handle and works as before. Hard
  metal hits harder, tough metal lasts longer. Melting gives the lump back.
- Hammers work metal. Use one on a lump lying on a block: hot metal sorts itself and
  takes in mana sooner, cold metal gets harder and more brittle. It makes you hungry.
  Anyone who may build there can strike your lump, and ruin it, so guard it.
- The Goliath Maul slows anyone under three blocks tall while they hold it.
- The Runecarver's Hammer, a light one of iron, gold and amethyst.
- A wizard with a staff holds it up while casting.
- A drawn circle shows the circles inside it, lets mana leak where its path is broken,
  and turns its rim gold as the cast nears what the rim can carry.
- With Veil, a drawn circle is made of sharp glowing lines instead of particles. The
  real sigils are written in casting order and mana flows along the path. It works
  with shader packs and follows your sensory settings.
- With Veil, casting looks new from wind-up to impact. Mana gathers in the hand, and
  every element flies and strikes in its own shape: fire licks, ice grows needles,
  water bursts in a crown, lightning forks.
- Players near a cast see it strike, not only the caster.
- With Veil, teleports, tethers, pushes, light beams and heat have shapes of their own.
  A spell that hits several creatures shows a strike to each one. The old cube
  particles and floating letters are gone.
- With Veil, you can see what lasts on a body: a band around slowed legs, plates of a
  barrier that break as it soaks up blows, air rushing past while you fall softly. Frost
  creeps out from an ice nova, crystals grow from the ground and it all melts again. A
  counterfield shows how far you can walk.
- With Veil, explosions look like their element, broken blocks fall apart where they
  stood, and each way a cast can fail has a look of its own.
- With Veil, water boils off as steam, ice cracks and melts, water freezes from its edge, hot
  and cold ground can be seen, and mana pressed through a wall glows in its cracks.
- Attack spells now cost the energy they deliver, and damage follows from it. The fixed
  bonus per element is gone. A power 2 bolt costs about 26 mana instead of 6 and a power 4
  one about 98 instead of 9. A strong bolt can hurt far more than before, a weak one
  hurts less. Affinity still multiplies the price. Discounts and reagents no longer cover
  the energy of the strike.
- Elements differ by their physics. Stone and water push, fire goes on burning, ice in
  place slows, lightning loses strength over distance, sound spreads.
- Spells that hit several creatures share their energy between them. So do slowing and
  pushing.
- Thrown fire, water, ice, earth, air and wood take time to arrive and hurt when they do. They
  can be dodged, and a miss is not refunded. Light, lightning and raw mana are still instant.
- "Within a radius" and explosions reach a round ball. Creatures in the corners of the
  old box are no longer hit.
- A capacity shard adds 300 mana instead of 100, and there is no limit any more. But mana
  leaves a body as light and heat, faster the more there is. Below 2,000 you hardly notice.
  At 5,000 you glow and lose about 54 a minute. Near 7,000 and above it burns you, unless
  you stand in water. Nothing leaves while you are offline.
- A spell outside your natural element still costs up to four times as much, but the extra no
  longer vanishes. Part of it warms you, which slows your next large casts, and the rest is
  loose mana around you that you can gather.
- **Back up your world first.** Players who already used shards get three times their
  capacity the next time they join. It happens once. The mana they hold
  stays as it is. See [MIGRATION.md](MIGRATION.md).
- Spells that move you or somebody else pay for the motion they give. Vector Step costs
  about 33 mana instead of 5. The first number of Impulse, Acceleration, Move Toward,
  Follow Path and Keep Distance is now the energy the force may spend, and its price. When
  that is gone the force ends. Slowing something down stays cheap.
- Your saved circles, books, scrolls and tablets still load. They cost the new price. A
  saved circle with a force pushes only as hard as the energy written in it, so raise that
  number if it falls short.
- No force speeds a body up beyond 3.8 blocks per tick.
- Reagents still make the working around a spell cheaper, but no longer the heat, light or
  motion that comes out of it. Heat 40 costs at least 40 mana.
- If a cast is cut off after its push has moved somebody, that energy is not refunded. The
  same goes for a shared ritual that fails: everyone keeps paying their part of what it
  already did, and the rest comes back.
- Taking mana by hand from a vial, cell or vault on another channel now loses the part that
  doesn't match, as every other draw does. Tune your channel or the empty store first.
- Earth spells throw a real stone, as large as the mana behind it can lift.
- Barriers pay for what they absorb. The power you set is the energy in the barrier, and
  every 2.56 mana of it stops one point of damage. The free 40% damage resistance is gone.
  Aegis Shell costs about 29 mana instead of 5 and stops 9.4 damage. A saved barrier circle
  without a power stops only 2.3, so write a power into it.
- Everybody can see how worn a barrier is: it gets dimmer and thinner and opens in holes.
- Light costs the mana it gives off. Mage Light has a power: 1 is a full lamp at 2 mana a
  second, less is dimmer and cheaper.
- Crystals, vessels, conduits, relays and tablets shine only from mana they hold or carry.
  Glowstone draws on the mana around it and dims where a dam shuts that off.
- A crafted mana crystal starts empty and fills from the ley. Tune it while it is empty.
- Conduits only flow from fuller to emptier.
- Digging and changing blocks costs energy by hardness, nearest block first. Excavate costs
  about 112 mana instead of 20 and does not break obsidian. Created blocks can be broken.
- A redstone signal costs the same from the Oracle and from heat.
- Heat follows real thermodynamics. A pump moves less the wider the gap, and lift, push and
  signals get more out of hot blocks than lukewarm ones. **Fridges and heat engines you have
  built will run weaker.** Give a pump more work and a sink that sheds heat.
- Lasting effects pay for their time once instead of twice.
- A spell that breaks off keeps what it had finished and spills the rest of its mana around
  you. It no longer hurts by itself, but enough loose mana in one place burns.
- Energy that finds nothing to do becomes loose mana instead of vanishing.
- Hot metal cools into everything around it, and small lumps cool fast. Cold netherite has to
  be warmed before it melts. It glows by its real temperature, also in the dark.
- The glow of a cast keeps growing with its mana instead of stopping at 200.
- The ice nova grows frost and real crystals outward from the cold. Barriers have a new
  look for each element.
- Choose how you cast, once and for good: snap your fingers, hold out your hand, or use a
  staff or an orb. The question opens at your first cast. Scrolls and tablets work for everyone.
  - Fingers are quickest for small spells and very slow for large ones. A hand is good at
    most. A staff takes longer to start and carries the largest spells. A full orb gives its
    400 mana at once.
  - Staff and orb casters start without one and have to make it. The wizard staffs work as
    plain wooden ones, an Alloy Staff carries far more.
  - New to make: Casting Ring, Threaded Gloves and Casting Orb. The ring is as good as its metal.
  - Mana heats what it passes through. Cast large spells one after another and your staff
    or hand gets hot, so the next one takes longer.
  - **Casts above about 800 mana by bare hand take longer than before.** A jump takes 5 to 11
    seconds, and 1.5 to 3 with a copper staff.
- Each way to cast has its own movement, for you and for everybody who sees you.

Back up worlds before upgrading. Human multiplayer progression and older
saves still need testing.

## 0.1.0-alpha.6

- Obsidian no longer holds unlimited mana. Ordinary dams stay sealed. Under
  extreme pressure the excess seeps through, nothing breaks, and the wall shuts
  again when the pressure drops. Thicker walls and diamond or netherite linings
  hold more. The Resonance Lens reads a wall's limit and its load.
- Alloys warmed in dense mana weave some into their grain, which makes them
  better at everything.
- Crouch and hold use to pour your own mana into an alloy. Warm it while it is
  full and it sets for you: it opens up for you and resists everybody else. The
  tooltip shows whose mana is inside and whom the metal has set for.
- Two people who pull mana at the same time now get the same pull. Whoever came
  second used to get a stronger start, and the heat that both pulls swept up went
  to only one of them. Every pull now takes about a second to reach full speed.
- Melting, smelting, lights, pulses and created blocks work in air that shines with
  dense mana. The glow used to count as an obstacle.
- Spilled mana still spreads in a world that is full of old spills. It could stay
  behind as a ball that never came apart.

Back up worlds before upgrading. Human multiplayer progression and older
saves still need testing.

## 0.1.0-alpha.5

- Mana lost in raw and runed conduits warms them, one heat per mana. Sneak-use
  an amethyst shard on a conduit to read it. Loss used to disappear.
- A refused spell no longer shows its effect. A jump blocked at the last moment
  used to look and sound like a jump. A finished jump now shows its arrival at
  the landing.
- Relays can no longer use up every spell slot on the server. Casting by hand
  always has room, and a relay that finds none waits for its turn. Large spells
  split over many relays now run every page.
- In a crowd you always see your own spell and the ones nearest you. Many spells at
  once used to hide some of them, even for players far away.
- The Field Manual's scrollbar no longer covers the ends of long lines.

Back up worlds before upgrading. Human multiplayer progression and older
saves still need testing.

## 0.1.0-alpha.4

Fixes

- Life Sense and Ore Resonance show what they found. Their marks were drawn
  inside the creature or the ore, where nobody could see them, for about half a
  second. They are now outlines that last five seconds. Ore shows through stone.
- Ore Resonance shows the nearest 32 ores. It used to show the first 32 it read,
  which could leave out the closest one.
- A circle's preview is a clear, still drawing in its elements' colors, with or
  without Veil. It used to be bright blobs or a plume of particles that hid what
  was behind it.
- With Veil, rings lie in the plane of their circle and beams start where they
  are cast from.
- Field sight's lines are easy to see with reduced effects or photosensitive
  mode on. They stay still.

Back up worlds before upgrading. Human multiplayer progression and older
saves still need testing.

## 0.1.0-alpha.3

Fixes

- Push spells now move players. In alpha.2 Vector Step, Impulse,
  Acceleration, Damping, Follow Path, Move Toward, Keep Distance and the
  knockback of an impact moved mobs but left players where they stood.
- Casters hear their own barriers, teleports and impacts.
- Spells prepared in Regnum Progression get their mana discount.
- Boiling water and hot blocks in water give off white steam instead of
  dark smoke.
- 13 wrong statements in the admin Master Book are corrected.

New

- Spells are written in a grimoire, an open book with ink sigils. It replaces
  the circle editor and can be used entirely from the keyboard.
- Copper, gold, iron and netherite melt into alloys that can be quenched or
  annealed.
- Water and rain cool hot blocks. Wool, hay and packed snow insulate.
- Mana around a field has momentum and carries light things. Dense mana dims
  light, and a strong pull leaves a cold ring that freezes water.
- One circle can mix heat with slow falling, a barrier or a slow. Slow falling
  and the barrier go with any effect except a created form.
- A split ritual can pay for heat, light, motion or one jump by its leader.
- A field can stop a push from somebody else's field.
- The survival advancements form one tree of 18 steps. Mana thread has its
  own texture.

Known issue: with Veil installed, the preview of a circle can look like bright
blobs that hide what is behind it.

Back up worlds before upgrading. Human multiplayer progression and older
saves still need testing.

## 0.1.0-alpha.2

- Start with a tome and request the manual when needed. Research purchases
  no longer gate spells.
- Focus loose mana, observe currents through Mana Goggles and control a
  conduit with redstone. Concentrated mana can produce heat and light.
- Use string on a charged mana crystal or reservoir to wind mana thread.
  Hold a strand and a damaged tablet in opposite hands and use the tablet
  to repair it without losing the inscription or cast count.
- Build nested circles and multi-page spells. The editor distinguishes
  written slots from empty ones.

The thread sprite is temporary. Back up worlds before upgrading. Human
multiplayer progression and older saves still need testing.

## 0.1.0-alpha.1

First packaged NeoForge 1.21.1 alpha. The former Fabric implementation remains
frozen in `vector-regnum-fabric-legacy`; its worlds are not migration inputs.

- Server-authoritative, typed, tick-driven magic with geometric authoring,
  exact diagnostics, bounded control flow, shared memory and logical branches.
- Twenty playable spells, six casting methods, bounded reagents and escrow,
  persistent upkeep and explicitly approved cooperative rituals.
- Permanent natural elements, mutable channel attunement, four affinity bands,
  crystal progression, storage/conduits and programmable automation.
- Circle editor, Ponders, survival advancement/tutorial path and Field Manual
  v15. Spanish player-facing language resources and a translated manual join
  English. The circle editor, Ponder interface, command tokens and some
  gameplay chat and diagnostics remain English.
- Original mod block/item art and optional Veil 4.4.1 presentation with a
  built-in essential-telegraph fallback and independent sensory controls.
- Optional v1 SMP APIs, server casting configuration, admission limits,
  reproducible balance/work reports and production integration coverage.
- Installation/migration documentation and binary/source release files with
  SHA-256 checksums and a source manifest.

This remains an alpha. Automated survival and multiplayer fixtures do not
replace a human complete-progression playthrough. The release validation
record lists the exact runtime, renderer and pack evidence and its limits.
