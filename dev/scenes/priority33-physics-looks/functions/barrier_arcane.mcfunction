function scene:reset
summon husk 203.5 -60 201.5 {Tags:["mark"],Silent:1b,PersistenceRequired:1b,NoAI:1b}
function scene:under
execute as @a[name=Dev] at @s run vectorregnum circle new aegis
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_ELEMENT_ARCANE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_SHAPE_BARRIER
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 VM_SEM_SET_MAGNITUDE
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 3 2
execute as @a[name=Dev] at @s run vectorregnum circle place 0 4 VM_SEM_SET_DURATION
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 4 300
execute as @a[name=Dev] at @s run vectorregnum circle place 0 5 EXECUTE
function scene:home
function scene:near
