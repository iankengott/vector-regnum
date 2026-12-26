setblock 200 -62 206 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 202 -62 206 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 203 -62 207 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 204 -62 208 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 205 -62 209 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 206 -62 211 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 206 -62 213 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 205 -62 214 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 205 -62 216 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 204 -62 217 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 202 -62 218 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 200 -62 218 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 198 -62 218 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 196 -62 217 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 195 -62 216 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 195 -62 214 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 194 -62 213 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 194 -62 211 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 195 -62 209 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 196 -62 208 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 197 -62 207 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
setblock 198 -62 206 vector_regnum:resonant_vault[affinity=light]{stored_mana:8000,affinity:"light"}
tp Dev 200.5 -60 210.5 0 45
item replace entity Dev weapon.mainhand with air
gamemode creative Dev
execute as Dev at @s run vectorregnum mana refill
execute as Dev at @s run vectorregnum casting choose hand
execute as Dev at @s run vectorregnum circle new upward
execute as Dev at @s run vectorregnum circle size 2 24
execute as Dev at @s run vectorregnum circle place 0 0 VM_AXIS
execute as Dev at @s run vectorregnum circle params 0 0 2
execute as Dev at @s run vectorregnum circle place 0 1 VM_JET
execute as Dev at @s run vectorregnum circle params 0 1 1
execute as Dev at @s run vectorregnum circle place 0 2 EXECUTE
execute as Dev at @s run vectorregnum circle bind engraving
setblock 200 -60 212 vector_regnum:engraved_spell_circle
data modify block 200 -60 212 vector_regnum_artifact set from entity Dev SelectedItem.components."minecraft:custom_data".vector_regnum_artifact
item replace entity Dev weapon.mainhand with air
gamemode survival Dev
