difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
time set 14000
weather clear
gamemode creative @a
clear @a
forceload add 180 180 230 230
fill 180 -61 180 230 -61 230 smooth_stone
fill 180 -60 180 230 -40 230 air
# A rod, a copper line on glass, a lamp in it, and damp earth at the end
fill 196 -60 206 205 -60 206 glass
fill 196 -59 206 205 -59 206 copper_block
setblock 196 -58 206 lightning_rod
setblock 202 -59 206 redstone_lamp
fill 205 -61 206 205 -60 206 mud
setblock 205 -60 206 copper_block
tp @a 200.5 -60 199.5 0 2
