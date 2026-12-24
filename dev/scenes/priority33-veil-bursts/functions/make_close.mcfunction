function scene:reset
execute as @a[name=Dev] at @s run vectorregnum circle new fire
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_FIRE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 4 VM_SEM_SET_RADIUS
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 4 3
execute as @a[name=Dev] at @s run vectorregnum circle place 0 5 VM_SEM_SET_MAGNITUDE
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 5 3
execute as @a[name=Dev] at @s run vectorregnum circle place 0 6 VM_SEM_SET_TARGET_LIMIT
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 6 6
execute as @a[name=Dev] at @s run vectorregnum circle place 0 7 VM_SEM_APPLY_EXPLOSION
execute as @a[name=Dev] at @s run vectorregnum circle place 0 8 EXECUTE
tp @a[name=Dev] 200.5 -60 200.5 0 6
summon husk 200.5 -60 202.7 {Tags:["mark"],Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:500f,NoAI:1b,attributes:[{id:"minecraft:generic.max_health",base:500},{id:"minecraft:generic.knockback_resistance",base:1}]}
tp @a[name=Dev] 200.5 -60 200.5 0 12
