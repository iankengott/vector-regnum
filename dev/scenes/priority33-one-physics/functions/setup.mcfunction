difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
time set 18000
weather clear
gamemode survival @a
clear @a
forceload add 170 170 230 230
fill 172 -61 172 228 -61 228 stone
fill 172 -60 172 228 -51 228 air
fill 192 -60 206 194 -57 206 stone_bricks
fill 199 -60 206 201 -57 206 stone_bricks
fill 206 -60 206 208 -57 206 stone_bricks
execute as @a at @s run vectorregnum mana refill
tp @a 197 -60 201.5 0 -4
execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose hand
