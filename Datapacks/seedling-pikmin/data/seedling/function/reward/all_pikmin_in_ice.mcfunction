give @s minecraft:flint[minecraft:custom_name={text:"All Pikmin in Ice",color:"aqua",italic:false},minecraft:item_model="seedling:pikmin/all_pikmin_in_ice",minecraft:custom_data={seedling_pikmin:"all_pikmin_in_ice"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"All Pikmin in Ice","color":"aqua"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
