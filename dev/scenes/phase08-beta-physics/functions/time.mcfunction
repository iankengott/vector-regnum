kill @e[type=husk]
fill 196 -61 201 206 -61 212 grass_block
fill 196 -60 201 206 -56 212 air
setblock 200 -60 206 stone
setblock 199 -60 207 furnace[facing=north]{CookTimeTotal:200s,Items:[{Slot:0b,id:"minecraft:raw_iron",count:8},{Slot:1b,id:"minecraft:coal",count:2}]}
setblock 207 -60 207 furnace[facing=north]{CookTimeTotal:200s,Items:[{Slot:0b,id:"minecraft:raw_iron",count:8},{Slot:1b,id:"minecraft:coal",count:2}]}
tp @a 200.5 -60 200.5 0 12
