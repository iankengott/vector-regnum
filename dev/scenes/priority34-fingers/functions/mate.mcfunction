tp @s 200.5 -60 200.5 0 3
execute as @s at @s run vectorregnum casting choose finger
item replace entity @s weapon.mainhand with vector_regnum:linked_rings[vector_regnum:alloy={ingots:{iron:3},order:1.0d}]
attribute @s minecraft:generic.movement_speed base set 0.1
attribute @a[name=Dev,limit=1] minecraft:generic.movement_speed base set 0
