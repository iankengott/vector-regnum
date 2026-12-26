kill @e[type=!player]
effect clear @a
tp @a 200.5 -60 200.5 0 5
time set noon
summon iron_golem 200.5 -60 207.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Fire:200s}
summon pig 208.5 -60 208 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:["far"]}
