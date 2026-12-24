function scene:reset
function scene:pushers
function scene:under
execute as @a at @s run vectorregnum circle new ward
execute as @a at @s run vectorregnum circle size 1 16
execute as @a at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a at @s run vectorregnum circle place 0 1 VM_SEM_SELECT_NEARBY_ENTITIES
execute as @a at @s run vectorregnum circle parameter 0 1 4
execute as @a at @s run vectorregnum circle place 0 2 VM_SEM_FILTER_HOSTILE
execute as @a at @s run vectorregnum circle place 0 3 VM_SEM_SET_MAGNITUDE
execute as @a at @s run vectorregnum circle parameter 0 3 2.5
execute as @a at @s run vectorregnum circle place 0 4 VM_SEM_APPLY_IMPULSE
execute as @a at @s run vectorregnum circle params 0 4 text:direction text:away
execute as @a at @s run vectorregnum circle place 0 5 VM_SEM_SET_DURATION
execute as @a at @s run vectorregnum circle parameter 0 5 80
execute as @a at @s run vectorregnum circle place 0 6 EXECUTE
function scene:home
