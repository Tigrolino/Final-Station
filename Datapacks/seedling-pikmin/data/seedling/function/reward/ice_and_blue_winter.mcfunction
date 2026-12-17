give @s minecraft:flint[minecraft:custom_name={text:"Ice and Blue Winter Pikmin",color:"aqua",italic:false},minecraft:item_model="seedling:pikmin/ice_and_blue_winter",minecraft:custom_data={seedling_pikmin:"ice_and_blue_winter"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Ice and Blue Winter Pikmin","color":"aqua"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
