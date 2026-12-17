give @s minecraft:flint[minecraft:custom_name={text:"Purple Food Pikmin",color:"dark_purple",italic:false},minecraft:item_model="seedling:pikmin/purple_food",minecraft:custom_data={seedling_pikmin:"purple_food"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Purple Food Pikmin","color":"dark_purple"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
