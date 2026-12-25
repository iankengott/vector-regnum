# {who}. One page of the ritual. Written by make_spells.py
$execute as $(who) at @s run tp @s ~ ~ ~ ~ 90
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_1
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 1
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 2
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_1
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 2
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.1 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_1
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.1
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.1 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.1 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_2
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 2
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 4
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_2
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 4
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.2 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_2
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.2 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.2 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_3
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 3
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 6
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_3
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 6
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.3 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_3
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.3 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.3 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_4
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 4
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 8
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_4
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 8
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.4 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_4
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.4
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.4 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.4 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_5
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 10
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_5
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 10
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.5 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_5
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.5
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.5 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.5 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_6
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 12
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_6
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 12
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.6 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_6
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.6
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.6 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.6 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_7
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 14
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_7
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 14
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.7 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_7
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.7
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.7 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.7 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new heat_8
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 16
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new reach_8
$execute as $(who) at @s run vectorregnum circle size 1 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 0 0 16
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$execute as $(who) at @s run vectorregnum circle place 0 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.8 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new flame_8
$execute as $(who) at @s run vectorregnum circle size 1 4
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 1 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.8
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.8 with air
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.8 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new inferno
$execute as $(who) at @s run vectorregnum circle size 2 8
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.1
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_CIRCLE
$item replace entity $(who) inventory.1 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.2
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_CIRCLE
$item replace entity $(who) inventory.2 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.3 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.4
$execute as $(who) at @s run vectorregnum circle place 0 3 VM_CIRCLE
$item replace entity $(who) inventory.4 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.5
$execute as $(who) at @s run vectorregnum circle place 0 4 VM_CIRCLE
$item replace entity $(who) inventory.5 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.6
$execute as $(who) at @s run vectorregnum circle place 0 5 VM_CIRCLE
$item replace entity $(who) inventory.6 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.7
$execute as $(who) at @s run vectorregnum circle place 0 6 VM_CIRCLE
$item replace entity $(who) inventory.7 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.8
$execute as $(who) at @s run vectorregnum circle place 0 7 VM_CIRCLE
$item replace entity $(who) inventory.8 with air
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_SEM_ORIGIN_SELF
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_SEM_LOOK_VECTOR
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_SEM_ELEMENT_FIRE
$execute as $(who) at @s run vectorregnum circle place 1 3 VM_SEM_SHAPE_PROJECTILE
$execute as $(who) at @s run vectorregnum circle place 1 4 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 1 4 5
$execute as $(who) at @s run vectorregnum circle place 1 5 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 1 5 16
$execute as $(who) at @s run vectorregnum circle place 1 6 VM_SEM_APPLY_EXPLOSION
$execute as $(who) at @s run vectorregnum circle place 1 7 EXECUTE
$item replace entity $(who) weapon.mainhand with air
