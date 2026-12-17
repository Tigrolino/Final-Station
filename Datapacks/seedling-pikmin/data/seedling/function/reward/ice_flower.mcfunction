give @s minecraft:flint[minecraft:custom_name={text:"Ice Flower Pikmin",color:"blue",italic:false},minecraft:item_model="seedling:pikmin/ice_flower",minecraft:custom_data={seedling_pikmin:"ice_flower"}] 1
tellraw @s [{"text":"Discovered ","color":"gray"},{"text":"Ice Flower Pikmin","color":"blue"},{"text":"!","color":"gray"}]
playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2
