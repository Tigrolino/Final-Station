scoreboard objectives add seedling_roll dummy
scoreboard objectives add seedling_stage dummy
scoreboard objectives add seedling_lock dummy
tellraw @a [{"text":"[Seedling] ","color":"green"},{"text":"Pikmin loot system loaded.","color":"white"}]
schedule function seedling:cauldron/loop 10t replace
