# PlaceableDecor

Places collectible items as stationary decorations using Minecraft's cushion placement rules. The default config includes 20 Pikmin variants. The [hat example](examples/config-with-hats.yml) includes all 49 Pikmin from the Seedling Pikmin datapack (normal, food, spooky, Christmas, winter and stocking), the plain renamed Stocking and the 37 named hats from the resource pack.

## Requirements

Paper 26.3, Java 25 and the resource pack containing the configured models. Spawn protection integrates with SpawnGuard.

## Use

- Right-click a surface with a configured item to place it. The model stays upright and faces the player who placed it.
- Shelves, doors, chests and buttons keep their normal interactions. Sneak + right-click to place on an interactive block instead.
- Punch a decoration to collect it. Removing its support also breaks it and drops the original item.
- Survival placement uses one item. Creative placement uses none; creative breaking produces no drop.
- Everyone can place and collect decorations outside spawn. SpawnGuard's configured operator bypass applies inside spawn.

## Commands

| Command | Purpose |
| --- | --- |
| `/placeabledecor reload` | Reload variant definitions |
| `/placeabledecor status` | Show loaded decorations and server tick statistics |
| `/customitems` | Open a chest menu with every custom item; creative mode only |

`/customitems` is open to everyone (`finalstation.decor.menu`, granted by default) but only works in creative mode. Clicking an item gives one copy. The menu is rebuilt each time it opens, in this order:

1. Seedlings and Pikmin from the Seedling Pikmin datapack in the main world (`data/seedling/function/item` and `reward`), Pikmin in decor config order.
2. The other decor variants (hats, the Stocking), in config order.
3. Every custom painting variant in the world's datapacks.
4. The `menu-items` list from the config.

Items fill the whole chest; with more than 54, the bottom corners turn into page arrows. From the console the command prints how many items the menu would show.

`/pikmindecor` remains an alias. Administration requires `finalstation.decor.admin`, granted to operators by default. The old `finalstation.pikmin.admin` permission remains supported.

## Configuration

Edit `plugins/PlaceableDecor/config.yml`. A variant matches the material and item model, with optional exact plain-text `custom-name` and top-level custom-data string checks:

```yaml
variants:
  hat_frog:
    material: CARVED_PUMPKIN
    item-model: minecraft:carved_pumpkin
    custom-name: "Frog"
    scale: 1.0
    offset-y: 0.5
    yaw-offset: 0.0
    hitbox-width: 0.9
    hitbox-height: 1.0
```

Omit both `custom-data-key` and `custom-data-value` when matching without custom data. Use a distinct material/model/name combination for each variant. Unlisted items are ignored.

`menu-item-model` and `menu-name` change how the menu hands out a variant: it gets that item model and name instead of the anvil name. Copies with that model are placed like the renamed ones. The hat example uses this for the Bicorn (`finalstation:bicorn_hat`, "Bluke0's Hat").

`menu-items` adds anything else to the menu, written like `/give` item arguments, or `loot <table>` for what a loot table gives:

```yaml
menu-items:
  - 'minecraft:stick[minecraft:item_model="minecraft:foreststaff",minecraft:item_name="The3dGamerz''s Staff"]'
  - 'loot finalstation:guide'
```

Distances are in blocks; yaw is in degrees. With display transform `NONE`, a model whose lowest point is Y=0 normally needs `offset-y` equal to half its scale. Hitbox width must be positive and at most one block. Values under `defaults` apply unless overridden per variant. Invalid reloads leave the previous definitions active. Rendering changes affect new placements.

## Build

From this project folder with Java 25 and Maven:

```sh
mvn package
```

The JAR is written to `target/`. Native cushion access is isolated in `NativeCushions`; check compatibility when changing Minecraft versions.

## Rotation settings

| Setting | Default | Meaning |
| --- | --- | --- |
| `defaults.rotation-snap` | `8` | Number of equally spaced facing directions: `0`, `4`, `8`, `16` or `32` |
| `variants.<id>.rotation-snap` | Inherited | Override snapping for one model |
| `snap-bypass-sneak` | `false` | Allow free-angle placement while sneaking |

Eight directions use 45-degree steps; sixteen use 22.5-degree steps. The final facing angle includes `yaw-offset` once, then rounds to the nearest direction; halfway angles round clockwise. The hat example uses sixteen directions for hats and eight for Pikmin. Existing decorations keep their stored rotation. Config version 3 adds the default for older files after validation, preserving explicit values and creating `config.yml.bak` before rewriting.

## Testing

Run `mvn test`, or the repository's plugin builder, for angle and config-migration tests. On a disposable Paper 26.3 server, place a Pikmin and a hat at seven angles with eight and sixteen directions. Confirm that the cushion backing and display face together, sneak bypass works, a per-model override wins over the default, and an invalid reload keeps the previous settings. Rejoin and restart to check that existing decorations keep their rotation and original item.
