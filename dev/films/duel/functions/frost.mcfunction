# {who}. An ice blast at the most power a page can ask for. Written by make_spells.py
$execute as $(who) at @s run tp @s ~ ~ ~ ~ 90
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new aim
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_SHAPE_PROJECTILE
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_1
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 2
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 1.5
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.1 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_2
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 2.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.2 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_3
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 3
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 4.5
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.3 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_4
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 3.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 6
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.4 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_5
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 4
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 7.5
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.5 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_6
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 4.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 9
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.6 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_7
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 10.5
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.7 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_8
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 5.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 12
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.8 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_9
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 6
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 13.5
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.9 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new stage_10
$execute as $(who) at @s run vectorregnum circle size 1 4
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 0 6.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 1 15
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 0 2 1
$execute as $(who) at @s run vectorregnum circle place 0 3 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.10 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.11 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.12 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.13 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.14 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.15 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.16 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.17 from entity $(who) weapon.mainhand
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
$item replace entity $(who) inventory.18 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new frost
$execute as $(who) at @s run vectorregnum circle size 3 14
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_SEM_ELEMENT_ICE
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.0
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_CIRCLE
$item replace entity $(who) inventory.0 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.1
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_CIRCLE
$item replace entity $(who) inventory.1 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.2
$execute as $(who) at @s run vectorregnum circle place 0 3 VM_CIRCLE
$item replace entity $(who) inventory.2 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.3
$execute as $(who) at @s run vectorregnum circle place 0 4 VM_CIRCLE
$item replace entity $(who) inventory.3 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.4
$execute as $(who) at @s run vectorregnum circle place 0 5 VM_CIRCLE
$item replace entity $(who) inventory.4 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.5
$execute as $(who) at @s run vectorregnum circle place 0 6 VM_CIRCLE
$item replace entity $(who) inventory.5 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.6
$execute as $(who) at @s run vectorregnum circle place 0 7 VM_CIRCLE
$item replace entity $(who) inventory.6 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.7
$execute as $(who) at @s run vectorregnum circle place 0 8 VM_CIRCLE
$item replace entity $(who) inventory.7 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.8
$execute as $(who) at @s run vectorregnum circle place 0 9 VM_CIRCLE
$item replace entity $(who) inventory.8 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.9
$execute as $(who) at @s run vectorregnum circle place 0 10 VM_CIRCLE
$item replace entity $(who) inventory.9 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.10
$execute as $(who) at @s run vectorregnum circle place 0 11 VM_CIRCLE
$item replace entity $(who) inventory.10 with air
$execute as $(who) at @s run vectorregnum circle place 0 12 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 0 12 7.5
$execute as $(who) at @s run vectorregnum circle place 0 13 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 0 13 15.5
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.11
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_CIRCLE
$item replace entity $(who) inventory.11 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.12
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_CIRCLE
$item replace entity $(who) inventory.12 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.13
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_CIRCLE
$item replace entity $(who) inventory.13 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.14
$execute as $(who) at @s run vectorregnum circle place 1 3 VM_CIRCLE
$item replace entity $(who) inventory.14 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.15
$execute as $(who) at @s run vectorregnum circle place 1 4 VM_CIRCLE
$item replace entity $(who) inventory.15 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.16
$execute as $(who) at @s run vectorregnum circle place 1 5 VM_CIRCLE
$item replace entity $(who) inventory.16 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.17
$execute as $(who) at @s run vectorregnum circle place 1 6 VM_CIRCLE
$item replace entity $(who) inventory.17 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.18
$execute as $(who) at @s run vectorregnum circle place 1 7 VM_CIRCLE
$item replace entity $(who) inventory.18 with air
$execute as $(who) at @s run vectorregnum circle place 1 8 VM_SEM_SET_RADIUS
$execute as $(who) at @s run vectorregnum circle params 1 8 8
$execute as $(who) at @s run vectorregnum circle place 1 9 VM_SEM_SET_MAGNITUDE
$execute as $(who) at @s run vectorregnum circle params 1 9 16
$execute as $(who) at @s run vectorregnum circle place 1 10 VM_SEM_SET_TARGET_LIMIT
$execute as $(who) at @s run vectorregnum circle params 1 10 16
$execute as $(who) at @s run vectorregnum circle place 1 11 VM_SEM_WAIT_TICKS
$execute as $(who) at @s run vectorregnum circle params 1 11 2
$execute as $(who) at @s run vectorregnum circle place 1 12 VM_SEM_APPLY_EXPLOSION
$execute as $(who) at @s run vectorregnum circle place 1 13 VM_SEM_APPLY_FEATHERFALL
$execute as $(who) at @s run vectorregnum circle place 2 0 EXECUTE
$item replace entity $(who) weapon.mainhand with air
