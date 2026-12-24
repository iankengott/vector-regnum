execute as @a[name=Dev] at @s run vectorregnum casting forget
execute as @a[name=Dev] at @s run vectorregnum casting choose orb
item replace entity @a[name=Dev] weapon.mainhand with vector_regnum:casting_orb[vector_regnum:stored_mana={mana:300,affinity:"arcane"}]
execute as @a[name=Dev] at @s run vectorregnum mana refill
