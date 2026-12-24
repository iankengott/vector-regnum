function scene:reset
fill 197 -60 205 204 -56 206 stone
fill 199 -59 205 200 -58 205 deepslate
execute as @a[name=Dev] at @s run vectorregnum circle new dig
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_RAYCAST_BLOCK
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_SET_RADIUS
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 1 4
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_BREAK_BLOCKS
execute as @a[name=Dev] at @s run vectorregnum circle params 0 2 text:safe
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 EXECUTE
tp @a[name=Dev] 200.5 -60 200.5 0 0
