# Clean actors in their robes, with empty hands
difficulty easy
gamerule naturalRegeneration false
gamerule fallDamage false
gamerule mobGriefing false
weather clear
kill @e[type=armor_stand,tag=ruin]
gamemode creative Dev
effect clear Dev
clear Dev
tp Dev ~3.5 ~5 ~0.5 90 0
execute as Dev at @s run vectorregnum casting forget
item replace entity Dev armor.head with vector_regnum:starfall_hat
item replace entity Dev armor.chest with vector_regnum:starfall_robe
item replace entity Dev armor.legs with vector_regnum:starfall_skirts
item replace entity Dev armor.feet with vector_regnum:starfall_boots
gamemode creative Mira
effect clear Mira
clear Mira
tp Mira ~3.5 ~5 ~3.5 90 0
execute as Mira at @s run vectorregnum casting forget
item replace entity Mira armor.head with vector_regnum:rootbound_hat
item replace entity Mira armor.chest with vector_regnum:rootbound_robe
item replace entity Mira armor.legs with vector_regnum:rootbound_skirts
item replace entity Mira armor.feet with vector_regnum:rootbound_boots
