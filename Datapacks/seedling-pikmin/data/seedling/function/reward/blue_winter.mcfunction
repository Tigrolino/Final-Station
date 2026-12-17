give @s minecraft:flint[minecraft:custom_name={text:"Blue Winter Pikmin",color:"aqua",italic:false},minecraft:item_model="seedling:pikmin/blue_winter",minecraft:custom_data={seedling_pikmin:"blue_winter"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Blue Winter Pikmin","color":"aqua"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
