# {who, element}. A barrier with a small circle for slow falling drawn inside it. The right hand must be empty
$execute as $(who) at @s run vectorregnum circle new fall
$execute as $(who) at @s run vectorregnum circle size 1 8
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_DURATION
$execute as $(who) at @s run vectorregnum circle parameter 0 0 400
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_APPLY_FEATHERFALL
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$execute as $(who) at @s run vectorregnum circle bind book
$execute as $(who) at @s run vectorregnum circle new ward
$execute as $(who) at @s run vectorregnum circle size 2 8
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_ELEMENT_$(element)
$execute as $(who) at @s run vectorregnum circle place 0 3 VM_SEM_SHAPE_BARRIER
$execute as $(who) at @s run vectorregnum circle place 0 4 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle parameter 0 4 4
$execute as $(who) at @s run vectorregnum circle place 0 5 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle parameter 0 5 2
$execute as $(who) at @s run vectorregnum circle place 0 6 VM_SEM_SET_DURATION
$execute as $(who) at @s run vectorregnum circle parameter 0 6 400
$execute as $(who) at @s run vectorregnum circle place 0 7 VM_CIRCLE
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_SEM_RENDER
$execute as $(who) at @s run vectorregnum circle params 1 0 text:ward
$execute as $(who) at @s run vectorregnum circle place 1 1 EXECUTE
$clear $(who) vector_regnum:spell_book
