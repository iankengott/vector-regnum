difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule announceAdvancements false
time set 14000
weather clear
gamemode survival @a
clear @a
forceload add 180 180 220 220
fill 180 -61 180 220 -61 220 smooth_stone
fill 180 -60 180 220 -52 220 air
setblock 200 -60 203 vector_regnum:mana_crystal_node
tp @a[name=Dev] 200.5 -60 200.5 0 2
tp @a[name=Mate] 206.5 -60 206.5 0 2
item replace entity @a[name=Dev] weapon.mainhand with vector_regnum:mana_crystal_shard 16
