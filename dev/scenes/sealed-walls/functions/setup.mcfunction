gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule commandBlockOutput false
time set 18000
weather clear
gamemode survival @a
clear @a
forceload add 180 170 220 220
tp @a 204.5 -60 191.5 0 -22
schedule function scene:build 60t
item replace entity @a hotbar.0 with vector_regnum:resonance_lens
item replace entity @a hotbar.1 with vector_regnum:alloy_ingot[vector_regnum:alloy={ingots:{copper:3,gold:1},order:0.95d,stress:0.0d,heat:256.0d,mana:0d}]
item replace entity @a hotbar.2 with vector_regnum:alloy_ingot[vector_regnum:alloy={ingots:{copper:3,gold:1},order:0.95d,stress:0.0d,heat:256.0d,mana:40d,grain:0.8d}]
item replace entity @a hotbar.3 with vector_regnum:alloy_ingot[vector_regnum:alloy={ingots:{copper:3,gold:1},order:0.95d,stress:0.0d,heat:256.0d,mana:120d,bound:{who:[I;940439953,-167562164,-1601161573,-1389718966],much:0.7d}}]
item replace entity @a hotbar.4 with vector_regnum:alloy_ingot[vector_regnum:alloy={ingots:{copper:3,gold:1},order:0.95d,stress:0.0d,heat:256.0d,mana:100d,own_mana:{who:[I;940439953,-167562164,-1601161573,-1389718966],much:90.0d}}]
item replace entity @a hotbar.5 with vector_regnum:alloy_ingot[vector_regnum:alloy={ingots:{copper:3,gold:1},order:0.95d,stress:0.0d,heat:256.0d,mana:0d,bound:{who:[I;1,2,3,4],much:0.7d}}]
tp @a 204.5 -60 191.5 0 -22
