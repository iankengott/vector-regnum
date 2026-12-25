# {who, element, power, radius}
$execute as $(who) at @s run tp @s ~ ~ ~ ~ 90
$execute as $(who) at @s run vectorregnum circle new burst
$execute as $(who) at @s run vectorregnum circle size 1 16
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_$(element)
$execute as $(who) at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
$execute as $(who) at @s run vectorregnum circle place 0 4 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle parameter 0 4 $(radius)
$execute as $(who) at @s run vectorregnum circle place 0 5 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle parameter 0 5 $(power)
$execute as $(who) at @s run vectorregnum circle place 0 6 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle parameter 0 6 6
$execute as $(who) at @s run vectorregnum circle place 0 7 VM_SEM_APPLY_EXPLOSION
$execute as $(who) at @s run vectorregnum circle place 0 8 EXECUTE
