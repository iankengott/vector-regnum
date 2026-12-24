function scene:reset
fill 183 -60 207 185 -59 207 iron_block
fill 186 -59 200 188 -59 205 glass
fill 189 -60 199 191 -59 199 iron_block
fill 193 -60 204 193 -59 206 white_concrete
setblock 187 -51 194 barrier
setblock 196 -57 197 barrier
tp @a 180.5 -60 200.5 0 90
execute as @a at @s run vectorregnum circle new beam
execute as @a at @s run vectorregnum circle size 1 8
execute as @a at @s run vectorregnum circle place 0 0 VM_BEAM
execute as @a at @s run vectorregnum circle parameter 0 0 256
execute as @a at @s run vectorregnum circle place 0 1 EXECUTE
function scene:aim_beam
