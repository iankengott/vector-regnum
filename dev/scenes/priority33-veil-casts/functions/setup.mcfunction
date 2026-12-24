difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
time set 14500
weather clear
gamemode creative @a
clear @a
forceload add 170 170 230 230
fill 172 -61 172 228 -61 228 grass_block
fill 172 -60 172 228 -51 228 air
fill 196 -60 212 206 -56 212 stone_bricks
setblock 205 -60 206 oak_stairs
setblock 196 -60 208 white_concrete
function scene:front
execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose hand
