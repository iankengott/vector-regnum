function scene:reset
fill 200 -61 204 203 -61 204 waxed_copper_block
fill 203 -61 205 203 -61 207 waxed_copper_block
setblock 201 -59 201 barrier
function scene:under
execute as @a at @s run vectorregnum circle new heat
execute as @a at @s run vectorregnum circle size 1 8
execute as @a at @s run vectorregnum circle place 0 0 VM_HEAT
execute as @a at @s run vectorregnum circle parameter 0 0 256
execute as @a at @s run vectorregnum circle place 0 1 VM_LINK
execute as @a at @s run vectorregnum circle parameter 0 1 6
execute as @a at @s run vectorregnum circle place 0 2 VM_SPAN
execute as @a at @s run vectorregnum circle parameter 0 2 3
execute as @a at @s run vectorregnum circle place 0 3 VM_TURN
execute as @a at @s run vectorregnum circle parameter 0 3 4
execute as @a at @s run vectorregnum circle place 0 4 VM_SPAN
execute as @a at @s run vectorregnum circle parameter 0 4 3
execute as @a at @s run vectorregnum circle place 0 5 VM_CONDUCT
execute as @a at @s run vectorregnum circle parameter 0 5 128
execute as @a at @s run vectorregnum circle place 0 6 EXECUTE
tp @a 200.5 -60 200.5 0 22
