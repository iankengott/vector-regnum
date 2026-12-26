kill @e[type=!player]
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
fill 194 -60 206 206 -60 218 sand replace air
fill 200 -60 206 200 -60 206 air
tp Dev 200.5 -60 204.5 0 39
tp Mate 220.5 -54 212.5 90 12
execute as Dev at @s run vectorregnum mana refill
