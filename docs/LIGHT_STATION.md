# Optional light station: three lanes

Three short, sheltered lanes invite players to compare how light behaves in
plain glass, blue stained glass and at a metal face. The markings and three
waxed signs pose questions, not recipes. Nothing here enrolls a player,
rewards a cast, adds a research requirement, or gives away a spell. There
are no entities, loot, commands, or scripted triggers in the template.

## Operator or test world placement only

On a disposable test world or an operator approved development map, select
a clear area of thirteen blocks east by nine south with five blocks of
headroom. Keep the north side and the east entrance clear:

```mcfunction
/place template vector_regnum:teaching/light_station <x> <y> <z>
```

Choose an unclaimed area and check the footprint before placement. The
template writes geometric blocks over existing terrain where it places them;
it does not clear the rest of the volume or replace normal world permission
checks. Do not connect the station to generation, quests, or a live story
campaign.

## A survival investigation

Stand at the matching polished markers and compare the first two lanes.
Keep your aim, starting position and paid charge as even as possible.
Watch for the light beyond each window: does it appear at the same spot?
Does it stay for the same time? Let the first result disappear before
repeating that lane. You can check the windows with a Resonance Lens, which
reports a material response, not a remaining light budget.

The third lane is a separate question. Enter it from its side and try the
same southward aim. Look back along the route as well as toward the target.
Does the endpoint change? A reflected beam need not send less light to the
same place as a straight beam. It can take a different path. Keep the
corridors dry, clear and loaded; protected territory is not a test material.

## Template reference for test authors

The origin is the northwest floor corner. The three markers are at
`(2,0,1)`, `(6,0,1)`, and `(10,0,1)`. Stand centered one block above each
marker, facing south along positive Z. Center ray Y is two blocks above the
floor origin. The two glass planes sit at Z=4; transparent lanes both end
against matching quartz backstops at Z=7. Quartz is white, so it scatters
the whole beam instead of keeping part as heat. Their expected light positions
are `(2,2,6)` and `(6,2,6)`. With an input of 24, the controlled head-on
run leaves 18 and 13 units respectively, yielding 180 and 130 server ticks
of temporary light at the same relative endpoint. Blue stained glass is
not the opaque vanilla block named Tinted Glass.

The third lane's iron face is at Z=4 and back-return quartz stop at Z=0.
The same input reflects toward the entrance and leaves 17 units in the
last traversable cell, `(10,2,1)`, yielding 170 server ticks of temporary
light. These expected values are reference predictions; the structure does
not spend or store light by itself.
