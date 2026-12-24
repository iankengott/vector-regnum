difficulty easy
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule sendCommandFeedback false
gamerule naturalRegeneration false
time set 5000
weather clear
gamemode creative @a
clear @a
forceload add 170 170 230 230
fill 172 -61 172 228 -61 228 grass_block
fill 172 -60 172 228 -51 228 air
fill 194 -60 214 208 -56 214 stone_bricks
kill @e[type=husk]
summon husk 200.5 -60 209.5 {Tags:["mark"],NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:500f,attributes:[{id:"minecraft:generic.max_health",base:500},{id:"minecraft:generic.knockback_resistance",base:1}]}
tp @a[name=Dev] 200.5 -60 200.5 0 3
tp @a[name=Mate] 199.2 -60 201.75 -137 20
attribute @a[name=Mate,limit=1] minecraft:generic.movement_speed base set 0
execute as @a[name=Dev] at @s run vectorregnum mana refill
execute as @a[name=Dev] at @s run vectorregnum circle new fire
execute as @a[name=Dev] at @s run vectorregnum circle size 1 8
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_FIRE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 4 VM_SEM_SET_MAGNITUDE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 5 VM_SEM_APPLY_DAMAGE
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 4 1
execute as @a[name=Dev] at @s run vectorregnum circle place 0 6 EXECUTE
