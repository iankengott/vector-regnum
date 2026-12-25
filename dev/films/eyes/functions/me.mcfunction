# Eye is the caster, with nothing in the hands
difficulty easy
gamerule naturalRegeneration false
gamerule fallDamage false
gamerule doMobLoot false
gamerule mobGriefing false
gamerule doFireTick false
time set 14000
weather clear
gamemode creative Eye
effect clear Eye
clear Eye
execute as Eye at @s run vectorregnum casting forget
attribute Eye minecraft:generic.knockback_resistance base set 1
item replace entity Eye armor.head with vector_regnum:starfall_hat
item replace entity Eye armor.chest with vector_regnum:starfall_robe
kill @e[type=husk]
kill @e[type=item]
