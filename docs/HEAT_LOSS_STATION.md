# Optional field station: two plates

This authored template is a small example of an environmental clue. It is
not generated anywhere by this mod. Its only instructions in play are three
ordinary waxed signs. There is no reward, enrollment, progress record,
research flag or requirement for anyone to visit it. It contains neither
entities nor loot, teaching NPCs, commands, finished spell designs or mana.

## Operator or test world placement only

On a disposable test world or an operator approved development map, choose
a clear footprint nine blocks east by seven blocks south, with four blocks of
headroom and open approaches from the north. Place the northwest corner
using the vanilla operator command:

```mcfunction
/place template vector_regnum:teaching/heat_loss_station <x> <y> <z>
```

The pad overwrites a floor and a handful of blocks; check the intended
coordinates and use an unclaimed clear area. Never install this through
automatic generation. Natural ruins, their distribution, and their lore
remain the responsibility of the companion world/story projects.

## A survival investigation

A reader sees two copper plates and a question about the dark stone touching
one plate. Use the same small paid heat experiment, the same starting
condition and an equal wait at each plate. Leave the experimental controls
off the circle: in particular, don't add spell insulation for this comparison.
Sneak and use an amethyst shard on each face to see its thermal dial; the
Resonance Lens can establish that the two copper surfaces have the same
material response but does not measure current heat. Three beats means roughly
three seconds in this test setup. If exploring alone, let a plate return to
ambient before repeating the same trial on that plate.

The expected direction is testable without revealing a spell recipe on the
signs. One adjacent obsidian face delays ambient loss; the matched stone
brick does not. The same deposit must cost the same at both plates. The
lesson is optional: a player can reproduce the setup anywhere building
and casting are allowed, or never visit and still use the same physical rules.

The matching GameTest loads the packaged structure directly and uses the
ordinary paid casting path to verify the contrast. The test does not
automatically place it in a playable world.
