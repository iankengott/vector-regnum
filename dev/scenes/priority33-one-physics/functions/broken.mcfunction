execute as @a at @s run vectorregnum circle new broken
execute as @a at @s run vectorregnum circle size 2 8
execute as @a at @s run vectorregnum circle place 0 0 VM_PUSH_SELF
execute as @a at @s run vectorregnum circle place 0 1 VM_PUSH_LOOK
execute as @a at @s run vectorregnum circle place 0 2 VM_IMPULSE
execute as @a at @s run vectorregnum circle params 0 2 1 0
execute as @a at @s run vectorregnum circle place 0 3 VM_PUSH_NUMBER
execute as @a at @s run vectorregnum circle parameter 0 3 1
execute as @a at @s run vectorregnum circle place 0 4 VM_PUSH_NUMBER
execute as @a at @s run vectorregnum circle parameter 0 4 0
execute as @a at @s run vectorregnum circle place 0 5 VM_DIVIDE
execute as @a at @s run vectorregnum circle place 0 6 VM_POP
execute as @a at @s run vectorregnum circle place 0 7 VM_PUSH_SELF
execute as @a at @s run vectorregnum circle place 1 0 VM_PUSH_LOOK
execute as @a at @s run vectorregnum circle place 1 1 VM_IMPULSE
execute as @a at @s run vectorregnum circle params 1 1 200 0
execute as @a at @s run vectorregnum circle place 1 2 EXECUTE
