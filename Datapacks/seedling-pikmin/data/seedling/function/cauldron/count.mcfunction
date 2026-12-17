# Runs as an item in the cauldron and adds its count to the matching ingredient total.
execute store result score @s seedling_roll run data get entity @s Item.count
execute if items entity @s contents minecraft:lapis_lazuli run scoreboard players operation #lapis seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:carrot run scoreboard players operation #carrot seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:potato run scoreboard players operation #potato seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:diamond_block run scoreboard players operation #diamond seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:bowl run scoreboard players operation #bowl seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:azure_bluet run scoreboard players operation #bluet seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:glistering_melon_slice run scoreboard players operation #melon seedling_roll += @s seedling_roll
execute if items entity @s contents minecraft:blue_ice run scoreboard players operation #ice seedling_roll += @s seedling_roll
