execute as @e[type=husk,tag=mark] run tp @s 0 -200 0
kill @e[type=husk,tag=mark]
summon husk 200.5 -60 207.5 {Tags:["mark"],NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:500f,attributes:[{id:"minecraft:generic.max_health",base:500},{id:"minecraft:generic.knockback_resistance",base:1}]}
execute as @a at @s run vectorregnum mana refill
