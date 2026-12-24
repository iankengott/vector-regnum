weather clear
schedule clear scene:press
tp @a[name=Dev] 200.5 -60 200.5 0 18
effect give @a[name=Dev] minecraft:saturation 1 20 true
kill @e[type=item]
fill 172 -61 172 228 -61 228 grass_block
fill 172 -60 172 228 -51 228 air
clear @a
execute as @a[name=Dev] at @s run vectorregnum mana refill
