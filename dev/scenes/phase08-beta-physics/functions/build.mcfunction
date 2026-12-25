difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
time set 14000
weather clear
gamemode survival @a
clear @a
forceload add 180 180 230 230
fill 180 -61 180 230 -61 230 grass_block
fill 180 -60 180 230 -50 230 air
# Iron shard: a full crystal
setblock 200 -60 203 vector_regnum:mana_crystal_node[charge=8]
tp @a 200.5 -60 200.5 0 24
