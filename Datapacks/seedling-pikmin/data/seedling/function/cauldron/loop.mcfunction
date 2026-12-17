# Twice a second, every Diamond Block lying in a water cauldron checks that cauldron for a seedling recipe.
execute as @e[type=minecraft:item,tag=!seedling_made] if items entity @s contents minecraft:diamond_block at @s if block ~ ~ ~ minecraft:water_cauldron align xyz run function seedling:cauldron/check
schedule function seedling:cauldron/loop 10t replace
