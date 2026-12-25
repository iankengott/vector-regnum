# {who, element}. In case ward fails: the same barrier on one page, as other scenes cast it
$execute as $(who) at @s run vectorregnum circle new ward
$execute as $(who) at @s run vectorregnum circle size 1 8
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_ELEMENT_$(element)
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_SHAPE_BARRIER
$execute as $(who) at @s run vectorregnum circle place 0 3 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle parameter 0 3 4
$execute as $(who) at @s run vectorregnum circle place 0 4 VM_SEM_SET_DURATION
$execute as $(who) at @s run vectorregnum circle parameter 0 4 400
$execute as $(who) at @s run vectorregnum circle place 0 5 EXECUTE
