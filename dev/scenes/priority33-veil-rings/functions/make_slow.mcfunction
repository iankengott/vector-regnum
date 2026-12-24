function scene:reset
function scene:husks5
function scene:under
execute as @a[name=Dev] at @s run vectorregnum circle new hold
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_SELECT_NEARBY_ENTITIES
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 1 6
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_FILTER_HOSTILE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 VM_SEM_ELEMENT_WATER
execute as @a[name=Dev] at @s run vectorregnum circle place 0 4 VM_SEM_SHAPE_AURA
execute as @a[name=Dev] at @s run vectorregnum circle place 0 5 VM_SEM_SET_TARGET_LIMIT
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 5 6
execute as @a[name=Dev] at @s run vectorregnum circle place 0 6 VM_SEM_SET_DURATION
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 6 120
execute as @a[name=Dev] at @s run vectorregnum circle place 0 7 VM_SEM_APPLY_SLOW
execute as @a[name=Dev] at @s run vectorregnum circle place 0 8 EXECUTE
tp @a[name=Dev] 200.5 -60 201.6 0 12
