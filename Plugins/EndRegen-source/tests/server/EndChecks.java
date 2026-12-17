package com.finalstation.checks;

import org.bukkit.*;
import org.bukkit.block.structure.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.structure.Structure;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

final class EndChecks {
    final PlanChecks test;
    final JavaPlugin plugin;
    Object ship, template;
    World world;
    int step;
    String mode = "normal";

    EndChecks(PlanChecks test) {
        this.test = test;
        plugin = (JavaPlugin) Bukkit.getPluginManager().getPlugin("EndRegen");
    }

    Object field(Object object, String name) throws Exception {
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }

    void set(Object object, String name, Object value) throws Exception {
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(object, value);
    }

    Object call(Object object, String name, Object... args) throws Exception {
        for (Method m : object.getClass().getDeclaredMethods())
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(object, args);
            }
        throw new NoSuchMethodException(name);
    }

    void start() {
        Bukkit.getScheduler()
                .runTaskTimer(
                        test,
                        task -> {
                            try {
                                if (field(plugin, "template") == null
                                        || (boolean) field(plugin, "busy")) return;
                                task.cancel();
                                setup();
                            } catch (Throwable e) {
                                task.cancel();
                                fail(e);
                            }
                        },
                        20,
                        20);
    }

    @SuppressWarnings("unchecked")
    void setup() throws Exception {
        world =
                Bukkit.getWorlds().stream()
                        .filter(w -> w.getEnvironment() == World.Environment.THE_END)
                        .findFirst()
                        .orElseThrow();
        set(plugin, "world", world);
        set(plugin, "ready", true);
        var shipClass =
                Class.forName(
                        "com.finalstation.endregen.Ship", true, plugin.getClass().getClassLoader());
        var ctor =
                shipClass.getDeclaredConstructor(
                        String.class, int.class, int.class, int.class, String.class);
        ctor.setAccessible(true);
        ship = ctor.newInstance(world.getName(), 256, 100, 256, "NONE");
        Object existing =
                ((Map<String, Object>) field(plugin, "ships")).get((String) field(ship, "id"));
        if (existing != null) ship = existing;
        template = field(plugin, "template");
        var box = ((org.bukkit.util.BoundingBox) call(template, "box", ship)).expand(1);
        for (int x = ((int) box.getMinX()) >> 4; x <= ((int) box.getMaxX()) >> 4; x++)
            for (int z = ((int) box.getMinZ()) >> 4; z <= ((int) box.getMaxZ()) >> 4; z++)
                world.getChunkAt(x, z).addPluginChunkTicket(test);
        ((Map<String, Object>) field(plugin, "ships")).put((String) field(ship, "id"), ship);
        call(plugin, "persist");
        Structure vanilla =
                Bukkit.getStructureManager()
                        .loadStructure(NamespacedKey.minecraft("end_city/ship"));
        test.check(vanilla != null, "vanilla ship loadStructure key resolves");
        test.getLogger()
                .info(
                        "Template size="
                                + field(template, "size")
                                + " markers="
                                + field(template, "markers"));
        var modeFile = test.getDataFolder().toPath().resolveSibling("check-mode.txt");
        if (java.nio.file.Files.exists(modeFile))
            mode = java.nio.file.Files.readString(modeFile).trim();
        if (mode.equals("recovery")) {
            test.check(
                    "Recovered backup".equals(field(ship, "verification")),
                    "startup recovered hard-killed reset");
            test.check(
                    world.getBlockAt(256, 101, 256).getType() == Material.DIAMOND_BLOCK,
                    "crash recovery restores pre-reset player block");
            test.check(
                    !java.nio.file.Files.exists(
                            plugin.getDataFolder().toPath().resolve("resetting.json")),
                    "recovery journal removed after durable restore");
            test.check(
                    world.getEntitiesByClass(ItemFrame.class).stream()
                                    .filter(
                                            f ->
                                                    f.getLocation().getBlockX() >= 256
                                                            && f.getLocation().getBlockX() < 269)
                                    .count()
                            == 1,
                    "crash recovery does not duplicate frames");
            Bukkit.shutdown();
            return;
        }
        if (mode.equals("discovery")) {
            discovery(0);
            return;
        }
        if (mode.equals("messages")) {
            MessageChecks.run(this);
            return;
        }
        if (mode.equals("drops")) {
            new DropChecks(this).run();
            return;
        }
        if (mode.equals("controls")) {
            controls();
            return;
        }
        if (mode.equals("probe")) {
            var at = new Location(world, 1200, 150, 1200);
            for (int x = 74; x <= 76; x++)
                for (int z = 74; z <= 77; z++) world.getChunkAt(x, z).addPluginChunkTicket(test);
            var parts = (List<Structure>) field(template, "batches");
            var placed =
                    (CompletableFuture<Void>)
                            call(
                                    plugin,
                                    "placeBatches",
                                    parts,
                                    at,
                                    StructureRotation.NONE,
                                    Mirror.NONE,
                                    false);
            placed.whenComplete(
                    (v, e) ->
                            Bukkit.getScheduler()
                                    .runTask(
                                            test,
                                            () -> {
                                                try {
                                                    if (e != null) throw new RuntimeException(e);
                                                    for (Object marker :
                                                            (List<Object>)
                                                                    field(template, "markers")) {
                                                        Object pos = call(marker, "position");
                                                        Material material =
                                                                world.getBlockAt(
                                                                                1200
                                                                                        + (int)
                                                                                                call(
                                                                                                        pos,
                                                                                                        "x"),
                                                                                150
                                                                                        + (int)
                                                                                                call(
                                                                                                        pos,
                                                                                                        "y"),
                                                                                1200
                                                                                        + (int)
                                                                                                call(
                                                                                                        pos,
                                                                                                        "z"))
                                                                        .getType();
                                                        test.getLogger()
                                                                .info(
                                                                        "PROBE raw Bukkit template"
                                                                                + " marker "
                                                                                + call(
                                                                                        marker,
                                                                                        "type")
                                                                                + " becomes "
                                                                                + material);
                                                        test.check(
                                                                material
                                                                        == Material.STRUCTURE_BLOCK,
                                                                "Bukkit places DATA markers without"
                                                                    + " handling their content");
                                                    }
                                                    Bukkit.shutdown();
                                                } catch (Throwable error) {
                                                    fail(error);
                                                }
                                            }));
            return;
        }
        if (mode.equals("crash")) {
            world.getBlockAt(256, 101, 256).setType(Material.DIAMOND_BLOCK, false);
            call(plugin, "execute", ship, true, false, Bukkit.getConsoleSender(), false);
            Bukkit.getScheduler()
                    .runTaskTimer(
                            test,
                            task -> {
                                try {
                                    if (java.nio.file.Files.exists(
                                                    plugin.getDataFolder()
                                                            .toPath()
                                                            .resolve("resetting.json"))
                                            && world.getBlockAt(256, 101, 256).getType()
                                                    == Material.AIR) {
                                        test.getLogger()
                                                .info(
                                                        "CRASH FIXTURE: killing process during"
                                                                + " block clearing");
                                        Runtime.getRuntime().halt(73);
                                    }
                                } catch (Throwable e) {
                                    task.cancel();
                                    fail(e);
                                }
                            },
                            1,
                            1);
            return;
        }
        next();
    }

    @SuppressWarnings("unchecked")
    void controls() throws Exception {
        String id = (String) field(ship, "id");
        // Drop tests intentionally restore this extra container; isolate the control fixture.
        var previousContainer = world.getBlockAt(257, 110, 257);
        if (previousContainer.getState() instanceof org.bukkit.inventory.InventoryHolder inventory)
            inventory.getInventory().clear();
        previousContainer.setType(Material.AIR, false);
        var chest = (org.bukkit.block.Chest) world.getBlockAt(261, 104, 263).getState();
        chest.getBlockInventory().clear();
        chest.getBlockInventory()
                .setItem(0, new org.bukkit.inventory.ItemStack(Material.DIAMOND, 3));
        world.getBlockAt(256, 101, 256).setType(Material.DIAMOND_BLOCK, false);
        byte[] backup = (byte[]) call(plugin, "snapshot", ship);
        String name = id + "-control-fixture.nbt";
        java.nio.file.Files.write(
                plugin.getDataFolder().toPath().resolve("backups").resolve(name), backup);
        chest.getBlockInventory()
                .setItem(0, new org.bukkit.inventory.ItemStack(Material.GOLD_INGOT, 9));
        world.getBlockAt(256, 101, 256).setType(Material.STONE, false);
        plugin.onCommand(
                Bukkit.getConsoleSender(),
                plugin.getCommand("endregen"),
                "endregen",
                new String[] {"restore", id, name});
        Bukkit.getScheduler()
                .runTaskTimer(
                        test,
                        task -> {
                            try {
                                if ((boolean) field(plugin, "busy")) return;
                                task.cancel();
                                test.check(
                                        world.getBlockAt(256, 101, 256).getType()
                                                == Material.DIAMOND_BLOCK,
                                        "manual restore restores decorative player blocks");
                                var restored =
                                        (org.bukkit.block.Chest)
                                                world.getBlockAt(261, 104, 263).getState();
                                test.check(
                                        restored.getBlockInventory()
                                                .getItem(0)
                                                .equals(
                                                        new org.bukkit.inventory.ItemStack(
                                                                Material.DIAMOND, 3)),
                                        "manual restore preserves exact prior inventory");
                                long count = (long) field(ship, "resetCount");
                                var dryrun =
                                        (CompletableFuture<Boolean>)
                                                call(
                                                        plugin,
                                                        "execute",
                                                        ship,
                                                        false,
                                                        true,
                                                        Bukkit.getConsoleSender(),
                                                        false);
                                dryrun.whenComplete(
                                        (ok, error) ->
                                                Bukkit.getScheduler()
                                                        .runTaskLater(
                                                                test,
                                                                () -> {
                                                                    try {
                                                                        if (error != null)
                                                                            throw new RuntimeException(
                                                                                    error);
                                                                        test.check(
                                                                                (long)
                                                                                                        field(
                                                                                                                ship,
                                                                                                                "resetCount")
                                                                                                == count
                                                                                        && world.getBlockAt(
                                                                                                                256,
                                                                                                                101,
                                                                                                                256)
                                                                                                        .getType()
                                                                                                == Material
                                                                                                        .DIAMOND_BLOCK,
                                                                                "dry run makes no"
                                                                                    + " world or"
                                                                                    + " reset-count"
                                                                                    + " changes");
                                                                        for (String action :
                                                                                new String[] {
                                                                                    "skip", "unskip"
                                                                                }) {
                                                                            plugin.onCommand(
                                                                                    Bukkit
                                                                                            .getConsoleSender(),
                                                                                    plugin
                                                                                            .getCommand(
                                                                                                    "endregen"),
                                                                                    "endregen",
                                                                                    new String[] {
                                                                                        action, id
                                                                                    });
                                                                            test.check(
                                                                                    (boolean)
                                                                                                    field(
                                                                                                            ship,
                                                                                                            "skipped")
                                                                                            == action
                                                                                                    .equals(
                                                                                                            "skip"),
                                                                                    "command "
                                                                                            + action);
                                                                        }
                                                                        plugin.onCommand(
                                                                                Bukkit
                                                                                        .getConsoleSender(),
                                                                                plugin.getCommand(
                                                                                        "endregen"),
                                                                                "endregen",
                                                                                new String[] {
                                                                                    "solutions"
                                                                                });
                                                                        var server =
                                                                                ((org.bukkit
                                                                                                        .craftbukkit
                                                                                                        .CraftServer)
                                                                                                Bukkit
                                                                                                        .getServer())
                                                                                        .getServer();
                                                                        var nativeWorld =
                                                                                ((org.bukkit
                                                                                                        .craftbukkit
                                                                                                        .CraftWorld)
                                                                                                world)
                                                                                        .getHandle();
                                                                        var profile =
                                                                                new com.mojang
                                                                                        .authlib
                                                                                        .GameProfile(
                                                                                        UUID
                                                                                                .randomUUID(),
                                                                                        "SafetyTest");
                                                                        var player =
                                                                                new net.minecraft
                                                                                        .server
                                                                                        .level
                                                                                        .ServerPlayer(
                                                                                        server,
                                                                                        nativeWorld,
                                                                                        profile,
                                                                                        net
                                                                                                .minecraft
                                                                                                .server
                                                                                                .level
                                                                                                .ClientInformation
                                                                                                .createDefault());
                                                                        player.connection =
                                                                                new net.minecraft
                                                                                        .server
                                                                                        .network
                                                                                        .ServerGamePacketListenerImpl(
                                                                                        server,
                                                                                        new net
                                                                                                .minecraft
                                                                                                .network
                                                                                                .Connection(
                                                                                                net
                                                                                                        .minecraft
                                                                                                        .network
                                                                                                        .protocol
                                                                                                        .PacketFlow
                                                                                                        .SERVERBOUND),
                                                                                        player,
                                                                                        net
                                                                                                .minecraft
                                                                                                .server
                                                                                                .network
                                                                                                .CommonListenerCookie
                                                                                                .createInitial(
                                                                                                        profile,
                                                                                                        false));
                                                                        player.setPos(
                                                                                262, 106, 264);
                                                                        nativeWorld.addNewPlayer(
                                                                                player);
                                                                        test.check(
                                                                                "players"
                                                                                        .equals(
                                                                                                call(
                                                                                                        plugin,
                                                                                                        "blocked",
                                                                                                        ship,
                                                                                                        false)),
                                                                                "nearby player"
                                                                                        + " blocks"
                                                                                        + " reset");
                                                                        player.discard();
                                                                        Bukkit.getScheduler()
                                                                                .runTaskLater(
                                                                                        test,
                                                                                        () -> {
                                                                                            try {
                                                                                                test
                                                                                                        .check(
                                                                                                                java
                                                                                                                        .nio
                                                                                                                        .file
                                                                                                                        .Files
                                                                                                                        .exists(
                                                                                                                                plugin.getDataFolder()
                                                                                                                                        .toPath()
                                                                                                                                        .resolve(
                                                                                                                                                "Docs/endregen-solutions.md")),
                                                                                                                "solutions"
                                                                                                                    + " command"
                                                                                                                    + " exports"
                                                                                                                    + " private"
                                                                                                                    + " plugin"
                                                                                                                    + " reference");
                                                                                            } catch (
                                                                                                    Throwable
                                                                                                            e) {
                                                                                                fail(
                                                                                                        e);
                                                                                                return;
                                                                                            }
                                                                                            Bukkit
                                                                                                    .shutdown();
                                                                                        },
                                                                                        10);
                                                                    } catch (Throwable e) {
                                                                        fail(e);
                                                                    }
                                                                },
                                                                2));
                            } catch (Throwable e) {
                                task.cancel();
                                fail(e);
                            }
                        },
                        10,
                        10);
    }

    @SuppressWarnings("unchecked")
    void discovery(int attempt) throws Exception {
        if (attempt >= 8)
            throw new AssertionError("No ship found in generated fixed-seed End cities");
        var found =
                world.locateNearestStructure(
                        new Location(world, 2000 + attempt * 1024, 90, 2000),
                        org.bukkit.generator.structure.Structure.END_CITY,
                        32,
                        false);
        test.check(found != null, "fixed-seed End city located");
        Location at = found.getLocation();
        Chunk chunk = world.getChunkAt(at);
        chunk.addPluginChunkTicket(test);
        var save =
                (java.util.concurrent.Callable<Void>)
                        call(field(plugin, "durability"), "queue", world, List.of(chunk));
        CompletableFuture.runAsync(
                        () -> {
                            try {
                                save.call();
                            } catch (Exception e) {
                                throw new CompletionException(e);
                            }
                        })
                .whenComplete(
                        (v, error) ->
                                Bukkit.getScheduler()
                                        .runTask(
                                                test,
                                                () -> {
                                                    try {
                                                        if (error != null)
                                                            throw new RuntimeException(error);
                                                        int count =
                                                                ((Map<?, ?>) field(plugin, "ships"))
                                                                        .size();
                                                        call(
                                                                plugin,
                                                                "scan",
                                                                Bukkit.getConsoleSender());
                                                        Bukkit.getScheduler()
                                                                .runTaskTimer(
                                                                        test,
                                                                        task -> {
                                                                            try {
                                                                                if ((boolean)
                                                                                        field(
                                                                                                plugin,
                                                                                                "scanning"))
                                                                                    return;
                                                                                task.cancel();
                                                                                int now =
                                                                                        ((Map<?, ?>)
                                                                                                        field(
                                                                                                                plugin,
                                                                                                                "ships"))
                                                                                                .size();
                                                                                if (now > count) {
                                                                                    test.check(
                                                                                            true,
                                                                                            "region"
                                                                                                + " discovery"
                                                                                                + " found"
                                                                                                + " an actual"
                                                                                                + " generated"
                                                                                                + " ship");
                                                                                    var values =
                                                                                            ((Map<
                                                                                                                    String,
                                                                                                                    Object>)
                                                                                                            field(
                                                                                                                    plugin,
                                                                                                                    "ships"))
                                                                                                    .values();
                                                                                    ship =
                                                                                            values
                                                                                                    .stream()
                                                                                                    .filter(
                                                                                                            s -> {
                                                                                                                try {
                                                                                                                    return (int)
                                                                                                                                    field(
                                                                                                                                            s,
                                                                                                                                            "x")
                                                                                                                            > 1000;
                                                                                                                } catch (
                                                                                                                        Exception
                                                                                                                                e) {
                                                                                                                    throw new RuntimeException(
                                                                                                                            e);
                                                                                                                }
                                                                                                            })
                                                                                                    .findFirst()
                                                                                                    .orElseThrow();
                                                                                    var bounds =
                                                                                            ((org
                                                                                                                    .bukkit
                                                                                                                    .util
                                                                                                                    .BoundingBox)
                                                                                                            call(
                                                                                                                    template,
                                                                                                                    "box",
                                                                                                                    ship))
                                                                                                    .expand(
                                                                                                            1);
                                                                                    for (int x =
                                                                                                    ((int)
                                                                                                                    bounds
                                                                                                                            .getMinX())
                                                                                                            >> 4;
                                                                                            x
                                                                                                    <= ((int)
                                                                                                                    bounds
                                                                                                                            .getMaxX())
                                                                                                            >> 4;
                                                                                            x++)
                                                                                        for (int z =
                                                                                                        ((int)
                                                                                                                        bounds
                                                                                                                                .getMinZ())
                                                                                                                >> 4;
                                                                                                z
                                                                                                        <= ((int)
                                                                                                                        bounds
                                                                                                                                .getMaxZ())
                                                                                                                >> 4;
                                                                                                z++)
                                                                                            world.getChunkAt(
                                                                                                            x,
                                                                                                            z)
                                                                                                    .addPluginChunkTicket(
                                                                                                            test);
                                                                                    var reset =
                                                                                            (CompletableFuture<
                                                                                                            Boolean>)
                                                                                                    call(
                                                                                                            plugin,
                                                                                                            "execute",
                                                                                                            ship,
                                                                                                            true,
                                                                                                            false,
                                                                                                            Bukkit
                                                                                                                    .getConsoleSender(),
                                                                                                            false);
                                                                                    reset
                                                                                            .whenComplete(
                                                                                                    (ok,
                                                                                                            err) ->
                                                                                                            Bukkit
                                                                                                                    .getScheduler()
                                                                                                                    .runTask(
                                                                                                                            test,
                                                                                                                            () -> {
                                                                                                                                try {
                                                                                                                                    if (err
                                                                                                                                            != null)
                                                                                                                                        throw new RuntimeException(
                                                                                                                                                err);
                                                                                                                                    test
                                                                                                                                            .check(
                                                                                                                                                    Boolean
                                                                                                                                                            .TRUE
                                                                                                                                                            .equals(
                                                                                                                                                                    ok),
                                                                                                                                                    "actual"
                                                                                                                                                        + " generated"
                                                                                                                                                        + " ship"
                                                                                                                                                        + " reset"
                                                                                                                                                        + " using"
                                                                                                                                                        + " discovered"
                                                                                                                                                        + " origin"
                                                                                                                                                        + " and rotation");
                                                                                                                                    test
                                                                                                                                            .check(
                                                                                                                                                    "OK"
                                                                                                                                                            .equals(
                                                                                                                                                                    call(
                                                                                                                                                                            plugin,
                                                                                                                                                                            "verify",
                                                                                                                                                                            ship)),
                                                                                                                                                    "natural"
                                                                                                                                                        + " ship"
                                                                                                                                                        + " verification"
                                                                                                                                                        + " passes");
                                                                                                                                    Bukkit
                                                                                                                                            .shutdown();
                                                                                                                                } catch (
                                                                                                                                        Throwable
                                                                                                                                                e) {
                                                                                                                                    fail(
                                                                                                                                            e);
                                                                                                                                }
                                                                                                                            }));
                                                                                } else
                                                                                    discovery(
                                                                                            attempt
                                                                                                    + 1);
                                                                            } catch (Throwable e) {
                                                                                task.cancel();
                                                                                fail(e);
                                                                            }
                                                                        },
                                                                        10,
                                                                        10);
                                                    } catch (Throwable e) {
                                                        fail(e);
                                                    }
                                                }));
    }

    @SuppressWarnings("unchecked")
    void next() throws Exception {
        if (mode.equals("discord") && step >= 2) {
            var stub = Bukkit.getPluginManager().getPlugin("DiscordSRV");
            var sends =
                    (java.util.concurrent.atomic.AtomicInteger)
                            stub.getClass().getField("sends").get(null);
            test.check(sends.get() >= 2, "Discord API success and failure paths both invoked");
            test.check(
                    "READY".equals(field(ship, "state")),
                    "Discord failure never rolls back verified reset");
            Bukkit.shutdown();
            return;
        }
        if (step >= 11) {
            test.check(
                    call(plugin, "blocked", ship, false) == null,
                    "original brewing stand is not mistaken for player storage");
            var bounds = (org.bukkit.util.BoundingBox) call(template, "box", ship);
            var storage =
                    world.getBlockAt((int) bounds.getMinX() + 1, 110, (int) bounds.getMinZ() + 1);
            storage.setType(Material.BARREL, false);
            test.check(
                    "player-containers".equals(call(plugin, "blocked", ship, false)),
                    "player barrel blocks reset");
            storage.setType(Material.AIR, false);
            test.getLogger().info("PASS EndRegen seven reset scenarios and four rotations");
            Bukkit.shutdown();
            return;
        }
        // Mutate independently before each reset: all original positions come from runtime markers.
        var markers = (List<Object>) field(template, "markers");
        for (Object marker : markers) {
            String type = (String) call(marker, "type");
            Object pos = call(ship, "at", call(marker, "position"));
            int x = (int) call(pos, "x"), y = (int) call(pos, "y"), z = (int) call(pos, "z");
            if (type.startsWith("Elytra")) {
                var entities =
                        world.getNearbyEntities(
                                new Location(world, x + .5, y + .5, z + .5), 2, 2, 2);
                if (step == 1)
                    entities.stream()
                            .filter(ItemFrame.class::isInstance)
                            .map(ItemFrame.class::cast)
                            .forEach(
                                    f ->
                                            f.setItem(
                                                    new org.bukkit.inventory.ItemStack(
                                                            Material.AIR)));
                if (step == 2)
                    entities.stream().filter(ItemFrame.class::isInstance).forEach(Entity::remove);
                if (step == 3) world.getBlockAt(x, y, z - 1).setType(Material.AIR, false);
                if (step == 4) world.getBlockAt(x, y, z).setType(Material.STONE, false);
            }
            if (type.startsWith("Chest") && step == 5)
                world.getBlockAt(x, y - 1, z).setType(Material.AIR, false);
        }
        if (step == 6) world.getBlockAt(256, 101, 256).setType(Material.DIAMOND_BLOCK, false);
        int scenario = step++;
        if (mode.equals("discord"))
            Bukkit.getPluginManager()
                    .getPlugin("DiscordSRV")
                    .getClass()
                    .getField("fail")
                    .set(null, scenario == 1);
        if (scenario >= 7) {
            String[] rotations = {"NONE", "CLOCKWISE_90", "CLOCKWISE_180", "COUNTERCLOCKWISE_90"};
            var ctor =
                    ship.getClass()
                            .getDeclaredConstructor(
                                    String.class, int.class, int.class, int.class, String.class);
            ctor.setAccessible(true);
            ship =
                    ctor.newInstance(
                            world.getName(),
                            512 + (scenario - 7) * 64,
                            100,
                            512,
                            rotations[scenario - 7]);
            ((Map<String, Object>) field(plugin, "ships")).put((String) field(ship, "id"), ship);
            var box = ((org.bukkit.util.BoundingBox) call(template, "box", ship)).expand(1);
            for (int x = ((int) box.getMinX()) >> 4; x <= ((int) box.getMaxX()) >> 4; x++)
                for (int z = ((int) box.getMinZ()) >> 4; z <= ((int) box.getMaxZ()) >> 4; z++)
                    world.getChunkAt(x, z).addPluginChunkTicket(test);
        }
        var future =
                (CompletableFuture<Boolean>)
                        call(
                                plugin,
                                "execute",
                                ship,
                                true,
                                false,
                                Bukkit.getConsoleSender(),
                                false);
        future.whenComplete(
                (ok, error) ->
                        Bukkit.getScheduler()
                                .runTaskLater(
                                        test,
                                        () -> {
                                            try {
                                                if (error != null)
                                                    throw new RuntimeException(error);
                                                test.check(
                                                        Boolean.TRUE.equals(ok),
                                                        "EndRegen reset scenario " + scenario);
                                                test.check(
                                                        "OK".equals(call(plugin, "verify", ship)),
                                                        "full verification scenario " + scenario);
                                                test.check(
                                                        ((Set<?>) field(plugin, "tickets"))
                                                                .isEmpty(),
                                                        "chunk tickets released");
                                                next();
                                            } catch (Throwable e) {
                                                fail(e);
                                            }
                                        },
                                        2));
    }

    void fail(Throwable e) {
        test.getLogger().log(java.util.logging.Level.SEVERE, "FAIL", e);
        Bukkit.shutdown();
    }
}
