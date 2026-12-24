function scene:reset
execute as @a[name=Dev] at @s run vectorregnum circle new fault
execute as @a[name=Dev] at @s run vectorregnum circle size 1 16
execute as @a[name=Dev] at @s run vectorregnum circle place 0 0 VM_PUSH_NUMBER
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 0 1
execute as @a[name=Dev] at @s run vectorregnum circle place 0 1 VM_PUSH_NUMBER
execute as @a[name=Dev] at @s run vectorregnum circle parameter 0 1 0
execute as @a[name=Dev] at @s run vectorregnum circle place 0 2 VM_DIVIDE
execute as @a[name=Dev] at @s run vectorregnum circle place 0 3 VM_POP
execute as @a[name=Dev] at @s run vectorregnum circle place 0 4 EXECUTE
function scene:home
