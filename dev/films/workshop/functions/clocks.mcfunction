# Two furnaces that start at the same moment
setblock ~-4 ~ ~-6 air
setblock ~5 ~ ~-6 air
setblock ~-4 ~ ~-6 furnace[facing=north]{CookTimeTotal:200s,Items:[{Slot:0b,id:"minecraft:raw_iron",count:8},{Slot:1b,id:"minecraft:coal",count:2}]}
setblock ~5 ~ ~-6 furnace[facing=north]{CookTimeTotal:200s,Items:[{Slot:0b,id:"minecraft:raw_iron",count:8},{Slot:1b,id:"minecraft:coal",count:2}]}
