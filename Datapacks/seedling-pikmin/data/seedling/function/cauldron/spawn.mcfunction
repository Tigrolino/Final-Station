# Drops the finished seedlings (#n of them) in the cauldron with a splash.
summon minecraft:item ~ ~ ~ {Tags:["seedling_made","seedling_new"],PickupDelay:10s,Motion:[0.0d,0.2d,0.0d],Item:{id:"minecraft:flint",count:1}}
$execute as @e[type=minecraft:item,tag=seedling_new,limit=1] run function seedling:item/$(item)
execute store result entity @e[type=minecraft:item,tag=seedling_new,limit=1] Item.count int 1 run scoreboard players get #n seedling_roll
tag @e[type=minecraft:item,tag=seedling_new] remove seedling_new
particle minecraft:happy_villager ~ ~0.3 ~ 0.25 0.2 0.25 0.05 12
particle minecraft:splash ~ ~0.3 ~ 0.25 0.1 0.25 0.1 16
playsound minecraft:block.amethyst_block.chime block @a[distance=..16] ~ ~ ~ 0.8 1.4
playsound minecraft:entity.generic.splash block @a[distance=..16] ~ ~ ~ 0.4 1.4
