function scene:reset
function scene:husks4
function scene:under
execute as @a at @s run vectorregnum circle new chain
execute as @a at @s run vectorregnum circle size 1 16
execute as @a at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_TARGET
execute as @a at @s run vectorregnum circle place 0 1 VM_SEM_SELECT_NEARBY_ENTITIES
execute as @a at @s run vectorregnum circle parameter 0 1 7
execute as @a at @s run vectorregnum circle place 0 2 VM_SEM_FILTER_HOSTILE
execute as @a at @s run vectorregnum circle place 0 3 VM_SEM_ELEMENT_ICE
execute as @a at @s run vectorregnum circle place 0 4 VM_SEM_REPEAT_BOUNDED
execute as @a at @s run vectorregnum circle parameter 0 4 4
execute as @a at @s run vectorregnum circle place 0 5 VM_SEM_APPLY_SLOW
execute as @a at @s run vectorregnum circle place 0 6 VM_SEM_APPLY_DAMAGE
execute as @a at @s run vectorregnum circle place 0 7 EXECUTE
function scene:home
