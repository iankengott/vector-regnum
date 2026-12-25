# Two chutes that are alike. Only the western one, on the right of the picture, will stand in the field
kill @e[tag=drop,distance=..70]
setblock ~-5 ~ ~-4 spruce_log
fill ~-5 ~1 ~-4 ~-5 ~5 ~-4 spruce_fence
setblock ~-1 ~ ~-4 spruce_log
fill ~-1 ~1 ~-4 ~-1 ~5 ~-4 spruce_fence
fill ~-5 ~6 ~-4 ~-1 ~6 ~-4 stripped_spruce_log[axis=x]
setblock ~-4 ~5 ~-4 spruce_stairs[facing=west,half=top]
setblock ~-2 ~5 ~-4 spruce_stairs[facing=east,half=top]
setblock ~-3 ~5 ~-4 hopper[facing=down]
setblock ~-3 ~ ~-4 polished_deepslate
setblock ~2 ~ ~-4 spruce_log
fill ~2 ~1 ~-4 ~2 ~5 ~-4 spruce_fence
setblock ~6 ~ ~-4 spruce_log
fill ~6 ~1 ~-4 ~6 ~5 ~-4 spruce_fence
fill ~2 ~6 ~-4 ~6 ~6 ~-4 stripped_spruce_log[axis=x]
setblock ~3 ~5 ~-4 spruce_stairs[facing=west,half=top]
setblock ~5 ~5 ~-4 spruce_stairs[facing=east,half=top]
setblock ~4 ~5 ~-4 hopper[facing=down]
setblock ~4 ~ ~-4 polished_deepslate
function scene:clocks
execute as Dev run vectorregnum casting forget
execute as Dev run vectorregnum casting choose hand
item replace entity Dev weapon.mainhand with air
item replace entity Dev weapon.offhand with air
execute as Dev run vectorregnum circle new slow
execute as Dev run vectorregnum circle size 1 8
execute as Dev run vectorregnum circle place 0 0 VM_ANCHOR
execute as Dev run vectorregnum circle parameter 0 0 1
execute as Dev run vectorregnum circle place 0 1 VM_FIELD_RADIUS
execute as Dev run vectorregnum circle parameter 0 1 4
execute as Dev run vectorregnum circle place 0 2 VM_TEMPO
execute as Dev run vectorregnum circle parameter 0 2 25
execute as Dev run vectorregnum circle place 0 3 VM_LAST
execute as Dev run vectorregnum circle parameter 0 3 340
execute as Dev run vectorregnum circle place 0 4 EXECUTE
