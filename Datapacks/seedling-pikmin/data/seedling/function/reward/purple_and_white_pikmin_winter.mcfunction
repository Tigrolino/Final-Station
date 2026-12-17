give @s minecraft:flint[minecraft:custom_name={text:"Purple and White Winter Pikmin",color:"light_purple",italic:false},minecraft:item_model="seedling:pikmin/purple_and_white_pikmin_winter",minecraft:custom_data={seedling_pikmin:"purple_and_white_pikmin_winter"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Purple and White Winter Pikmin","color":"light_purple"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
