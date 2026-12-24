execute as @a[name=Dev] at @s run vectorregnum mana refill
setblock 200 -60 180 stone
setblock 200 -59 180 vector_regnum:mana_crystal_node
tp @a[name=Dev] 200.5 -60 178.5 0 5
item replace entity @a[name=Dev] weapon.mainhand with vector_regnum:mana_crystal_shard 16
