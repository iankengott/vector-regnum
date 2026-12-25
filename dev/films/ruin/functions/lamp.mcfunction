# Mage light where Mira looks, for a minute
execute as Mira at @s run vectorregnum circle new lamp
execute as Mira at @s run vectorregnum circle size 1 8
execute as Mira at @s run vectorregnum circle place 0 0 VM_SEM_RAYCAST_BLOCK
execute as Mira at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
execute as Mira at @s run vectorregnum circle parameter 0 1 1
execute as Mira at @s run vectorregnum circle place 0 2 VM_SEM_SET_DURATION
execute as Mira at @s run vectorregnum circle parameter 0 2 1200
execute as Mira at @s run vectorregnum circle place 0 3 VM_SEM_PLACE_LIGHT
execute as Mira at @s run vectorregnum circle place 0 4 EXECUTE
