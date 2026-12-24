function scene:home
execute as @e[type=husk] at @s run tp @s ~ -200 ~
kill @e[type=husk]
kill @e[type=item]
fill 172 -61 172 228 -61 228 grass_block
fill 172 -60 172 228 -51 228 air
clear @a
execute as @a at @s run vectorregnum mana refill
