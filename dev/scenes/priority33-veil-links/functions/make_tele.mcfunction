function scene:reset
fill 196 -60 204 196 -58 204 stone_bricks
fill 204 -60 204 204 -58 204 stone_bricks
fill 197 -60 213 197 -58 213 stone_bricks
fill 203 -60 213 203 -58 213 stone_bricks
setblock 196 -57 204 lantern
setblock 204 -57 204 lantern
setblock 197 -57 213 lantern
setblock 203 -57 213 lantern
function scene:under
execute as @a at @s run vectorregnum circle new jump
execute as @a at @s run vectorregnum circle size 1 8
execute as @a at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a at @s run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as @a at @s run vectorregnum circle place 0 2 VM_SEM_RAYCAST_BLOCK
execute as @a at @s run vectorregnum circle place 0 3 VM_SEM_ELEMENT_SPACE
execute as @a at @s run vectorregnum circle place 0 4 VM_SEM_TELEPORT_CASTER
execute as @a at @s run vectorregnum circle place 0 5 EXECUTE
tp @a 200.5 -60 200.5 0 12
