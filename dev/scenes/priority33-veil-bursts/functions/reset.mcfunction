function scene:home
tp @a[name=Mate] 206.2 -60 201.5 62 8
effect clear @a
effect give @a[name=Dev] minecraft:instant_health 1 5 true
effect give @a[name=Dev] minecraft:saturation 1 20 true
execute as @e[type=husk] at @s run tp @s ~ -200 ~
kill @e[type=husk]
kill @e[type=item]
fill 172 -61 172 228 -61 228 grass_block
fill 172 -60 172 228 -51 228 air
clear @a
execute as @a[name=Dev] at @s run vectorregnum mana refill
