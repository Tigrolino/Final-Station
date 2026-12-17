scoreboard players set @s seedling_stage 0
execute store result score @s seedling_stage run random value 1..1000
execute if score @s seedling_stage matches 1..167 run function seedling:reward/red_xmas
execute if score @s seedling_stage matches 168..334 run function seedling:reward/yellow_xmas
execute if score @s seedling_stage matches 335..501 run function seedling:reward/blue_xmas
execute if score @s seedling_stage matches 502..668 run function seedling:reward/purple_xmas
execute if score @s seedling_stage matches 669..834 run function seedling:reward/white_xmas
execute if score @s seedling_stage matches 835..1000 run function seedling:reward/ice_xmas
