# The furnace of FiveDevicesGameTests
tp Dev ~4.5 ~ ~4.2 0 20
execute as Dev run vectorregnum circle new furnace
execute as Dev run vectorregnum circle size 1 8
execute as Dev run vectorregnum circle place 0 0 VM_HEAT
execute as Dev run vectorregnum circle parameter 0 0 128
execute as Dev run vectorregnum circle place 0 1 VM_LINK
execute as Dev run vectorregnum circle parameter 0 1 6
execute as Dev run vectorregnum circle place 0 2 VM_PUMP
execute as Dev run vectorregnum circle parameter 0 2 128
execute as Dev run vectorregnum circle place 0 3 EXECUTE
execute as Dev run vectorregnum automation program ~4 ~1 ~6
execute as Dev run vectorregnum automation link ~4 ~1 ~6 ~4 ~1 ~7
execute as Dev run vectorregnum automation rule while_high ~4 ~1 ~6 1 30
