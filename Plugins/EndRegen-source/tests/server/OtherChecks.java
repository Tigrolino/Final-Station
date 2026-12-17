package com.finalstation.checks;

import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.*;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.*;

final class OtherChecks {
    static void run(PlanChecks test, Player player) throws Exception {
        var world = Bukkit.getWorlds().getFirst();
        var at = new Location(world, 80.5, 80, 80.5);
        at.getBlock().setType(Material.OAK_FENCE, false);
        var knot = world.spawn(at, LeashHitch.class);
        var skeleton = world.spawn(at.clone().add(4, 0, 0), Skeleton.class, e -> e.setAI(false));
        var arrow = world.spawn(at.clone().add(0, 3, 0), Arrow.class, e -> e.setShooter(skeleton));
        var nativeWorld = ((CraftWorld) world).getHandle();
        var nativeKnot = ((CraftEntity) knot).getHandle();
        var damage =
                nativeKnot
                        .damageSources()
                        .arrow(
                                (net.minecraft.world.entity.projectile.arrow.AbstractArrow)
                                        ((CraftEntity) arrow).getHandle(),
                                ((CraftEntity) skeleton).getHandle());
        nativeKnot.hurtServer(nativeWorld, damage, 10);
        test.check(knot.isValid(), "real native skeleton-arrow hit preserves bridge knot");
        var golem =
                world.spawn(
                        at.clone().add(2, 0, 0),
                        CopperGolem.class,
                        e -> e.addScoreboardTag("leash_fences.leash_entity"));
        golem.setLeashHolder(knot);
        double hp = golem.getHealth();
        golem.damage(100, arrow);
        test.check(
                golem.getHealth() == hp && golem.isLeashed(),
                "skeleton arrow preserves tagged bridge copper golem and lead");
        var cow = world.spawn(at.clone().add(1, 0, 1), Cow.class);
        cow.setLeashHolder(knot);
        hp = cow.getHealth();
        cow.damage(100, arrow);
        test.check(
                cow.getHealth() == hp && cow.isLeashed(),
                "skeleton arrow cannot kill a leashed animal");
        var event = new EntityUnleashEvent(cow, EntityUnleashEvent.UnleashReason.DISTANCE, true);
        Bukkit.getPluginManager().callEvent(event);
        test.check(
                event.isCancelled() && !event.isDropLeash(),
                "distance cancellation suppresses lead drops");
        var gone = new EntityUnleashEvent(cow, EntityUnleashEvent.UnleashReason.HOLDER_GONE, true);
        Bukkit.getPluginManager().callEvent(gone);
        test.check(
                !gone.isCancelled() && gone.isDropLeash(),
                "missing-holder cleanup preserves vanilla lead refund");
        var cut = new PlayerUnleashEntityEvent(cow, player, EquipmentSlot.HAND, true);
        Bukkit.getPluginManager().callEvent(cut);
        test.check(!cut.isCancelled(), "player shearing/removal allowed");
        var change =
                new EntityChangeBlockEvent(skeleton, at.getBlock(), Material.AIR.createBlockData());
        Bukkit.getPluginManager().callEvent(change);
        test.check(change.isCancelled(), "mob cannot remove occupied fence");
        var blast =
                new EntityExplodeEvent(
                        skeleton,
                        at,
                        new ArrayList<>(List.of(at.getBlock())),
                        1,
                        ExplosionResult.DESTROY);
        Bukkit.getPluginManager().callEvent(blast);
        test.check(blast.blockList().isEmpty(), "explosion preserves occupied fence");
        var hitPlayer =
                new org.bukkit.event.hanging.HangingBreakByEntityEvent(
                        knot,
                        player,
                        org.bukkit.damage.DamageSource.builder(
                                        org.bukkit.damage.DamageType.PLAYER_ATTACK)
                                .withCausingEntity(player)
                                .withDirectEntity(player)
                                .build());
        Bukkit.getPluginManager().callEvent(hitPlayer);
        test.check(!hitPlayer.isCancelled(), "player can remove bridge knot");
        var before =
                world.getEntitiesByClass(Item.class).stream()
                        .filter(i -> i.getItemStack().getType() == Material.LEAD)
                        .count();
        test.check(before == 0, "cancelled arrow and distance paths create no dropped leads");
        cow.remove();
        golem.remove();
        knot.remove();
        arrow.remove();
        skeleton.remove();

        var decor = (JavaPlugin) Bukkit.getPluginManager().getPlugin("PlaceableDecor");
        var file = decor.getDataFolder().toPath().resolve("config.yml").toFile();
        var config = YamlConfiguration.loadConfiguration(file);
        double[] angles = {0, 7, 22.5, 69, 135, -35, 359.99};
        for (int directions : new int[] {8, 16}) {
            config.set("defaults.rotation-snap", directions);
            config.set("snap-bypass-sneak", true);
            config.save(file);
            decor.onCommand(
                    Bukkit.getConsoleSender(),
                    decor.getCommand("placeabledecor"),
                    "placeabledecor",
                    new String[] {"reload"});
            for (int index = 0; index < angles.length; index++) {
                int x = 100 + index * 3;
                var block = world.getBlockAt(x, 180, 100);
                block.setType(Material.STONE, false);
                world.getBlockAt(x, 181, 100).setType(Material.AIR, false);
                world.getBlockAt(x, 182, 100).setType(Material.AIR, false);
                double radians = Math.toRadians(angles[index]);
                ((CraftEntity) player)
                        .getHandle()
                        .setPos(x + .5 - Math.sin(radians) * 3, 181, 100.5 + Math.cos(radians) * 3);
                player.setGameMode(GameMode.SURVIVAL);
                player.setSneaking(false);
                var item =
                        Bukkit.getItemFactory()
                                .createItemStack(
                                        "minecraft:flint[minecraft:item_model=\"seedling:pikmin/blue_bud\",minecraft:custom_data={seedling_pikmin:\"blue_bud\"}]");
                item.setAmount(2);
                player.getInventory().setItemInMainHand(item);
                var place =
                        new PlayerInteractEvent(
                                player,
                                Action.RIGHT_CLICK_BLOCK,
                                item,
                                block,
                                BlockFace.UP,
                                EquipmentSlot.HAND,
                                new Vector(.5, 1, .5));
                Bukkit.getPluginManager().callEvent(place);
                var cushion =
                        world
                                .getNearbyEntities(new Location(world, x + .5, 181, 100.5), 1, 1, 1)
                                .stream()
                                .filter(Cushion.class::isInstance)
                                .map(Cushion.class::cast)
                                .findFirst()
                                .orElseThrow();
                double snapped = ((cushion.getYaw() % 360) + 360) % 360;
                double expected =
                        (Math.floor(
                                                (((angles[index] % 360) + 360) % 360)
                                                                / (360.0 / directions)
                                                        + .5)
                                        * (360.0 / directions))
                                % 360;
                test.check(
                        Math.abs(snapped - expected) < .01,
                        "native cushion snap=" + directions + " angle=" + angles[index]);
                var display =
                        world.getNearbyEntities(cushion.getLocation(), .3, .3, .3).stream()
                                .filter(ItemDisplay.class::isInstance)
                                .map(ItemDisplay.class::cast)
                                .findFirst()
                                .orElseThrow();
                test.check(
                        Math.abs(display.getYaw() - cushion.getYaw()) < .01,
                        "display inherits snapped cushion yaw");
                cushion.remove();
                display.remove();
            }
        }
    }
}
