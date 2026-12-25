execute as @a at @s run vectorregnum circle new duel
execute as @a at @s run vectorregnum circle size 1 8
execute as @a at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_FIRE
execute as @a[name=Mate] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_ICE
execute as @a[name=Kin] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_EARTH
execute as @a[name=Sage] at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_ARCANE
execute as @a at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
execute as @a at @s run vectorregnum circle place 0 4 VM_SEM_SET_MAGNITUDE
execute as @a at @s run vectorregnum circle parameter 0 4 2
execute as @a at @s run vectorregnum circle place 0 5 VM_SEM_APPLY_DAMAGE
execute as @a at @s run vectorregnum circle place 0 6 EXECUTE
