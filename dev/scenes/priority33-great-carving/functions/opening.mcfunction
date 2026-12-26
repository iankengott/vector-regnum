kill @e[type=!player]
fill 192 -61 204 208 -61 220 smooth_sandstone
fill 192 -60 204 208 -60 220 air
fill 185 -60 224 225 -50 224 red_terracotta
tp Dev 200.5 -60 208.5 0 25
tp Mate 208.5 -57 202.5 40 20
item replace entity Dev weapon.mainhand with air
execute as Dev at @s run vectorregnum mana refill
execute as Dev at @s run vectorregnum casting choose hand
execute as Dev at @s run vectorregnum circle new door
execute as Dev at @s run vectorregnum circle size 1 24
execute as Dev at @s run vectorregnum circle place 0 0 VM_SEM_AT_PLACE
execute as Dev at @s run vectorregnum circle params 0 0 214,-60,218
execute as Dev at @s run vectorregnum circle place 0 1 VM_SEM_SET_RADIUS
execute as Dev at @s run vectorregnum circle params 0 1 1
execute as Dev at @s run vectorregnum circle place 0 2 VM_SEM_SET_DURATION
execute as Dev at @s run vectorregnum circle params 0 2 160
execute as Dev at @s run vectorregnum circle place 0 3 VM_SEM_TELEPORT_CASTER
execute as Dev at @s run vectorregnum circle place 0 4 EXECUTE
