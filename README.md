<p align="center">
  <img src="final-station-banner.jpg" alt="The Final Station banner" width="100%">
</p>

# The Final Station

Custom plugin sources, datapacks, Skripts and the resource pack for The Final Station Minecraft server. The current server runs Paper 26.3 with Java 25.

## Layout

| Folder | Contents |
| --- | --- |
| `Plugins/` | Active custom plugin projects; see [Plugins/README.md](Plugins/README.md) |
| `Datapacks/` | Maintained unpacked datapacks |
| `Resourcepack/` | Server resource pack |
| `Skripts/` | Server scripts |

## Custom plugins

| Plugin | Purpose |
| --- | --- |
| [SpawnGuard](Plugins/SpawnGuard-source/README.md) | Spawn and lead protection, vine growth and mob block-damage rules |
| [StatsPlugin](Plugins/StatsPlugin-source/README.md) | Statistics menus, leaderboards and player status tags |
| [PlaceableDecor](Plugins/PlaceableDecor-source/README.md) | Collectible Pikmin and hats with per-model rotation snapping, and a creative menu with every custom item |
| [EndRegen](Plugins/EndRegen-source/README.md) | Protected and verified End structure restoration with cryptic announcements |
| [Final Station Map](Plugins/FinalStationMap-source/README.md) | Pl3xMap port and web branding |

Build instructions are in each plugin's README. Downloads are available under [Releases](https://github.com/Tigrolino/Final-Station/releases).

## Datapacks

| Folder | Purpose |
| --- | --- |
| `all-achievements` | Completionist advancement |
| `copper-cutting` | Stonecutter recipes for copper doors, trapdoors, bars and lightning rods ([Copper Cutting](https://modrinth.com/datapack/copper-cutting) by notblue, CC BY-NC-SA 4.0 - see the pack's `license.txt`) |
| [creek-biome](Datapacks/creek-biome/README.md) | Extra creek biomes with dye-coloured water |
| `custom-paintings` | Custom paintings used by the resource pack |
| [final-station-crafting](Datapacks/final-station-crafting/README.md) | Custom recipes |
| `final-station-guide` | Traveller's Guide book and updates |
| [murder-mystery](Datapacks/murder-mystery/README.md) | Murder mystery event |
| `painting-picker` | Painting selection through a stonecutter |
| `seedling-pikmin` | Seedlings that give collectible Pikmin: normal, food, spooky, Christmas and winter |
| `smelted-leather` | Rotten flesh to leather recipes |

## Skripts and resource pack

Skript files start with their commands, permissions and dependencies. They cover ranks, worlds, whitelist management, height, announcements and server events. Some require LuckPerms, Multiverse, Geyser or Floodgate.

Resource pack 1.0.8 contains custom hats, staffs, paintings, guide-book artwork and Seedling/Pikmin models, including food collectibles and the Christmas and winter Pikmin, seedlings and stockings. PlaceableDecor supports per-model rotation settings. The guide book is maintained separately.

## Style and credits

See [STYLE.md](STYLE.md) for formatting and project layout.

Final Station work by Tigrolino and The3dGamerz. StatsPlugin originated with StarMaster. Pl3xMap and the included parser retain their upstream attribution. Third-party datapacks retain their authors' metadata. The separately supplied Drop Head plugin is by Solme; see [plugin notes](Plugins/README.md).

The repository's own work is covered by [LICENSE](LICENSE). Upstream components retain their own licenses.
