# {who}. A staff of nine ingots. A thinner one would need half a minute to carry this much mana without charring
$execute as $(who) at @s run vectorregnum casting choose staff
$item replace entity $(who) weapon.mainhand with vector_regnum:alloy_staff[vector_regnum:alloy={ingots:{copper:6,gold:3},order:1.0d}]
