kill @e[type=!player]
effect clear @a
tp @a 200.5 -60 200.5 0 5
summon iron_golem 200.5 -60 207.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b}
summon item 203.5 -59 209.5 {Item:{id:"minecraft:amethyst_block",count:1},PickupDelay:32767}
summon item 197.5 -59 209.5 {Item:{id:"minecraft:iron_block",count:1},PickupDelay:32767}
summon item 200.5 -59 211.5 {Item:{id:"minecraft:hay_block",count:1},PickupDelay:32767}
summon pig 204.5 -60 207.5 {Silent:1b,PersistenceRequired:1b}
