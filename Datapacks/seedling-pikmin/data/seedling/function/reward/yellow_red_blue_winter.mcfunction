give @s minecraft:flint[minecraft:custom_name={text:"Yellow, Red and Blue Winter Pikmin",color:"gold",italic:false},minecraft:item_model="seedling:pikmin/yellow_red_blue_winter",minecraft:custom_data={seedling_pikmin:"yellow_red_blue_winter"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Yellow, Red and Blue Winter Pikmin","color":"gold"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
