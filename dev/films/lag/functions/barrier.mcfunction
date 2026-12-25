# An arcane barrier for 20 seconds
execute as Mira at @s run tp @s ~ ~ ~ ~ 90
execute as Mira at @s run vectorregnum circle new barrier
execute as Mira at @s run vectorregnum circle size 1 8
execute as Mira at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as Mira at @s run vectorregnum circle place 0 1 VM_SEM_ELEMENT_ARCANE
execute as Mira at @s run vectorregnum circle place 0 2 VM_SEM_SHAPE_BARRIER
execute as Mira at @s run vectorregnum circle place 0 3 VM_SEM_SET_MAGNITUDE
execute as Mira at @s run vectorregnum circle parameter 0 3 4
execute as Mira at @s run vectorregnum circle place 0 4 VM_SEM_SET_DURATION
execute as Mira at @s run vectorregnum circle parameter 0 4 400
execute as Mira at @s run vectorregnum circle place 0 5 EXECUTE
