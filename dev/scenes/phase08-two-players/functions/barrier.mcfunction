gamerule naturalRegeneration false
tp @a[name=Dev] 200.5 -60 200.5 0 2
tp @a[name=Mate] 200.5 -60 208.5 180 2
execute as @a at @s run vectorregnum mana refill
execute as @a[name=Mate] at @s run vectorregnum circle new shell
execute as @a[name=Mate] at @s run vectorregnum circle size 1 8
execute as @a[name=Mate] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Mate] at @s run vectorregnum circle place 0 1 VM_SEM_ELEMENT_ARCANE
execute as @a[name=Mate] at @s run vectorregnum circle place 0 2 VM_SEM_SHAPE_BARRIER
execute as @a[name=Mate] at @s run vectorregnum circle place 0 3 VM_SEM_SET_MAGNITUDE
execute as @a[name=Mate] at @s run vectorregnum circle parameter 0 3 4
execute as @a[name=Mate] at @s run vectorregnum circle place 0 4 VM_SEM_SET_DURATION
execute as @a[name=Mate] at @s run vectorregnum circle parameter 0 4 900
execute as @a[name=Mate] at @s run vectorregnum circle place 0 5 EXECUTE
execute as @a[name=Mate] at @s run vectorregnum circle cast
