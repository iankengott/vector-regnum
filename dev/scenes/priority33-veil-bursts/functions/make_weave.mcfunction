function scene:reset
fill 197 -60 204 204 -57 204 dirt
execute as @a[name=Dev] at @s run vectorregnum circle new weave
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_RAYCAST_BLOCK
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_TRANSMUTE_BLOCK
execute as @a[name=Dev] at @s run vectorregnum circle params 0 1 text:minecraft:stone
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 EXECUTE
tp @a[name=Dev] 200.5 -60 200.5 0 0
