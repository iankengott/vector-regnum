difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
gamerule doMobLoot false
gamerule announceAdvancements false
weather clear
gamemode creative @a
forceload add 170 170 230 230
function scene:night
function scene:reset
execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose hand
