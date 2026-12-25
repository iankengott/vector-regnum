# About 803 of the 900 mana that a full caster and a full orb have
execute as Dev at @s run tp @s ~ ~ ~ ~ 90
execute as Dev at @s run vectorregnum circle new great
execute as Dev at @s run vectorregnum circle size 3 8
execute as Dev at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as Dev at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as Dev at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_LIGHTNING
execute as Dev at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
execute as Dev at @s run vectorregnum circle place 0 4 VM_SEM_SET_RADIUS
execute as Dev at @s run vectorregnum circle parameter 0 4 8
execute as Dev at @s run vectorregnum circle place 0 5 VM_SEM_SET_MAGNITUDE
execute as Dev at @s run vectorregnum circle parameter 0 5 11.5
execute as Dev at @s run vectorregnum circle place 0 6 VM_SEM_SET_TARGET_LIMIT
execute as Dev at @s run vectorregnum circle parameter 0 6 8
execute as Dev at @s run vectorregnum circle place 0 7 VM_SEM_APPLY_EXPLOSION
execute as Dev at @s run vectorregnum circle place 1 0 EXECUTE
