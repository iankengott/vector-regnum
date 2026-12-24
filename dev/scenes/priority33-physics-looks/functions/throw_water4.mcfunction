function scene:reset
execute as @a[name=Dev] at @s run vectorregnum circle new thrown
execute as @a[name=Dev] at @s run vectorregnum circle size 1 8
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_WATER
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 4 VM_SEM_SET_MAGNITUDE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 5 VM_SEM_APPLY_DAMAGE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 6 EXECUTE
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 4 4
function scene:far
