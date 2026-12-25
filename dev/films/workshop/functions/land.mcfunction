# Loads the land and takes the machines of an earlier shot away. Heat of a block that is gone is forgotten within six seconds.
forceload add ~-48 ~-48 ~48 ~48
kill @e[type=item,distance=..70]
kill @e[tag=workshop,distance=..70]
fill ~-2 ~ ~4 ~17 ~7 ~8 air
fill ~9 ~ ~1 ~11 ~5 ~3 air
fill ~-6 ~ ~4 ~-3 ~3 ~7 air
