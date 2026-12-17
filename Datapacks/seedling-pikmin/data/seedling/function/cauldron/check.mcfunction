# Runs at the corner of a water cauldron. Every recipe needs 2 Lapis Lazuli, 2 Carrots, 2 Potatoes, a Diamond Block and a Bowl,
# plus one item that picks the seedling: Azure Bluet (Seedling), Glistering Melon Slice (Christmas) or Blue Ice (Winter).
# Stacks work: it makes as many seedlings as the items in the cauldron allow.
scoreboard players set #lapis seedling_roll 0
scoreboard players set #carrot seedling_roll 0
scoreboard players set #potato seedling_roll 0
scoreboard players set #diamond seedling_roll 0
scoreboard players set #bowl seedling_roll 0
scoreboard players set #bluet seedling_roll 0
scoreboard players set #melon seedling_roll 0
scoreboard players set #ice seedling_roll 0
execute as @e[type=minecraft:item,tag=!seedling_made,dx=0,dy=0,dz=0] run function seedling:cauldron/count

scoreboard players set #two seedling_roll 2
scoreboard players operation #n seedling_roll = #lapis seedling_roll
scoreboard players operation #n seedling_roll /= #two seedling_roll
scoreboard players operation #carrot seedling_roll /= #two seedling_roll
scoreboard players operation #potato seedling_roll /= #two seedling_roll
scoreboard players operation #n seedling_roll < #carrot seedling_roll
scoreboard players operation #n seedling_roll < #potato seedling_roll
scoreboard players operation #n seedling_roll < #diamond seedling_roll
scoreboard players operation #n seedling_roll < #bowl seedling_roll

# The first special item found picks the recipe.
scoreboard players set #kind seedling_roll 0
execute if score #bluet seedling_roll matches 1.. run scoreboard players set #kind seedling_roll 1
execute if score #kind seedling_roll matches 0 if score #melon seedling_roll matches 1.. run scoreboard players set #kind seedling_roll 2
execute if score #kind seedling_roll matches 0 if score #ice seedling_roll matches 1.. run scoreboard players set #kind seedling_roll 3
execute if score #kind seedling_roll matches 0 run return 0
execute if score #kind seedling_roll matches 1 run scoreboard players operation #n seedling_roll < #bluet seedling_roll
execute if score #kind seedling_roll matches 2 run scoreboard players operation #n seedling_roll < #melon seedling_roll
execute if score #kind seedling_roll matches 3 run scoreboard players operation #n seedling_roll < #ice seedling_roll
execute if score #n seedling_roll matches ..0 run return 0

function seedling:cauldron/use {item:"lapis_lazuli",per:2}
function seedling:cauldron/use {item:"carrot",per:2}
function seedling:cauldron/use {item:"potato",per:2}
function seedling:cauldron/use {item:"diamond_block",per:1}
function seedling:cauldron/use {item:"bowl",per:1}
execute if score #kind seedling_roll matches 1 run function seedling:cauldron/use {item:"azure_bluet",per:1}
execute if score #kind seedling_roll matches 2 run function seedling:cauldron/use {item:"glistering_melon_slice",per:1}
execute if score #kind seedling_roll matches 3 run function seedling:cauldron/use {item:"blue_ice",per:1}

execute if score #kind seedling_roll matches 1 positioned ~0.5 ~0.5 ~0.5 run function seedling:cauldron/spawn {item:"seedling"}
execute if score #kind seedling_roll matches 2 positioned ~0.5 ~0.5 ~0.5 run function seedling:cauldron/spawn {item:"christmas_seedling"}
execute if score #kind seedling_roll matches 3 positioned ~0.5 ~0.5 ~0.5 run function seedling:cauldron/spawn {item:"winter_seedling"}
