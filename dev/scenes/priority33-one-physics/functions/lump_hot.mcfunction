kill @e[type=item]
setblock 220 -60 190 smooth_stone
fill 219 -61 193 221 -61 195 stone
summon item 220.5 -58.9 190.5 {Age:-32768,PickupDelay:32767,Item:{id:"vector_regnum:alloy_ingot",count:1,components:{"vector_regnum:alloy":{ingots:{iron:1},heat:950.0}}}}
summon item 222.5 -59.9 190.5 {Age:-32768,PickupDelay:32767,Item:{id:"vector_regnum:alloy_ingot",count:1,components:{"vector_regnum:alloy":{ingots:{iron:12},heat:950.0}}}}
tp @a 221.5 -60 187.5 0 25
