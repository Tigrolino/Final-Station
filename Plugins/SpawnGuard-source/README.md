# SpawnGuard

Protects The Final Station's spawn region and controls plant growth and mob block damage.

## Requirements

Paper 26.3 and Java 25.

## Behavior

- Vines do not spread naturally. Bone meal grows them down, sideways or upward when space allows.
- Endermen cannot move blocks. Creeper explosions can hurt entities but do not damage blocks or decorations.
- Active leash knots, Leash Fences helper golems and leashed animals resist non-player damage. Occupied fence posts resist mob changes, fire and explosions. Player removal, shearing and fence breaking remain supported. Vanilla refunds a lead when its endpoint disappears.
- The configured spawn region blocks building and changes to decorations. Operators can bypass player restrictions when enabled.
- Fluids, pistons, fire, explosions and mobs cannot damage the region.
- Doors and containers remain usable. Optional settings prevent PvP, hunger loss, anvil wear and selected mob spawns.

## Commands and configuration

Settings are stored in `plugins/SpawnGuard/config.yml`. `/spawnguard reload` reloads the config. It requires `spawnguard.reload`, granted to operators by default.

`blocked-growth` controls natural plant spread. `no-block-damage-mobs` applies in every world. Settings under `region` control its world, corners, operator bypass and protection rules.

## Build

```sh
mvn package
```

Run from this project folder with Java 25 and Maven. The output is `target/SpawnGuard-1.5.1.jar`.

## Lead settings and testing

`leads.protect-from-mobs` enables lead protection. `leads.protect-support-blocks` protects occupied fences. `leads.worlds: []` applies everywhere; list world names to restrict it. `leads.allowed-unleash-reasons` defaults to `[PLAYER_UNLEASH]`. Existing configuration files inherit these defaults without replacement. Missing or removed endpoints use vanilla cleanup because Paper does not honor cancellation for those notifications.

JUnit tests cover player, skeleton, projectile, TNT and unknown damage sources. Run `mvn test`, or use the repository's plugin builder, which also runs the tests.

On a disposable Paper server, test a Leash Fences bridge (tagged copper golems and leash knots) against skeleton arrows, a creeper, fire and animal movement. Count lead items before and after each cancelled break. Check that survival and creative players can cut leads, shear them, kill a leashed animal and break the occupied fence. Check boats and minecarts if your datapacks use them, and repeat after a restart. The server harness also checks native skeleton-arrow damage, distance-drop suppression and player removal events.
