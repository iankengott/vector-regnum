kill @e[type=item,distance=..70]
kill @e[tag=workshop,distance=..70]
# Air, wider the higher it is, so that hills around end in steps
fill ~-20 ~ ~-14 ~22 ~14 ~20 air
fill ~-20 ~15 ~-14 ~22 ~28 ~20 air
fill ~-23 ~1 ~-17 ~25 ~13 ~23 air
fill ~-26 ~2 ~-20 ~28 ~12 ~26 air
fill ~-29 ~3 ~-23 ~31 ~11 ~29 air
# A solid base, and steps down where the land is lower
fill ~-20 ~-4 ~-14 ~22 ~-2 ~20 dirt
fill ~-20 ~-1 ~-14 ~22 ~-1 ~20 grass_block
fill ~-23 ~-2 ~-17 ~25 ~-2 ~23 grass_block keep
fill ~-26 ~-3 ~-20 ~28 ~-3 ~26 grass_block keep
fill ~-29 ~-4 ~-23 ~31 ~-4 ~29 grass_block keep
fill ~-29 ~-7 ~-23 ~31 ~-5 ~29 dirt keep
fill ~-23 ~ ~-17 ~25 ~ ~23 grass_block replace dirt
fill ~-26 ~1 ~-20 ~28 ~1 ~26 grass_block replace dirt
fill ~-29 ~2 ~-23 ~31 ~2 ~29 grass_block replace dirt
# Trodden ground in the yard
fill ~-7 ~-1 ~-1 ~7 ~-1 ~2 dirt_path
fill ~-3 ~-1 ~-6 ~2 ~-1 ~-2 dirt_path
fill ~-1 ~-1 ~-13 ~1 ~-1 ~-7 dirt_path
fill ~8 ~-1 ~-1 ~12 ~-1 ~3 dirt_path
fill ~11 ~-1 ~2 ~17 ~-1 ~8 coarse_dirt
fill ~-6 ~-1 ~-7 ~-4 ~-1 ~-3 coarse_dirt
fill ~3 ~-1 ~-7 ~6 ~-1 ~-2 coarse_dirt
setblock ~-5 ~-1 ~1 gravel
setblock ~-1 ~-1 ~0 gravel
setblock ~2 ~-1 ~1 gravel
setblock ~5 ~-1 ~-1 coarse_dirt
setblock ~-3 ~-1 ~2 coarse_dirt
setblock ~0 ~-1 ~-4 gravel
setblock ~9 ~-1 ~0 gravel
setblock ~13 ~-1 ~3 gravel
setblock ~16 ~-1 ~6 rooted_dirt
setblock ~-2 ~-1 ~-10 gravel
setblock ~1 ~-1 ~-12 coarse_dirt
# Growth along the edges
setblock ~-10 ~ ~1 fern
setblock ~-11 ~ ~4 short_grass
setblock ~-11 ~ ~8 fern
setblock ~-12 ~ ~6 azalea
setblock ~-13 ~ ~2 short_grass
setblock ~-9 ~ ~-2 oxeye_daisy
setblock ~-10 ~ ~-4 short_grass
setblock ~-8 ~ ~-6 blue_orchid
setblock ~-12 ~ ~-7 fern
setblock ~-9 ~ ~-9 short_grass
setblock ~-6 ~ ~-10 allium
setblock ~-4 ~ ~-9 short_grass
setblock ~4 ~ ~-9 short_grass
setblock ~6 ~ ~-10 oxeye_daisy
setblock ~8 ~ ~-8 fern
setblock ~9 ~ ~-5 short_grass
setblock ~11 ~ ~-6 blue_orchid
setblock ~13 ~ ~-3 short_grass
setblock ~14 ~ ~0 fern
setblock ~18 ~ ~2 short_grass
setblock ~19 ~ ~5 azalea
setblock ~18 ~ ~9 fern
setblock ~12 ~ ~11 short_grass
setblock ~10 ~ ~10 oxeye_daisy
setblock ~-12 ~ ~11 mossy_cobblestone
setblock ~-13 ~ ~11 mossy_cobblestone_slab
setblock ~-13 ~ ~12 moss_block
setblock ~17 ~ ~-6 mossy_cobblestone
setblock ~18 ~ ~-6 mossy_cobblestone_slab
place feature minecraft:spruce ~-16 ~ ~7
place feature minecraft:fancy_oak ~-15 ~ ~16
place feature minecraft:spruce ~3 ~ ~17
place feature minecraft:spruce ~9 ~ ~16
place feature minecraft:fancy_oak ~19 ~ ~14
place feature minecraft:spruce ~-17 ~ ~-6
place feature minecraft:spruce ~20 ~ ~-3
