# The whole set, about 36300 commands. Run it at the spot, facing south. Written by make_build.py
forceload add ~-62 ~-60 ~61 ~119
gamerule doTileDrops false
gamerule randomTickSpeed 0
function scene:build_clear
function scene:build_earth
function scene:build_floor
function scene:build_stands
function scene:build_wall
function scene:build_gate
function scene:build_growth
function scene:build_edge
kill @e[type=item,distance=..150]
kill @e[type=falling_block,distance=..150]
