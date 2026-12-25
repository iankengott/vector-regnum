# The lamp of FiveDevicesGameTests with more heat, so that it burns for a minute
tp Dev ~10.5 ~ ~0.2 0 20
execute as Dev run vectorregnum circle new lamp
execute as Dev run vectorregnum circle size 1 8
execute as Dev run vectorregnum circle place 0 0 VM_HEAT
execute as Dev run vectorregnum circle parameter 0 0 128
execute as Dev run vectorregnum circle place 0 1 VM_RADIATE
execute as Dev run vectorregnum circle parameter 0 1 120
execute as Dev run vectorregnum circle place 0 2 EXECUTE
execute as Dev run vectorregnum automation program ~10 ~2 ~2
execute as Dev run vectorregnum automation link ~10 ~2 ~2 ~10 ~ ~2
execute as Dev run vectorregnum automation rule while_high ~10 ~2 ~2 1 1200
