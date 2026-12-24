function scene:reset
summon husk 196.5 -60 206.5 {Tags:["mark"],Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:500f,NoAI:1b,UUID:[I;33,2,2,2],attributes:[{id:"minecraft:generic.max_health",base:500},{id:"minecraft:generic.knockback_resistance",base:1}]}
summon husk 198.5 -60 206.5 {Tags:["mark"],Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:500f,UUID:[I;33,3,3,3],attributes:[{id:"minecraft:generic.max_health",base:500},{id:"minecraft:generic.movement_speed",base:0}]}
function scene:under
execute as @a at @s run vectorregnum circle new keep
execute as @a at @s run vectorregnum circle size 1 8
execute as @a at @s run vectorregnum circle place 0 0 VM_DURATION
execute as @a at @s run vectorregnum circle parameter 0 0 100
execute as @a at @s run vectorregnum circle place 0 1 VM_PUSH_ENTITY
execute as @a at @s run vectorregnum circle params 0 1 text:00000021-0000-0003-0000-000300000003
execute as @a at @s run vectorregnum circle place 0 2 VM_PUSH_ENTITY
execute as @a at @s run vectorregnum circle params 0 2 text:00000021-0000-0002-0000-000200000002
execute as @a at @s run vectorregnum circle place 0 3 VM_PUSH_NUMBER
execute as @a at @s run vectorregnum circle parameter 0 3 8
execute as @a at @s run vectorregnum circle place 0 4 VM_KEEP_DISTANCE
execute as @a at @s run vectorregnum circle params 0 4 400 0
execute as @a at @s run vectorregnum circle place 0 5 EXECUTE
function scene:home
