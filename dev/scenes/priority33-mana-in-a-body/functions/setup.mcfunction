difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
time set 18000
weather clear
gamemode creative @a
clear @a
forceload add 170 170 230 230
fill 172 -61 172 228 -61 228 smooth_stone
fill 172 -60 172 228 -51 228 air
fill 206 -60 199 210 -57 203 glass
fill 207 -60 200 209 -57 202 water
setblock 200 -59 203 vector_regnum:mana_crystal_node
tp @a[name=Dev] 200.5 -60 200.5 0 8
tp @a[name=Mate] 204.5 -60 206.5 146 12
item replace entity @a[name=Dev] weapon.mainhand with vector_regnum:mana_crystal_shard 64
