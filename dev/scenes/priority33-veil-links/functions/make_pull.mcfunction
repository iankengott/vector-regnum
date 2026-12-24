function scene:reset
setblock 204 -61 206 sea_lantern
summon husk 196.5 -60 206.5 {Tags:["mark"],Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:500f,UUID:[I;33,1,1,1],attributes:[{id:"minecraft:generic.max_health",base:500},{id:"minecraft:generic.movement_speed",base:0}]}
function scene:under
execute as @a at @s run vectorregnum circle new pull
execute as @a at @s run vectorregnum circle size 1 8
execute as @a at @s run vectorregnum circle place 0 0 VM_DURATION
execute as @a at @s run vectorregnum circle parameter 0 0 80
execute as @a at @s run vectorregnum circle place 0 1 VM_PUSH_ENTITY
execute as @a at @s run vectorregnum circle params 0 1 text:00000021-0000-0001-0000-000100000001
execute as @a at @s run vectorregnum circle place 0 2 VM_PUSH_POINT
execute as @a at @s run vectorregnum circle params 0 2 204.5 -60 206.5
execute as @a at @s run vectorregnum circle place 0 3 VM_PUSH_NUMBER
execute as @a at @s run vectorregnum circle parameter 0 3 0.2
execute as @a at @s run vectorregnum circle place 0 4 VM_MOVE_TOWARD
execute as @a at @s run vectorregnum circle params 0 4 400 0
execute as @a at @s run vectorregnum circle place 0 5 EXECUTE
function scene:home
