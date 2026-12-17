# Runs as one stack: takes as much of #need from it as it has.
execute if score #need seedling_roll matches ..0 run return 0
execute store result score #have seedling_roll run data get entity @s Item.count
scoreboard players operation #take seedling_roll = #have seedling_roll
scoreboard players operation #take seedling_roll < #need seedling_roll
scoreboard players operation #have seedling_roll -= #take seedling_roll
scoreboard players operation #need seedling_roll -= #take seedling_roll
execute if score #have seedling_roll matches 0 run kill @s
execute if score #have seedling_roll matches 1.. store result entity @s Item.count int 1 run scoreboard players get #have seedling_roll
