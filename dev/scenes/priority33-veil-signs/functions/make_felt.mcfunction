function scene:reset
setblock 200 -61 203 waxed_exposed_copper
setblock 200 -60 203 waxed_exposed_copper
setblock 200 -60 200 barrier
execute as @a[name=Dev] at @s run vectorregnum circle new felt
execute as @a[name=Dev] at @s run vectorregnum circle size 1 8
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_HEAT
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 0 48
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 EXECUTE
tp @a[name=Dev] 200.5 -59 200.2 0 38
