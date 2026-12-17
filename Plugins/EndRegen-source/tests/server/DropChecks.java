package com.finalstation.checks;

import org.bukkit.*;
import org.bukkit.block.Chest;
import org.bukkit.entity.Item;
import org.bukkit.event.*;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.inventory.*;

import java.util.*;
import java.util.concurrent.*;

final class DropChecks implements Listener {
    private final EndChecks suite;
    private final List<Item> spawned = new ArrayList<>();
    private Item existing, betweenBatches;
    private boolean recording;

    DropChecks(EndChecks suite) {
        this.suite = suite;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spawned(ItemSpawnEvent event) {
        if (recording && event.getLocation().getWorld() == suite.world)
            spawned.add(event.getEntity());
    }

    @SuppressWarnings("unchecked")
    void run() throws Exception {
        Bukkit.getPluginManager().registerEvents(this, suite.test);
        Chest chest = (Chest) suite.world.getBlockAt(261, 104, 263).getState();
        chest.getBlockInventory().clear();
        chest.getBlockInventory().setItem(0, new ItemStack(Material.DIAMOND, 17));
        var barrel = suite.world.getBlockAt(257, 110, 257);
        barrel.setType(Material.BARREL, false);
        ((InventoryHolder) barrel.getState())
                .getInventory()
                .setItem(0, new ItemStack(Material.EMERALD, 4));
        existing =
                suite.world.dropItem(
                        new Location(suite.world, 262, 112, 265), unique(Material.NETHER_STAR));
        existing.setGravity(false);
        existing.setPickupDelay(Integer.MAX_VALUE);
        recording = true;
        var reset =
                (CompletableFuture<Boolean>)
                        suite.call(
                                suite.plugin,
                                "execute",
                                suite.ship,
                                true,
                                false,
                                Bukkit.getConsoleSender(),
                                false);
        Bukkit.getScheduler()
                .runTaskLater(
                        suite.test,
                        () -> {
                            betweenBatches =
                                    suite.world.dropItem(
                                            new Location(suite.world, 262, 112, 265),
                                            unique(Material.CLOCK));
                            betweenBatches.setGravity(false);
                            betweenBatches.setPickupDelay(Integer.MAX_VALUE);
                        },
                        8);
        reset.whenComplete(
                (ok, error) ->
                        Bukkit.getScheduler()
                                .runTaskLater(
                                        suite.test,
                                        () -> {
                                            try {
                                                recording = false;
                                                if (error != null)
                                                    throw new RuntimeException(error);
                                                suite.test.check(
                                                        Boolean.TRUE.equals(ok),
                                                        "reset with populated chest and forced"
                                                                + " player container succeeds");
                                                suite.test.check(
                                                        existing.isValid(),
                                                        "pre-existing loose item survives reset");
                                                suite.test.check(
                                                        betweenBatches != null
                                                                && betweenBatches.isValid(),
                                                        "unrelated item spawned between mutation"
                                                                + " batches survives");
                                                var unwanted =
                                                        spawned.stream()
                                                                .filter(
                                                                        i ->
                                                                                !i.getUniqueId()
                                                                                        .equals(
                                                                                                betweenBatches
                                                                                                        .getUniqueId()))
                                                                .toList();
                                                suite.test.check(
                                                        unwanted.isEmpty(),
                                                        "reset creates no loose items; observed "
                                                                + unwanted.stream()
                                                                        .map(
                                                                                i ->
                                                                                        i.getItemStack()
                                                                                                .toString())
                                                                        .toList());
                                                restore();
                                            } catch (Throwable e) {
                                                suite.fail(e);
                                            }
                                        },
                                        4));
    }

    private ItemStack unique(Material material) {
        var stack = new ItemStack(material);
        stack.editMeta(
                meta ->
                        meta.displayName(
                                net.kyori.adventure.text.Component.text(
                                        "Drop fixture " + UUID.randomUUID())));
        return stack;
    }

    @SuppressWarnings("unchecked")
    void restore() throws Exception {
        String id = (String) suite.field(suite.ship, "id");
        List<String> backups = (List<String>) suite.field(suite.plugin, "backupNames");
        String backup =
                backups.stream()
                        .filter(n -> n.matches(id + "-\\d+\\.nbt"))
                        .max(String::compareTo)
                        .orElseThrow();
        spawned.clear();
        recording = true;
        suite.plugin.onCommand(
                Bukkit.getConsoleSender(),
                suite.plugin.getCommand("endregen"),
                "endregen",
                new String[] {"restore", id, backup});
        Bukkit.getScheduler()
                .runTaskTimer(
                        suite.test,
                        task -> {
                            try {
                                if ((boolean) suite.field(suite.plugin, "busy")) return;
                                task.cancel();
                                recording = false;
                                suite.test.check(
                                        spawned.isEmpty(),
                                        "backup restoration creates no loose items");
                                var contents =
                                        ((InventoryHolder)
                                                        suite.world
                                                                .getBlockAt(257, 110, 257)
                                                                .getState())
                                                .getInventory();
                                suite.test.check(
                                        contents.getItem(0)
                                                .equals(new ItemStack(Material.EMERALD, 4)),
                                        "backup retains overwritten container contents");
                                suite.test.check(
                                        existing.isValid() && betweenBatches.isValid(),
                                        "restore preserves unrelated loose items");
                                existing.remove();
                                betweenBatches.remove();
                                Bukkit.shutdown();
                            } catch (Throwable e) {
                                task.cancel();
                                suite.fail(e);
                            }
                        },
                        10,
                        10);
    }
}
