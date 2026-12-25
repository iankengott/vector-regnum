# A shard and a crystal until Dev has room for 11,000 mana. After that both are gone, so more clicks do nothing.
execute store result score cap storm run data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:mana_capacity"
execute if score cap storm matches ..10999 run setblock ~ ~1 ~6 vector_regnum:mana_crystal_node
execute if score cap storm matches ..10999 run item replace entity @a[name=Dev] weapon.mainhand with vector_regnum:mana_crystal_shard 64
execute if score cap storm matches 11000.. run function scene:shards_done
