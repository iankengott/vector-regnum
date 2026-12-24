function scene:reset
function scene:under
execute as @a[name=Dev] at @s run vectorregnum circle new feather
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_SEM_SET_DURATION
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 1 200
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_SEM_APPLY_FEATHERFALL
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 EXECUTE
function scene:home
