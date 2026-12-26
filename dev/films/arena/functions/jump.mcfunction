# {who}. The teleport of the library. Written by make_spells.py
$execute as $(who) at @s run tp @s ~ ~ ~ ~ 90
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new teleport
$execute as $(who) at @s run vectorregnum circle size 1 24
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_RAYCAST_BLOCK
$execute as $(who) at @s run vectorregnum circle place 0 3 VM_SEM_ELEMENT_SPACE
$execute as $(who) at @s run vectorregnum circle place 0 4 VM_SEM_TELEPORT_CASTER
$execute as $(who) at @s run vectorregnum circle place 0 5 EXECUTE
$item replace entity $(who) weapon.mainhand with air
