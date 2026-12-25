# {who}. Lifts a ring of bodies, whirls them and throws them out. Written by make_spells.py
$execute as $(who) at @s run tp @s ~ ~ ~ ~ 90
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_1
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 480.5,103,-984.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 486.78,103.8,-989.46,484.14,105.6,-996.52,477.09,107.4,-996.19,475.36,109.2,-989.83,480.5,111,-986.5
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.0 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_2
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 483.18,103,-985.03
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 487.08,103.8,-992.02,481.95,105.6,-997.53,475.55,107.4,-994.53,476.39,109.2,-987.99,482.41,111,-986.88
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.1 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_3
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 485.45,103,-986.55
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 486.38,103.8,-994.5,479.53,105.6,-997.62,474.77,107.4,-992.41,478.05,109.2,-986.69,484.04,111,-987.96
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.2 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_4
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 486.97,103,-988.82
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 484.79,103.8,-996.52,477.26,105.6,-996.79,474.86,107.4,-990.15,480.08,109.2,-986.12,485.12,111,-989.59
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.3 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_5
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 487.5,103,-991.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 482.54,103.8,-997.78,475.48,105.6,-995.14,475.81,107.4,-988.09,482.17,109.2,-986.36,485.5,111,-991.5
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.4 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_6
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 486.97,103,-994.18
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 479.98,103.8,-998.08,474.47,105.6,-992.95,477.47,107.4,-986.55,484.01,109.2,-987.39,485.12,111,-993.41
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.5 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_7
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 485.45,103,-996.45
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 477.5,103.8,-997.38,474.38,105.6,-990.53,479.59,107.4,-985.77,485.31,109.2,-989.05,484.04,111,-995.04
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.6 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_8
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 483.18,103,-997.97
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 475.48,103.8,-995.79,475.21,105.6,-988.26,481.85,107.4,-985.86,485.88,109.2,-991.08,482.41,111,-996.12
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.7 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_9
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 480.5,103,-998.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 474.22,103.8,-993.54,476.86,105.6,-986.48,483.91,107.4,-986.81,485.64,109.2,-993.17,480.5,111,-996.5
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.8 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_10
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 477.82,103,-997.97
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 473.92,103.8,-990.98,479.05,105.6,-985.47,485.45,107.4,-988.47,484.61,109.2,-995.01,478.59,111,-996.12
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.9 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_11
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 475.55,103,-996.45
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 474.62,103.8,-988.5,481.47,105.6,-985.38,486.23,107.4,-990.59,482.95,109.2,-996.31,476.96,111,-995.04
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.10 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_12
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 474.03,103,-994.18
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 476.21,103.8,-986.48,483.74,105.6,-986.21,486.14,107.4,-992.85,480.92,109.2,-996.88,475.88,111,-993.41
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.11 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_13
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 473.5,103,-991.5
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 478.46,103.8,-985.22,485.52,105.6,-987.86,485.19,107.4,-994.91,478.83,109.2,-996.64,475.5,111,-991.5
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.12 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_14
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 474.03,103,-988.82
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 481.02,103.8,-984.92,486.53,105.6,-990.05,483.53,107.4,-996.45,476.99,109.2,-995.61,475.88,111,-989.59
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.13 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_15
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 475.55,103,-986.55
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 483.5,103.8,-985.62,486.62,105.6,-992.47,481.41,107.4,-997.23,475.69,109.2,-993.95,476.96,111,-987.96
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.14 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new lift_16
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 477.82,103,-985.03
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 1.3
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 1.3,4
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,8,2
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_POINT_LIST
$execute as $(who) at @s run vectorregnum circle params 1 1 485.52,103.8,-987.21,485.79,105.6,-994.74,479.15,107.4,-997.14,475.12,109.2,-991.92,478.59,111,-986.88
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 1 2 0.55
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_FOLLOW_PATH
$execute as $(who) at @s run vectorregnum circle params 2 0 45,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.15 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_1
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 481.48,111,-986.6
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 0.293,0.45,1.471
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.16 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_2
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 484.66,111,-988.72
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 1.247,0.45,0.833
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.17 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_3
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 485.4,111,-992.48
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 1.471,0.45,-0.293
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.18 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_4
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 483.28,111,-995.66
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 0.833,0.45,-1.247
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.19 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_5
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 479.52,111,-996.4
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 -0.293,0.45,-1.471
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.20 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_6
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 476.34,111,-994.28
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 -1.247,0.45,-0.833
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.21 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_7
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 475.6,111,-990.52
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 -1.471,0.45,0.293
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.22 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new throw_8
$execute as $(who) at @s run vectorregnum circle size 3 3
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_PUSH_POINT
$execute as $(who) at @s run vectorregnum circle params 0 0 477.72,111,-987.34
$execute as $(who) at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
$execute as $(who) at @s run vectorregnum circle params 0 1 2.2
$execute as $(who) at @s run vectorregnum circle place 0 2 VM_SELECT_HOSTILE
$execute as $(who) at @s run vectorregnum circle params 0 2 2.2,6
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_ITERATOR_BEGIN
$execute as $(who) at @s run vectorregnum circle params 1 0 text:body,7,4
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_PUSH_VECTOR
$execute as $(who) at @s run vectorregnum circle params 1 1 -0.833,0.45,1.247
$execute as $(who) at @s run vectorregnum circle place 2 0 VM_IMPULSE
$execute as $(who) at @s run vectorregnum circle params 2 0 42,0
$execute as $(who) at @s run vectorregnum circle place 2 1 VM_ITERATOR_NEXT
$execute as $(who) at @s run vectorregnum circle params 2 1 text:body,4
$execute as $(who) at @s run vectorregnum circle place 2 2 EXECUTE
$item replace entity $(who) weapon.mainhand with air
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle bind book
$item replace entity $(who) inventory.23 from entity $(who) weapon.mainhand
$item replace entity $(who) weapon.mainhand with air
$execute as $(who) at @s run vectorregnum circle new maelstrom
$execute as $(who) at @s run vectorregnum circle size 3 18
$execute as $(who) at @s run vectorregnum circle place 0 0 VM_DURATION
$execute as $(who) at @s run vectorregnum circle params 0 0 90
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
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.11
$execute as $(who) at @s run vectorregnum circle place 0 12 VM_CIRCLE
$item replace entity $(who) inventory.11 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.12
$execute as $(who) at @s run vectorregnum circle place 0 13 VM_CIRCLE
$item replace entity $(who) inventory.12 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.13
$execute as $(who) at @s run vectorregnum circle place 0 14 VM_CIRCLE
$item replace entity $(who) inventory.13 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.14
$execute as $(who) at @s run vectorregnum circle place 0 15 VM_CIRCLE
$item replace entity $(who) inventory.14 with air
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.15
$execute as $(who) at @s run vectorregnum circle place 0 16 VM_CIRCLE
$item replace entity $(who) inventory.15 with air
$execute as $(who) at @s run vectorregnum circle place 0 17 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 0 17 1
$execute as $(who) at @s run vectorregnum circle place 1 0 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 0 34
$execute as $(who) at @s run vectorregnum circle place 1 1 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 1 34
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.16
$execute as $(who) at @s run vectorregnum circle place 1 2 VM_CIRCLE
$item replace entity $(who) inventory.16 with air
$execute as $(who) at @s run vectorregnum circle place 1 3 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 3 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.17
$execute as $(who) at @s run vectorregnum circle place 1 4 VM_CIRCLE
$item replace entity $(who) inventory.17 with air
$execute as $(who) at @s run vectorregnum circle place 1 5 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 5 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.18
$execute as $(who) at @s run vectorregnum circle place 1 6 VM_CIRCLE
$item replace entity $(who) inventory.18 with air
$execute as $(who) at @s run vectorregnum circle place 1 7 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 7 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.19
$execute as $(who) at @s run vectorregnum circle place 1 8 VM_CIRCLE
$item replace entity $(who) inventory.19 with air
$execute as $(who) at @s run vectorregnum circle place 1 9 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 9 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.20
$execute as $(who) at @s run vectorregnum circle place 1 10 VM_CIRCLE
$item replace entity $(who) inventory.20 with air
$execute as $(who) at @s run vectorregnum circle place 1 11 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 11 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.21
$execute as $(who) at @s run vectorregnum circle place 1 12 VM_CIRCLE
$item replace entity $(who) inventory.21 with air
$execute as $(who) at @s run vectorregnum circle place 1 13 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 13 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.22
$execute as $(who) at @s run vectorregnum circle place 1 14 VM_CIRCLE
$item replace entity $(who) inventory.22 with air
$execute as $(who) at @s run vectorregnum circle place 1 15 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 15 1
$item replace entity $(who) weapon.mainhand from entity $(who) inventory.23
$execute as $(who) at @s run vectorregnum circle place 1 16 VM_CIRCLE
$item replace entity $(who) inventory.23 with air
$execute as $(who) at @s run vectorregnum circle place 1 17 VM_DELAY
$execute as $(who) at @s run vectorregnum circle params 1 17 1
$execute as $(who) at @s run vectorregnum circle place 2 0 EXECUTE
$item replace entity $(who) weapon.mainhand with air
