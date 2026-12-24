difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
gamerule fallDamage false
gamerule mobGriefing true
gamerule doMobLoot false
gamerule announceAdvancements false
weather clear
gamemode survival @a[name=Dev]
gamemode creative @a[name=Mate]
forceload add 170 170 230 230
function scene:night
function scene:reset
attribute @a[name=Dev,limit=1] minecraft:generic.knockback_resistance base set 1
execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose hand
