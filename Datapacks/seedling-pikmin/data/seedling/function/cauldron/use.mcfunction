# Uses up #n times $(per) of $(item) from the items in this cauldron, spread over as many stacks as needed.
$scoreboard players set #need seedling_roll $(per)
scoreboard players operation #need seedling_roll *= #n seedling_roll
$execute as @e[type=minecraft:item,tag=!seedling_made,dx=0,dy=0,dz=0] if items entity @s contents minecraft:$(item) run function seedling:cauldron/take
