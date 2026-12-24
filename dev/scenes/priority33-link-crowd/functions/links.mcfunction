execute as @a[name=Dev] at @s if entity @e[type=husk,tag=linked] run vectorregnum showcase crowd 3
execute if entity @e[type=husk,tag=linked] run schedule function scene:links 1t
