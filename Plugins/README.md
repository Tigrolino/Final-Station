# Custom plugins

These are the maintained plugin sources for The Final Station. All target Paper 26.3 and Java 25.

| Project | Server plugin name | Release JAR |
| --- | --- | --- |
| [SpawnGuard](SpawnGuard-source/README.md) | SpawnGuard | `SpawnGuard-1.5.1.jar` |
| [StatsPlugin](StatsPlugin-source/README.md) | StatsPlugin | `StatisticsViewer-1.8.jar` |
| [PlaceableDecor](PlaceableDecor-source/README.md) | PlaceableDecor | `PlaceableDecor-1.3.0.jar` |
| [Final Station Map](FinalStationMap-source/README.md) | Pl3xMap | `Pl3xMap-26.3-555-finalstation-3.jar` |
| [EndRegen](EndRegen-source/README.md) | EndRegen | `EndRegen-1.1.1.jar` |
| [FinalStation](FinalStation-source/README.md) | FinalStation | `FinalStation-1.0.1.jar` |

See each project's README for commands, configuration and build instructions.

## Local test dependencies

SpawnGuard has no plugin dependencies. PlaceableDecor needs the configured resource pack for its models; SpawnGuard is optional for spawn protection. EndRegen optionally integrates with DiscordSRV 1.30.5. StatsPlugin optionally uses PlaceholderAPI. Final Station Map is a modified Pl3xMap build. All require Paper 26.3 and Java 25.

## HeadSmith: upstream plugin

[HeadSmith](https://modrinth.com/plugin/headsmith) adds a catalog of decorative heads with crafting and stonecutter recipes (`/headsmith show`, `/headsmith search`). It is a separate, locally supplied JAR under an all-rights-reserved license, so nothing from it is stored in this repository. The Final Station head recipes in `final-station-crafting` stay alongside it.

## DropHead 2.0.0: retained upstream plugin

[Drop Head by Solme](https://modrinth.com/datapack/drop-head), with [upstream source and license](https://github.com/Solmeye/Drop-Head), remains a separate, locally supplied JAR. The project lists LGPL-3.0-only. No upstream implementation was copied into this repository. The existing plugin loads on the target Paper build without a legacy-plugin warning, so no PlayerHeads replacement is needed.

### Behaviour

The old JAR has one `PlayerDeathEvent` listener. Every player death adds exactly one `PLAYER_HEAD` to `event.getDrops()`, with `SkullMeta.setOwningPlayer` set to the dead player. There is no killer/PvP condition, custom name, lore, permission, configuration or message. It does not spawn items manually or inspect `keepInventory`; it adds the same head to the event's drop list in either case, leaving final drop processing to Paper. `Main.onEnable` only registers that listener. This behavior was checked from both classes' bytecode and through the target server's event pipeline. Confirm the rendered skin with a real client when testing an authenticated player's death.
