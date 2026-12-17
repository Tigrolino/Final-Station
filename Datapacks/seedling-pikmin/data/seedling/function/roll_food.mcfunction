scoreboard players set @s seedling_stage 0
execute store result score @s seedling_stage run random value 1..1000
execute if score @s seedling_stage matches 1..350 run function seedling:reward/red_food
execute if score @s seedling_stage matches 351..600 run function seedling:reward/yellow_food
execute if score @s seedling_stage matches 601..800 run function seedling:reward/blue_food
execute if score @s seedling_stage matches 801..920 run function seedling:reward/purple_food
execute if score @s seedling_stage matches 921..1000 run function seedling:reward/white_food
