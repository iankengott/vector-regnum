kill @e[type=!player]
data modify storage scene:log z set value []
tp @a 200.5 -60 214.5 180 10
schedule function scene:log 1t replace
