# Everything for this reel. The spot must lie on multiples of eight in x, y and z, or the dams do not fit the cubes that hold mana.
scoreboard objectives add storm dummy
kill @e[type=marker,tag=storm_spot]
summon marker ~ ~ ~ {Tags:["storm_spot"]}
scoreboard players set eight storm 8
execute store result score x storm run data get entity @e[type=marker,tag=storm_spot,limit=1] Pos[0]
execute store result score y storm run data get entity @e[type=marker,tag=storm_spot,limit=1] Pos[1]
execute store result score z storm run data get entity @e[type=marker,tag=storm_spot,limit=1] Pos[2]
scoreboard players operation x storm %= eight storm
scoreboard players operation y storm %= eight storm
scoreboard players operation z storm %= eight storm
scoreboard players operation x storm += y storm
scoreboard players operation x storm += z storm
execute unless score x storm matches 0 run say STORM: the spot is not on multiples of eight, so the dams will not fit
gamerule doFireTick false
gamerule mobGriefing true
gamerule randomTickSpeed 0
function scene:land
function scene:river
function scene:tower
function scene:house
function scene:wire
function scene:dams
function scene:line
function scene:plants
kill @e[type=item,distance=..70]
