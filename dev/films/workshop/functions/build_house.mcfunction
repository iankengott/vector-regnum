# Floor: deepslate where sparks fall, planks on the other side
fill ~-9 ~-1 ~3 ~-2 ~-1 ~11 deepslate_bricks
fill ~-1 ~-1 ~3 ~8 ~-1 ~11 spruce_planks
fill ~-1 ~-1 ~3 ~8 ~-1 ~3 stone_bricks
setblock ~-7 ~-1 ~5 cracked_deepslate_bricks
setblock ~-4 ~-1 ~4 cracked_deepslate_bricks
setblock ~-3 ~-1 ~7 cobbled_deepslate
setblock ~-6 ~-1 ~6 cobbled_deepslate
setblock ~-5 ~-1 ~7 cracked_deepslate_bricks
setblock ~-2 ~-1 ~4 deepslate_tiles
setblock ~2 ~-1 ~3 cracked_stone_bricks
setblock ~5 ~-1 ~3 mossy_stone_bricks
setblock ~3 ~-1 ~4 dark_oak_planks
setblock ~0 ~-1 ~8 dark_oak_planks
setblock ~6 ~-1 ~9 dark_oak_planks
# Back wall and west wall: stone below, mud brick above
fill ~-9 ~ ~11 ~8 ~1 ~11 cobblestone
fill ~-9 ~2 ~11 ~8 ~3 ~11 mud_bricks
fill ~-9 ~ ~4 ~-9 ~1 ~10 cobblestone
fill ~-9 ~2 ~4 ~-9 ~3 ~10 mud_bricks
setblock ~-3 ~1 ~11 mossy_cobblestone
setblock ~2 ~ ~11 mossy_cobblestone
setblock ~5 ~1 ~11 andesite
setblock ~0 ~1 ~11 stone
setblock ~-2 ~3 ~11 packed_mud
setblock ~4 ~2 ~11 packed_mud
setblock ~-9 ~1 ~5 andesite
setblock ~-9 ~ ~4 mossy_cobblestone
setblock ~-9 ~3 ~6 packed_mud
setblock ~1 ~2 ~11 glass_pane[east=true,west=true]
setblock ~6 ~2 ~11 glass_pane[east=true,west=true]
# A low wall to the yard with the lift
fill ~8 ~ ~8 ~8 ~ ~10 cobblestone
setblock ~8 ~1 ~8 cobblestone_slab
setblock ~8 ~1 ~9 mossy_cobblestone_slab
setblock ~8 ~1 ~10 cobblestone_slab
# Timber
fill ~-9 ~ ~3 ~-9 ~3 ~3 spruce_log
fill ~-2 ~ ~3 ~-2 ~3 ~3 spruce_log
fill ~8 ~ ~3 ~8 ~3 ~3 spruce_log
fill ~8 ~ ~7 ~8 ~3 ~7 spruce_log
fill ~-9 ~ ~11 ~-9 ~3 ~11 spruce_log
fill ~-4 ~ ~11 ~-4 ~3 ~11 spruce_log
fill ~-1 ~ ~11 ~-1 ~3 ~11 spruce_log
fill ~3 ~ ~11 ~3 ~3 ~11 spruce_log
fill ~8 ~ ~11 ~8 ~3 ~11 spruce_log
fill ~-9 ~4 ~3 ~8 ~4 ~3 stripped_spruce_log[axis=x]
fill ~-9 ~4 ~11 ~8 ~4 ~11 stripped_spruce_log[axis=x]
fill ~-9 ~4 ~4 ~-9 ~4 ~10 stripped_spruce_log[axis=z]
fill ~8 ~4 ~4 ~8 ~4 ~10 stripped_spruce_log[axis=z]
fill ~-2 ~4 ~4 ~-2 ~4 ~10 stripped_spruce_log[axis=z]
fill ~3 ~4 ~4 ~3 ~4 ~10 stripped_spruce_log[axis=z]
setblock ~-3 ~3 ~3 spruce_stairs[facing=west,half=top]
setblock ~-1 ~3 ~3 spruce_stairs[facing=west,half=top]
setblock ~-8 ~3 ~3 spruce_stairs[facing=west,half=top]
setblock ~7 ~3 ~3 spruce_stairs[facing=east,half=top]
# Gables
fill ~-9 ~5 ~4 ~-9 ~5 ~10 spruce_planks
fill ~-9 ~6 ~5 ~-9 ~6 ~9 spruce_planks
fill ~-9 ~7 ~6 ~-9 ~7 ~8 spruce_planks
setblock ~-9 ~8 ~7 spruce_planks
fill ~8 ~5 ~4 ~8 ~5 ~10 spruce_planks
fill ~8 ~6 ~5 ~8 ~6 ~9 spruce_planks
fill ~8 ~7 ~6 ~8 ~7 ~8 spruce_planks
setblock ~8 ~8 ~7 spruce_planks
# Roof
fill ~-10 ~4 ~2 ~9 ~4 ~2 dark_oak_stairs[facing=south]
fill ~-10 ~5 ~3 ~9 ~5 ~3 dark_oak_stairs[facing=south]
fill ~-10 ~6 ~4 ~9 ~6 ~4 dark_oak_stairs[facing=south]
fill ~-10 ~7 ~5 ~9 ~7 ~5 dark_oak_stairs[facing=south]
fill ~-10 ~8 ~6 ~9 ~8 ~6 dark_oak_stairs[facing=south]
fill ~-10 ~9 ~7 ~9 ~9 ~7 dark_oak_slab
fill ~-10 ~8 ~8 ~9 ~8 ~8 dark_oak_stairs[facing=north]
fill ~-10 ~7 ~9 ~9 ~7 ~9 dark_oak_stairs[facing=north]
fill ~-10 ~6 ~10 ~9 ~6 ~10 dark_oak_stairs[facing=north]
fill ~-10 ~5 ~11 ~9 ~5 ~11 dark_oak_stairs[facing=north]
fill ~-10 ~4 ~12 ~9 ~4 ~12 dark_oak_stairs[facing=north]
setblock ~-6 ~5 ~3 spruce_stairs[facing=south]
setblock ~1 ~6 ~4 spruce_stairs[facing=south]
setblock ~2 ~4 ~2 spruce_stairs[facing=south]
setblock ~-3 ~7 ~5 spruce_stairs[facing=south]
setblock ~6 ~5 ~3 mossy_cobblestone_stairs[facing=south]
# Hearth, hood and chimney
fill ~-8 ~ ~8 ~-5 ~ ~10 cobblestone
fill ~-7 ~ ~8 ~-6 ~ ~8 stone_bricks
fill ~-7 ~ ~9 ~-6 ~ ~9 magma_block
fill ~-8 ~1 ~9 ~-8 ~2 ~10 stone_bricks
fill ~-5 ~1 ~9 ~-5 ~2 ~10 stone_bricks
fill ~-7 ~1 ~10 ~-6 ~2 ~10 bricks
fill ~-8 ~3 ~9 ~-5 ~3 ~10 stone_bricks
fill ~-8 ~3 ~8 ~-5 ~3 ~8 stone_brick_stairs[facing=south,half=bottom]
fill ~-7 ~4 ~9 ~-6 ~11 ~10 stone_bricks
setblock ~-7 ~8 ~9 cobblestone
setblock ~-6 ~10 ~9 mossy_cobblestone
setblock ~-6 ~2 ~10 cracked_stone_bricks
setblock ~-8 ~1 ~9 cracked_stone_bricks
setblock ~-7 ~1 ~9 campfire[lit=true,facing=north]
setblock ~-6 ~1 ~9 campfire[lit=true,facing=north]
setblock ~-7 ~12 ~9 cobblestone_wall
setblock ~-6 ~12 ~10 cobblestone_wall
setblock ~-6 ~12 ~9 campfire[lit=true]
setblock ~-7 ~12 ~10 cobblestone_slab
# Around the fire
setblock ~-4 ~ ~9 lava_cauldron
setblock ~-4 ~ ~10 coal_block
setblock ~-3 ~ ~10 coal_block
setblock ~-8 ~ ~7 spruce_log[axis=z]
setblock ~-8 ~ ~6 grindstone[face=floor,facing=east]
setblock ~-8 ~ ~4 barrel[facing=up]
setblock ~-8 ~1 ~4 candle[candles=3,lit=true]
setblock ~-3 ~ ~8 water_cauldron[level=3]
setblock ~-2 ~3 ~7 lantern[hanging=true]
setblock ~3 ~3 ~9 lantern[hanging=true]
setblock ~3 ~3 ~5 lantern[hanging=true]
setblock ~-6 ~3 ~5 chain[axis=y]
setblock ~-6 ~4 ~5 stripped_spruce_log[axis=x]
fill ~-8 ~4 ~5 ~-3 ~4 ~5 stripped_spruce_log[axis=x]
setblock ~-3 ~3 ~5 chain[axis=y]
# Bench along the back wall
setblock ~-1 ~ ~10 smithing_table
setblock ~0 ~ ~10 barrel[facing=north]
setblock ~1 ~ ~10 chiseled_bookshelf[facing=north,slot_0_occupied=true,slot_1_occupied=true,slot_3_occupied=true,slot_4_occupied=true]
setblock ~2 ~ ~10 crafting_table
setblock ~3 ~ ~10 barrel[facing=north]
setblock ~4 ~ ~10 bookshelf
setblock ~5 ~ ~10 bookshelf
setblock ~6 ~ ~10 barrel[facing=up]
setblock ~7 ~ ~10 barrel[facing=north]
setblock ~-1 ~1 ~10 candle[candles=2,lit=true]
setblock ~0 ~1 ~10 vector_regnum:crystal_vial{stored_mana:180,affinity:"arcane"}
setblock ~2 ~1 ~10 amethyst_cluster[facing=up]
setblock ~3 ~1 ~10 brewing_stand
setblock ~4 ~1 ~10 vector_regnum:mana_crystal_node[charge=8]
setblock ~6 ~1 ~10 vector_regnum:crystal_vial{stored_mana:120,affinity:"arcane"}
setblock ~7 ~1 ~10 candle[candles=4,lit=true]
setblock ~7 ~2 ~10 spruce_slab[type=top]
setblock ~7 ~3 ~10 potted_fern
setblock ~5 ~1 ~10 decorated_pot
# Tools on the walls
summon item_frame ~-3 ~2 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:goliath_maul",count:1,components:{"vector_regnum:alloy":{ingots:{iron:8},heat:256.0}}}}
summon item_frame ~-2 ~2 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:runecarver_hammer",count:1}}
summon item_frame ~0 ~2 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:smith_hammer",count:1,components:{"vector_regnum:alloy":{ingots:{copper:8},heat:256.0}}}}
summon item_frame ~0 ~3 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:alloy_staff",count:1,components:{"vector_regnum:alloy":{ingots:{copper:6,gold:2},heat:256.0}}}}
summon item_frame ~2 ~2 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:casting_gloves",count:1}}
summon item_frame ~2 ~3 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:resonance_lens",count:1}}
summon item_frame ~4 ~2 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:linked_rings",count:1,components:{"vector_regnum:alloy":{ingots:{copper:1,gold:3},order:1.0d}}}}
summon item_frame ~5 ~2 ~10 {Facing:2b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:smith_hammer",count:1,components:{"vector_regnum:alloy":{ingots:{gold:8},heat:256.0}}}}
summon item_frame ~-8 ~2 ~5 {Facing:5b,Fixed:1b,Tags:["workshop"],Item:{id:"vector_regnum:smith_hammer",count:1,components:{"vector_regnum:alloy":{ingots:{netherite:8},heat:256.0}}}}
summon item_frame ~-8 ~2 ~6 {Facing:5b,Fixed:1b,Tags:["workshop"],Item:{id:"minecraft:iron_pickaxe",count:1}}
summon item_frame ~-8 ~2 ~7 {Facing:5b,Fixed:1b,Tags:["workshop"],Item:{id:"minecraft:shears",count:1}}
# The anvil, long side between the two smiths
setblock ~-5 ~ ~5 anvil[facing=east]
# A stone butt for spells, out in the yard
fill ~-14 ~ ~-1 ~-14 ~2 ~1 cobblestone
setblock ~-14 ~2 ~1 mossy_cobblestone_slab
setblock ~-14 ~1 ~-1 target
setblock ~-14 ~1 ~0 target
# Yard
setblock ~-8 ~ ~1 barrel[facing=up]
setblock ~-7 ~ ~1 barrel[facing=west]
setblock ~-8 ~1 ~1 lantern
setblock ~-10 ~ ~6 spruce_log[axis=z]
setblock ~-10 ~ ~7 spruce_log[axis=z]
setblock ~-10 ~ ~8 spruce_log[axis=z]
setblock ~-10 ~1 ~7 spruce_log[axis=z]
setblock ~11 ~ ~9 hay_block[axis=x]
setblock ~12 ~ ~9 hay_block[axis=y]
setblock ~12 ~1 ~9 hay_block[axis=z]
setblock ~10 ~ ~7 composter
