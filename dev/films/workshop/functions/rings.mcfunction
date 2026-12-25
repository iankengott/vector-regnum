# Bare arms, a bolt to cast, and the rings in the hand to put on
item replace entity Dev armor.chest with air
item replace entity Dev armor.head with air
execute as Dev run vectorregnum casting forget
execute as Dev run vectorregnum casting choose finger
execute as Dev run vectorregnum circle new bolt
execute as Dev run vectorregnum circle size 1 8
execute as Dev run vectorregnum circle place 0 0 VM_SEM_ORIGIN_SELF
execute as Dev run vectorregnum circle place 0 1 VM_SEM_LOOK_VECTOR
execute as Dev run vectorregnum circle place 0 2 VM_SEM_ELEMENT_LIGHTNING
execute as Dev run vectorregnum circle place 0 3 VM_SEM_SHAPE_PROJECTILE
execute as Dev run vectorregnum circle place 0 4 VM_SEM_SET_MAGNITUDE
execute as Dev run vectorregnum circle place 0 5 VM_SEM_APPLY_DAMAGE
execute as Dev run vectorregnum circle parameter 0 4 1
execute as Dev run vectorregnum circle place 0 6 EXECUTE
item replace entity Dev weapon.offhand with air
item replace entity Dev weapon.mainhand with vector_regnum:linked_rings[vector_regnum:alloy={ingots:{copper:1,gold:3},order:1.0d}]
