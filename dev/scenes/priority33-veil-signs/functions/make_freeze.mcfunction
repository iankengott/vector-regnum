function scene:reset
setblock 200 -61 203 copper_block
setblock 200 -60 203 copper_block
setblock 200 -60 200 barrier
setblock 199 -59 203 structure_void
setblock 201 -59 203 structure_void
setblock 200 -59 202 structure_void
setblock 200 -59 204 structure_void
setblock 200 -59 203 water
execute as @a[name=Dev] at @s run vectorregnum circle new freeze
execute as @a[name=Dev] at @s run vectorregnum circle size 1 8
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_LINK
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 0 1
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_PUMP
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 1 128
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 EXECUTE
tp @a[name=Dev] 200.5 -59 200.2 0 38
