# Changelog

## 2026-12-17

### Resource pack 1.0.8

- Christmas, winter and stocking Pikmin, plus Christmas, winter and huge winter seedlings.
- Remodelled food and red flower Pikmin.
- Pikmin stockings (a Flint renamed "Stocking") and ice cream (a Golden Carrot renamed "ice-cream").
- An OptiFine model for baby chickens.
- A separate Bicorn hat model (`finalstation:bicorn_hat`) for the PlaceableDecor menu.
- Four new paintings: Burrow Buddies, Frostbound and Lantern in the Deep by BreadleyYourHero, and Loading at Bay by Bluke0. They can be picked in the stonecutter like the other custom paintings.

### Datapacks

- **seedling-pikmin** now covers every seedling: normal, huge, gold, old gold, Christmas, winter and Christmas & winter. Seedlings give normal, food, spooky, Christmas, winter and stocking Pikmin.
  - Seedlings are made by dropping 2 Lapis Lazuli, 2 Carrots, 2 Potatoes, a Diamond Block, a Bowl and one more item into a water cauldron. The extra item picks the seedling. The recipes are not shown in any recipe book. Stacks work: the cauldron makes as many seedlings as the items allow, and leftovers stay in it.

    | Extra item | Seedling |
    | --- | --- |
    | Azure Bluet | Seedling |
    | Glistering Melon Slice | Christmas Seedling |
    | Blue Ice | Winter Seedling |

  - The give commands are gone. Creative players can take any seedling or Pikmin from `/customitems` (see PlaceableDecor).
  - Older seedlings still open.
- **final-station-crafting** adds 2x2 coral block recipes for all five colours, live and dead. Coral and fans of the same colour can be mixed.
- **copper-cutting** (new): stonecutter recipes for copper doors, trapdoors, bars and lightning rods. [Copper Cutting](https://modrinth.com/datapack/copper-cutting) by notblue.
- **creek-biome** (new): extra creek biomes with dye-coloured water, with a README listing every variant.
- **murder-mystery** gets testing notes in its README.

### Plugins

- **PlaceableDecor 1.3.0**
  - Rotation snapping per model. Hats use 16 directions, Pikmin 8.
  - Older configs are upgraded automatically.
  - The hat example config covers all 49 Pikmin, the Stocking and 37 hats.
  - `/customitems` opens a creative-only chest with every custom item:
    - seedlings and Pikmin
    - hats and the Stocking
    - custom paintings
    - the staffs and food items
    - the guide book

    Staffs and the Bicorn hat show their makers' names instead of the anvil names: The3dGamerz's, BreadleyYourHero's and Bluke0's Staff, and Bluke0's Hat. More items can be added with the `menu-items` config list.
- **SpawnGuard 1.5.1** extends lead protection to Leash Fences helper golems, leashed animals and occupied fence posts. Players can still remove leads, and vanilla still refunds a lead when its endpoint goes away.
- **EndRegen 1.1.1** (new) restores selected End structures from the vanilla template, with container protection, backups, verification and cryptic chat and Discord announcements. The repository ships only an example message catalog.
- **FinalStation 1.0.1** (new) sends activity counts to the Final Station bot and keeps the whitelist in sync with the SMP members on Discord.
- The plugin README documents the upstream HeadSmith and DropHead plugins.
- StatsPlugin and Final Station Map get testing notes in their READMEs.
