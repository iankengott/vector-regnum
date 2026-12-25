setblock 200 -60 203 air
clear @a
execute as @a[name=Dev] at @s run vectorregnum mana refill
execute as @a[name=Dev] at @s run vectorregnum circle new gaze
execute as @a[name=Dev] at @s run vectorregnum circle size 1 8
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ELEMENT_DARK
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_FORCE_ATTENTION
execute as @a[name=Dev] at @s run vectorregnum circle params 0 1 16 45 0.5 40
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 EXECUTE
function scene:aside
