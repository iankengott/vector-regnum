difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule naturalRegeneration false
gamerule fallDamage false
gamerule doMobLoot false
gamerule mobGriefing false
gamerule doFireTick false
time set 14000
weather clear
gamemode creative Dev
effect clear Dev
effect give Dev minecraft:instant_health 1 3 true
effect give Dev minecraft:saturation 1 20 true
execute as Dev at @s run vectorregnum casting forget
clear Dev
attribute Dev minecraft:generic.knockback_resistance base set 1
tp Dev ~0.5 ~ ~14.5 180 0
item replace entity Dev armor.chest with vector_regnum:starfall_robe
item replace entity Dev armor.legs with vector_regnum:starfall_skirts
item replace entity Dev armor.feet with vector_regnum:starfall_boots
gamemode creative Mira
effect clear Mira
effect give Mira minecraft:instant_health 1 3 true
effect give Mira minecraft:saturation 1 20 true
execute as Mira at @s run vectorregnum casting forget
clear Mira
attribute Mira minecraft:generic.knockback_resistance base set 1
tp Mira ~1.5 ~ ~14.5 180 0
item replace entity Mira armor.chest with vector_regnum:rootbound_robe
item replace entity Mira armor.legs with vector_regnum:rootbound_skirts
item replace entity Mira armor.feet with vector_regnum:rootbound_boots
kill @e[type=item]
