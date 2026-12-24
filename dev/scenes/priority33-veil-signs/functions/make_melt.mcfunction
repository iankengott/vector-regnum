function scene:reset
setblock 200 -61 203 waxed_cut_copper
setblock 200 -60 203 waxed_cut_copper
setblock 200 -60 200 barrier
setblock 199 -59 203 structure_void
setblock 201 -59 203 structure_void
setblock 200 -59 202 structure_void
setblock 200 -59 204 structure_void
setblock 200 -59 203 ice
execute as @a[name=Dev] at @s run vectorregnum circle new melt
execute as @a[name=Dev] at @s run vectorregnum circle size 1 8
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_HEAT
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 0 160
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 EXECUTE
tp @a[name=Dev] 200.5 -59 200.2 0 38
