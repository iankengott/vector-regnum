difficulty peaceful
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule doWeatherCycle false
gamerule commandBlockOutput false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
gamerule randomTickSpeed 0
gamerule announceAdvancements false
weather clear
gamemode survival @a[name=Dev]
forceload add 170 170 230 230
function scene:night
function scene:reset
execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose hand
