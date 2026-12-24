gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule commandBlockOutput false
gamerule sendCommandFeedback false
time set 4000
weather clear
gamemode creative @a
clear @a
forceload add 180 170 220 220
fill 190 -61 185 215 -61 215 stone_bricks
fill 195 -60 206 211 -56 206 white_concrete
setblock 196 -60 203 vector_regnum:engraved_spell_circle
setblock 198 -60 203 vector_regnum:carved_spell_tablet
setblock 200 -60 203 vector_regnum:mana_crystal_node[affinity=arcane,charge=8,growth_stage=3]
setblock 202 -60 203 vector_regnum:automation_relay
setblock 204 -60 203 vector_regnum:crystal_vial[affinity=fire]
setblock 206 -60 203 vector_regnum:runed_mana_cell[affinity=water]
setblock 208 -60 203 vector_regnum:resonant_vault[affinity=nature]
setblock 196 -60 200 vector_regnum:mana_crystal_node[affinity=water,charge=0,growth_stage=0]
setblock 198 -60 200 vector_regnum:mana_crystal_node[affinity=fire,charge=3,growth_stage=1]
setblock 200 -60 200 vector_regnum:mana_crystal_node[affinity=nature,charge=6,growth_stage=2]
setblock 202 -60 200 vector_regnum:raw_crystal_conduit
setblock 204 -60 200 vector_regnum:runed_conduit
setblock 206 -60 200 vector_regnum:resonant_conduit
setblock 208 -60 200 vector_regnum:oracle_signal
setblock 210 -60 200 vector_regnum:raw_crystal_conduit[powered=true]
setblock 210 -60 203 vector_regnum:mage_light
effect give @a night_vision infinite 0 true
tp @a 203 -57.5 193.5 0 24
