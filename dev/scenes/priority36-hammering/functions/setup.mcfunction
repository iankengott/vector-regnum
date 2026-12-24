gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule commandBlockOutput false
gamerule sendCommandFeedback false
time set 14500
weather clear
gamemode survival @a
clear @a
forceload add 170 170 230 230
fill 172 -61 172 228 -61 228 light_gray_concrete
setblock 200 -60 202 smooth_stone
item replace entity @a hotbar.0 with vector_regnum:smith_hammer[vector_regnum:alloy={ingots:{iron:8},heat:256.0}]
item replace entity @a hotbar.1 with vector_regnum:goliath_maul[vector_regnum:alloy={ingots:{iron:8},heat:256.0}]
item replace entity @a hotbar.2 with vector_regnum:runecarver_hammer
item replace entity @a weapon.offhand with vector_regnum:resonance_lens
tp @a 200.5 -60 200.5 0 19
