# The rigs of FiveDevicesGameTests: a relay on copper, a store of mana behind it, a lever on the copper. Only the circle differs.
# Fridge, x 0 to 2: cold plate under the water, heat goes to the plate on the right
setblock ~1 ~-1 ~6 obsidian
setblock ~-1 ~ ~6 polished_deepslate
setblock ~0 ~ ~5 polished_deepslate
setblock ~0 ~ ~7 polished_deepslate
setblock ~1 ~ ~7 chiseled_deepslate
setblock ~2 ~ ~7 polished_deepslate
setblock ~0 ~ ~6 copper_block
setblock ~1 ~ ~6 copper_block
setblock ~2 ~ ~6 copper_block
setblock ~-1 ~1 ~6 glass
setblock ~0 ~1 ~5 glass
setblock ~0 ~1 ~7 glass
setblock ~1 ~1 ~6 vector_regnum:automation_relay
setblock ~0 ~1 ~6 water
setblock ~1 ~1 ~7 vector_regnum:resonant_vault{stored_mana:8000,affinity:"arcane"}
setblock ~1 ~ ~5 lever[face=wall,facing=north,powered=false]
setblock ~3 ~ ~6 polished_deepslate
# Furnace, x 4 and 5: a small open kiln over the hot plate
setblock ~4 ~-1 ~6 obsidian
setblock ~4 ~ ~6 copper_block
setblock ~5 ~ ~6 copper_block
setblock ~4 ~1 ~6 vector_regnum:automation_relay
setblock ~4 ~ ~7 chiseled_deepslate
setblock ~4 ~1 ~7 vector_regnum:resonant_vault{stored_mana:8000,affinity:"arcane"}
setblock ~4 ~ ~5 lever[face=wall,facing=north,powered=false]
fill ~5 ~ ~7 ~6 ~2 ~7 bricks
fill ~6 ~ ~6 ~6 ~2 ~6 bricks
setblock ~5 ~3 ~7 brick_stairs[facing=south]
setblock ~6 ~3 ~7 brick_wall
setblock ~6 ~3 ~6 brick_slab
# Lamp post in the yard: store, copper, relay, and room for the light under the cap
setblock ~10 ~-1 ~2 polished_deepslate
setblock ~10 ~ ~2 vector_regnum:resonant_vault{stored_mana:8000,affinity:"arcane"}
setblock ~10 ~1 ~2 copper_block
setblock ~10 ~2 ~2 vector_regnum:automation_relay
setblock ~10 ~3 ~2 air
setblock ~10 ~4 ~2 waxed_cut_copper_slab[type=bottom]
setblock ~10 ~5 ~2 air
setblock ~10 ~1 ~1 lever[face=wall,facing=north,powered=false]
# Lift: a crane whose stop beam ends the ride three blocks up
fill ~12 ~ ~7 ~12 ~6 ~7 spruce_log
fill ~16 ~ ~7 ~16 ~6 ~7 spruce_log
fill ~11 ~7 ~7 ~17 ~7 ~7 stripped_spruce_log[axis=x]
fill ~14 ~7 ~4 ~14 ~7 ~6 stripped_spruce_log[axis=z]
setblock ~13 ~6 ~7 spruce_stairs[facing=west,half=top]
setblock ~15 ~6 ~7 spruce_stairs[facing=east,half=top]
setblock ~14 ~6 ~4 chain[axis=y]
setblock ~14 ~5 ~4 lantern[hanging=true]
setblock ~14 ~6 ~5 chain[axis=y]
setblock ~14 ~5 ~5 stripped_dark_oak_log[axis=x]
setblock ~13 ~5 ~5 dark_oak_slab[type=top]
setblock ~15 ~5 ~5 dark_oak_slab[type=top]
setblock ~14 ~-1 ~5 obsidian
setblock ~14 ~ ~5 copper_block
setblock ~14 ~1 ~5 vector_regnum:automation_relay
setblock ~14 ~ ~6 chiseled_deepslate
setblock ~14 ~1 ~6 vector_regnum:resonant_vault{stored_mana:8000,affinity:"arcane"}
setblock ~14 ~ ~4 lever[face=wall,facing=north,powered=false]
setblock ~13 ~ ~5 cobblestone_slab
setblock ~15 ~ ~5 cobblestone_slab
setblock ~13 ~ ~6 cobblestone_wall
setblock ~15 ~ ~6 cobblestone_wall
setblock ~17 ~ ~4 barrel[facing=up]
setblock ~17 ~1 ~4 lantern
# What they work on
kill @e[tag=load,distance=..70]
summon item ~2.5 ~1.05 ~6.5 {Age:-32768,PickupDelay:32767,Tags:["workshop","load","sink"],Item:{id:"vector_regnum:alloy_ingot",count:1,components:{"vector_regnum:alloy":{ingots:{iron:4},heat:256.0}}}}
summon item ~5.5 ~1.05 ~6.5 {Age:-32768,PickupDelay:32767,Tags:["workshop","load","ore"],Item:{id:"minecraft:raw_iron",count:1}}
summon pig ~14.5 ~2 ~5.5 {Tags:["workshop","load","lift"],PersistenceRequired:1b,Silent:1b,Rotation:[150f,0f],attributes:[{id:"minecraft:generic.movement_speed",base:0}]}
# A furnace only smelts what its owner dropped
data modify entity @e[tag=ore,limit=1] Thrower set from entity Dev UUID
function scene:program_fridge
function scene:program_furnace
function scene:program_lamp
function scene:program_lift
