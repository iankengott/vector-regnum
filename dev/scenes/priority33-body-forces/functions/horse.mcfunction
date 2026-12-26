effect clear @a
kill @e[type=!player]
tp @a 200.5 -60 200.5 0 5
summon horse 200.5 -60 203.5 {Tame:1b,Silent:1b,PersistenceRequired:1b,SaddleItem:{id:"minecraft:saddle",count:1}}
ride @p mount @e[type=horse,limit=1]
