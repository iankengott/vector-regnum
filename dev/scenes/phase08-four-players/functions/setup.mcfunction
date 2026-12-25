difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
gamerule fallDamage false
gamerule announceAdvancements false
gamerule keepInventory true
time set 14000
weather clear
gamemode survival @a
clear @a
forceload add 180 180 220 220
fill 180 -61 180 220 -61 220 smooth_stone
fill 180 -60 180 220 -52 220 air
execute as @a at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose hand
execute as @a[name=Mate] at @s run vectorregnum casting choose finger
execute as @a[name=Kin] at @s run vectorregnum casting choose hand
execute as @a[name=Sage] at @s run vectorregnum casting choose finger
item replace entity @a weapon.mainhand with vector_regnum:mana_crystal_shard 16
setblock 200 -59 197 vector_regnum:mana_crystal_node
setblock 200 -59 203 vector_regnum:mana_crystal_node
setblock 197 -59 200 vector_regnum:mana_crystal_node
setblock 203 -59 200 vector_regnum:mana_crystal_node
function scene:home
