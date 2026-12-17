give @s minecraft:flint[minecraft:custom_name={text:"Yellow Christmas Stocking Pikmin",color:"gold",italic:false},minecraft:item_model="seedling:pikmin/stocking_yellow_pikmin_xmas",minecraft:custom_data={seedling_pikmin:"stocking_yellow_pikmin_xmas"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Yellow Christmas Stocking Pikmin","color":"gold"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
