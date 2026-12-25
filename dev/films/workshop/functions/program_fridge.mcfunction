# The refrigerator of FiveDevicesGameTests
tp Dev ~1.5 ~ ~4.2 0 20
execute as Dev run vectorregnum circle new fridge
execute as Dev run vectorregnum circle size 1 8
execute as Dev run vectorregnum circle place 0 0 VM_LINK
execute as Dev run vectorregnum circle parameter 0 0 6
execute as Dev run vectorregnum circle place 0 1 VM_ABOVE
execute as Dev run vectorregnum circle parameter 0 1 156
execute as Dev run vectorregnum circle place 0 2 VM_PUMP
execute as Dev run vectorregnum circle parameter 0 2 256
execute as Dev run vectorregnum circle place 0 3 VM_LINK
execute as Dev run vectorregnum circle parameter 0 3 5
execute as Dev run vectorregnum circle place 0 4 VM_CONDUCT
execute as Dev run vectorregnum circle parameter 0 4 48
execute as Dev run vectorregnum circle place 0 5 EXECUTE
execute as Dev run vectorregnum automation program ~1 ~1 ~6
execute as Dev run vectorregnum automation link ~1 ~1 ~6 ~1 ~1 ~7
execute as Dev run vectorregnum automation rule while_high ~1 ~1 ~6 1 30
