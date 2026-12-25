# The lift of FiveDevicesGameTests, and Gravity at the end so that it carries instead of throwing
tp Dev ~14.5 ~ ~2.6 0 20
execute as Dev run vectorregnum circle new lift
execute as Dev run vectorregnum circle size 1 8
execute as Dev run vectorregnum circle place 0 0 VM_HEAT
execute as Dev run vectorregnum circle parameter 0 0 8
execute as Dev run vectorregnum circle place 0 1 VM_BODY
execute as Dev run vectorregnum circle parameter 0 1 3
execute as Dev run vectorregnum circle place 0 2 VM_AXIS
execute as Dev run vectorregnum circle parameter 0 2 2
execute as Dev run vectorregnum circle place 0 3 VM_DRIVE
execute as Dev run vectorregnum circle parameter 0 3 8
execute as Dev run vectorregnum circle place 0 4 VM_GRAVITY
execute as Dev run vectorregnum circle parameter 0 4 40
execute as Dev run vectorregnum circle place 0 5 EXECUTE
execute as Dev run vectorregnum automation program ~14 ~1 ~5
execute as Dev run vectorregnum automation link ~14 ~1 ~5 ~14 ~1 ~6
execute as Dev run vectorregnum automation rule while_high ~14 ~1 ~5 1 70
