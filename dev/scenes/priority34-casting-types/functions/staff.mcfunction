execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose staff
item replace entity @a[name=Dev] weapon.mainhand with vector_regnum:alloy_staff[vector_regnum:alloy={ingots:{copper:3,gold:1},order:1.0d}]
execute as @a[name=Dev] at @s run vectorregnum mana refill
