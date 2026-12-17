package com.finalstation.endregen;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;
import org.bukkit.loot.Lootable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.structure.Structure;
import org.bukkit.util.*;
import org.bukkit.util.Vector;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.Comparator;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.logging.*;

public final class EndRegen extends JavaPlugin implements Listener, TabCompleter {
    private final ExecutorService disk =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "EndRegen-storage"));
    private final Map<String, Ship> ships = new LinkedHashMap<>();
    private final Set<Chunk> tickets = new HashSet<>();
    private Store store;
    private Store.State state;
    private volatile Settings settings;
    private volatile long next;
    private ShipTemplate template;
    private NativeDurability durability;
    private Messages messages;
    private World world;
    private boolean ready, busy, scanning, warnedWorld;
    private boolean scanQueued;
    private long loadGeneration;
    private BoundingBox active;
    private int silentEdits;
    private Logger audit;
    private FileHandler auditFile;
    private volatile List<String> backupNames = List.of();
    private Store.Journal pendingRecovery;
    private long startupAt;
    private final NamespacedKey shipKey = new NamespacedKey("endregen", "ship_id");

    @Override
    public void onEnable() {
        startupAt = System.currentTimeMillis();
        store = new Store(getDataFolder().toPath());
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("endregen")).setTabCompleter(this);
        io(() -> {
                    Files.createDirectories(store.folder);
                    audit = Logger.getLogger("EndRegen.audit." + System.identityHashCode(this));
                    audit.setUseParentHandlers(false);
                    auditFile =
                            new FileHandler(
                                    store.folder.resolve("endregen.%g.log").toString(),
                                    5 * 1024 * 1024,
                                    5,
                                    true);
                    auditFile.setFormatter(new SimpleFormatter());
                    audit.addHandler(auditFile);
                    saveDefaultConfig();
                    if (!Files.exists(store.folder.resolve("messages.yml")))
                        saveResource("messages.yml", false);
                    settings = readSettings();
                    messages = Messages.load(store.folder.resolve("messages.yml"));
                    if (messages.isExample())
                        getLogger()
                                .warning(
                                        "messages.yml is the public example catalog; announcements"
                                                + " stay off until it is replaced with the private one.");
                    var registry =
                            store.read("ships.json", Store.Registry.class, new Store.Registry());
                    Store.State loadedState =
                            store.read("state.json", Store.State.class, new Store.State());
                    Store.Journal journal = store.read("resetting.json", Store.Journal.class, null);
                    byte[] raw;
                    try (var in =
                            Bukkit.getServer()
                                    .getClass()
                                    .getClassLoader()
                                    .getResourceAsStream(
                                            "data/minecraft/structure/end_city/ship.nbt")) {
                        if (in == null)
                            throw new IOException(
                                    "Installed Paper JAR has no vanilla ship template");
                        raw = in.readAllBytes();
                    }
                    var parsed = Nbt.read(raw, true);
                    return new Object[] {registry, loadedState, journal, parsed};
                })
                .thenCompose(
                        data ->
                                main(
                                        () -> {
                                            Store.Registry registry = (Store.Registry) data[0];
                                            for (Ship ship : registry.ships) {
                                                if (ship.id == null
                                                        || ship.world == null
                                                        || ship.rotation == null
                                                        || ship.state == null)
                                                    throw new IOException(
                                                            "Invalid registry record; retained"
                                                                    + " files for review");
                                                Ship.transform(
                                                        new Ship.Pos(0, 0, 0),
                                                        ship.rotation,
                                                        ship.mirror);
                                                ships.put(ship.id, ship);
                                            }
                                            state = (Store.State) data[1];
                                            template = new ShipTemplate(Nbt.compound(data[3]));
                                            ships.values().forEach(template::describe);
                                            durability = new NativeDurability();
                                            for (var marker : template.markers)
                                                log(
                                                        "Template marker "
                                                                + marker.type()
                                                                + " at "
                                                                + marker.position());
                                            pendingRecovery = (Store.Journal) data[2];
                                            next = state.nextResetAtEpochMillis;
                                            if (next == 0)
                                                next =
                                                        Schedule.next(
                                                                System.currentTimeMillis(),
                                                                settings.minHours(),
                                                                settings.maxHours(),
                                                                ThreadLocalRandom.current());
                                            else
                                                next =
                                                        Schedule.startupDeadline(
                                                                startupAt,
                                                                next,
                                                                settings.catchUp());
                                            state.nextResetAtEpochMillis = next;
                                            persist();
                                            Bukkit.getScheduler()
                                                    .runTaskTimerAsynchronously(
                                                            this,
                                                            () -> {
                                                                if (System.currentTimeMillis()
                                                                        >= next)
                                                                    main(
                                                                            () -> {
                                                                                automatic();
                                                                                return null;
                                                                            });
                                                            },
                                                            600,
                                                            600);
                                            activateWorld();
                                            return null;
                                        }))
                .exceptionally(
                        error -> {
                            failure("Initialization failed; no world edits allowed", error);
                            return null;
                        });
    }

    private void activateWorld() {
        world = Bukkit.getWorld(settings.world());
        if (world == null || world.getEnvironment() != World.Environment.THE_END) {
            ready = false;
            warnWorld();
            return;
        }
        ready = true;
        warnedWorld = false;
        if (pendingRecovery != null) {
            Store.Journal journal = pendingRecovery;
            pendingRecovery = null;
            recover(journal);
        } else scan(null);
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        if (!ready
                && settings != null
                && template != null
                && event.getWorld().getName().equals(settings.world())) activateWorld();
    }

    private Settings readSettings() throws Exception {
        Path file = store.folder.resolve("config.yml");
        var config = new YamlConfiguration();
        config.options().parseComments(true);
        boolean parsed = true;
        try {
            config.load(file.toFile());
        } catch (Exception invalid) {
            parsed = false;
            Files.copy(
                    file,
                    file.resolveSibling("config.yml.bak"),
                    StandardCopyOption.REPLACE_EXISTING);
            log("Invalid YAML retained; using defaults: " + invalid.getMessage());
            config = new YamlConfiguration();
        }
        var invalid = new ArrayList<String>();
        boolean migrated = parsed && MessageStyleMigration.upgrade(config, file);
        Settings result = Settings.load(config, invalid::add);
        if (!invalid.isEmpty() && !migrated) {
            Files.copy(
                    file,
                    file.resolveSibling("config.yml.bak"),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        invalid.forEach(this::log);
        return result;
    }

    private void warnWorld() {
        if (!warnedWorld) {
            log("End world unavailable; EndRegen is idle");
            warnedWorld = true;
        }
    }

    private <T> CompletableFuture<T> io(Callable<T> job) {
        return CompletableFuture.supplyAsync(
                () -> {
                    try {
                        return job.call();
                    } catch (Exception e) {
                        throw new CompletionException(e);
                    }
                },
                disk);
    }

    private <T> CompletableFuture<T> main(Callable<T> job) {
        var future = new CompletableFuture<T>();
        Runnable run =
                () -> {
                    try {
                        future.complete(job.call());
                    } catch (Throwable e) {
                        future.completeExceptionally(e);
                    }
                };
        if (Bukkit.isPrimaryThread()) run.run();
        else if (isEnabled()) Bukkit.getScheduler().runTask(this, run);
        else
            future.completeExceptionally(
                    new IllegalStateException("Plugin stopping; journal retained"));
        return future;
    }

    private CompletableFuture<Void> persist() {
        state.nextResetAtEpochMillis = next;
        Store.Registry registry = new Store.Registry();
        registry.ships.addAll(ships.values());
        // Detach mutable server-owned data before it crosses the storage executor boundary.
        byte[] registryBytes =
                (Store.JSON.toJson(registry) + "\n")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] stateBytes =
                (Store.JSON.toJson(state) + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return io(
                () -> {
                    Store.atomic(store.folder.resolve("ships.json"), registryBytes, true);
                    Store.atomic(store.folder.resolve("state.json"), stateBytes, true);
                    return null;
                });
    }

    private void log(String text) {
        getLogger().info(text);
        if (audit != null && !disk.isShutdown()) disk.execute(() -> audit.info(text));
    }

    private void failure(String text, Throwable error) {
        getLogger().log(Level.SEVERE, text, error);
        main(
                () -> {
                    Bukkit.getOnlinePlayers().stream()
                            .filter(p -> p.hasPermission("finalstation.endregen.admin"))
                            .forEach(p -> p.sendMessage(EndText.notice(text, NamedTextColor.RED)));
                    return null;
                });
    }

    private void scan(CommandSender sender) {
        if (scanning || world == null) {
            problem(sender, "Scan already running or world unavailable");
            return;
        }
        scanning = true;
        refreshBackups();
        // 26.3 moved dimensions below dimensions/minecraft/the_end. WorldPath is authoritative.
        Path base = world.getWorldPath();
        String name = world.getName();
        io(() -> {
                    var found = new LinkedHashMap<String, Ship>();
                    for (Path candidate :
                            List.of(
                                    base.resolve("region"),
                                    base.resolve("DIM1/region"),
                                    base.resolve("dimensions/minecraft/the_end/region"))) {
                        for (Ship s : RegionDiscovery.scan(candidate, name)) found.put(s.id, s);
                    }
                    return found;
                })
                .thenCompose(
                        found ->
                                main(
                                        () -> {
                                            found.values().forEach(template::describe);
                                            found.forEach(ships::putIfAbsent);
                                            scanning = false;
                                            persist();
                                            success(
                                                    sender,
                                                    "Scan complete: "
                                                            + found.size()
                                                            + " discovered, "
                                                            + ships.size()
                                                            + " registered");
                                            return null;
                                        }))
                .exceptionally(
                        e -> {
                            if (!isEnabled()) return null;
                            main(
                                    () -> {
                                        scanning = false;
                                        problem(sender, "Scan failed; see console");
                                        return null;
                                    });
                            failure("Discovery failed", e);
                            return null;
                        });
    }

    private void refreshBackups() {
        io(() -> {
                    Path folder = store.folder.resolve("backups");
                    if (!Files.isDirectory(folder)) {
                        backupNames = List.of();
                        return null;
                    }
                    try (var files = Files.list(folder)) {
                        backupNames =
                                files.map(p -> p.getFileName().toString())
                                        .filter(n -> n.matches("[a-zA-Z0-9-]+\\.nbt"))
                                        .sorted()
                                        .toList();
                    }
                    return null;
                })
                .exceptionally(
                        error -> {
                            failure("Cannot refresh backup index", error);
                            return null;
                        });
    }

    @EventHandler
    public void onChunk(ChunkLoadEvent event) {
        if (ready && event.getWorld() == world && event.isNewChunk()) queueScan();
    }

    @EventHandler
    public void onPopulate(ChunkPopulateEvent event) {
        if (ready && event.getWorld() == world) queueScan();
    }

    private void queueScan() {
        if (scanQueued) return;
        scanQueued = true;
        Bukkit.getScheduler()
                .runTaskLater(
                        this,
                        () -> {
                            scanQueued = false;
                            if (!scanning) scan(null);
                        },
                        1200);
    }

    private boolean playerNear(Ship ship) {
        BoundingBox box = template.box(ship).expand(settings.safety());
        return world.getPlayers().stream().anyMatch(p -> box.contains(p.getLocation().toVector()));
    }

    private Block block(Ship.Pos p) {
        return world.getBlockAt(p.x(), p.y(), p.z());
    }

    private Location location(Ship.Pos p) {
        return new Location(world, p.x(), p.y(), p.z());
    }

    private List<Ship.Pos> footprint(Ship ship) {
        var box = template.box(ship);
        var positions = new ArrayList<Ship.Pos>();
        for (int x = (int) box.getMinX(); x < box.getMaxX(); x++)
            for (int y = (int) box.getMinY(); y < box.getMaxY(); y++)
                for (int z = (int) box.getMinZ(); z < box.getMaxZ(); z++)
                    positions.add(new Ship.Pos(x, y, z));
        return positions;
    }

    private Set<Ship.Pos> chestPositions(Ship ship) {
        var result = new HashSet<Ship.Pos>();
        template.markers.stream()
                .filter(m -> m.type().startsWith("Chest"))
                .forEach(m -> result.add(ship.at(m.position().add(new Ship.Pos(0, -1, 0)))));
        return result;
    }

    private String blocked(Ship ship, boolean force) {
        if (!ship.world.equals(world.getName())) return "world-mismatch";
        if (force) return null;
        if (playerNear(ship)) return "players";
        if (!settings.containers()) return null;
        var chests = chestPositions(ship);
        for (Ship.Pos p : footprint(ship)) {
            var block = block(p);
            if ((block.getState() instanceof InventoryHolder
                            || block.getType() == Material.ENDER_CHEST)
                    && !chests.contains(p)
                    && !vanillaInventory(ship, p, block)) return "player-containers";
        }
        for (Entity entity : world.getNearbyEntities(template.box(ship))) {
            if (entity instanceof ItemFrame frame && !frame.getItem().getType().isAir()) {
                boolean vanilla =
                        template.markers.stream()
                                        .filter(m -> m.type().startsWith("Elytra"))
                                        .anyMatch(m -> near(entity, ship.at(m.position()), 1.0))
                                && frame.getItem().getType() == Material.ELYTRA;
                if (!vanilla) return "player-containers";
            }
            if (entity instanceof ArmorStand stand) {
                var equipment = stand.getEquipment();
                if (equipment != null
                        && (Arrays.stream(equipment.getArmorContents())
                                        .anyMatch(i -> i != null && !i.getType().isAir())
                                || !equipment.getItemInMainHand().getType().isAir()
                                || !equipment.getItemInOffHand().getType().isAir()))
                    return "player-containers";
            }
            if (entity instanceof InventoryHolder) return "player-containers";
        }
        return null;
    }

    private boolean vanillaInventory(Ship ship, Ship.Pos pos, Block block) {
        for (var entry : template.inventories.entrySet()) {
            if (!ship.at(entry.getKey()).equals(pos)) continue;
            var expected = template.expected(ship).get(pos);
            if (expected == null
                    || expected.getMaterial() != block.getType()
                    || !(block.getState() instanceof InventoryHolder holder)) return false;
            var contents = holder.getInventory().getContents();
            for (int slot = 0; slot < contents.length; slot++) {
                ItemStack item = contents[slot];
                if (item != null
                        && !item.getType().isAir()
                        && !item.equals(entry.getValue().get(slot))) return false;
            }
            return true;
        }
        return false;
    }

    private boolean near(Entity entity, Ship.Pos p, double margin) {
        return entity.getLocation()
                        .toVector()
                        .distanceSquared(new Vector(p.x() + .5, p.y() + .5, p.z() + .5))
                <= margin * margin;
    }

    private void automatic() {
        if (!ready || !settings.enabled() || busy || System.currentTimeMillis() < next) return;
        if (Bukkit.getTPS()[0] < settings.minTps()) {
            next = System.currentTimeMillis() + 300_000;
            persist();
            return;
        }
        List<Ship> candidates =
                new ArrayList<>(
                        ships.values().stream()
                                .filter(
                                        s ->
                                                Schedule.eligible(
                                                        s,
                                                        System.currentTimeMillis(),
                                                        settings.gap()))
                                .toList());
        attempt(candidates);
    }

    private void attempt(List<Ship> candidates) {
        if (!ready) return;
        if (candidates.isEmpty()) {
            next = System.currentTimeMillis() + 900_000;
            persist();
            return;
        }
        // Loaded looted ships receive the optional preference; unloaded ships start with equal
        // weight.
        Ship chosen =
                Schedule.weighted(
                        candidates,
                        s -> isLootedLoaded(s) ? settings.preferLooted() : 1,
                        ThreadLocalRandom.current());
        candidates.remove(chosen);
        execute(chosen, false, false, null, false)
                .thenCompose(
                        success ->
                                main(
                                        () -> {
                                            if (!success && isEnabled()) attempt(candidates);
                                            return null;
                                        }));
    }

    private boolean isLootedLoaded(Ship ship) {
        for (Ship.Pos pos : chestPositions(ship)) {
            if (!world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) return false;
            if (!(block(pos).getState() instanceof Chest chest)
                    || chest.getLootTable() == null && chest.getBlockInventory().isEmpty())
                return true;
        }
        return template.markers.stream()
                .filter(m -> m.type().startsWith("Elytra"))
                .anyMatch(
                        m ->
                                world.isChunkLoaded(
                                                ship.at(m.position()).x() >> 4,
                                                ship.at(m.position()).z() >> 4)
                                        && world
                                                .getNearbyEntities(
                                                        location(ship.at(m.position())), 1, 1, 1)
                                                .stream()
                                                .noneMatch(
                                                        e ->
                                                                e instanceof ItemFrame f
                                                                        && f.getItem().getType()
                                                                                == Material
                                                                                        .ELYTRA));
    }

    private CompletableFuture<Void> load(Ship ship) {
        var box = template.box(ship).expand(1);
        long generation = ++loadGeneration;
        long deadline = System.currentTimeMillis() + settings.timeout() * 1000L;
        List<CompletableFuture<?>> loads = new ArrayList<>();
        for (int x = ((int) Math.floor(box.getMinX())) >> 4;
                x <= ((int) Math.ceil(box.getMaxX() - 1)) >> 4;
                x++)
            for (int z = ((int) Math.floor(box.getMinZ())) >> 4;
                    z <= ((int) Math.ceil(box.getMaxZ() - 1)) >> 4;
                    z++) {
                int cx = x, cz = z;
                loads.add(
                        world.getChunkAtAsync(cx, cz, false)
                                .thenCompose(
                                        chunk ->
                                                main(
                                                        () -> {
                                                            if (generation != loadGeneration
                                                                    || !busy
                                                                    || System.currentTimeMillis()
                                                                            > deadline)
                                                                throw new IOException(
                                                                        "Chunk load operation"
                                                                                + " expired");
                                                            if (chunk == null
                                                                    || !chunk.isGenerated())
                                                                throw new IOException(
                                                                        "Ship chunk not generated");
                                                            chunk.addPluginChunkTicket(this);
                                                            tickets.add(chunk);
                                                            return null;
                                                        })));
            }
        return CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new))
                .orTimeout(settings.timeout(), TimeUnit.SECONDS);
    }

    private void release() {
        try {
            for (Chunk chunk : tickets) chunk.removePluginChunkTicket(this);
        } finally {
            tickets.clear();
            active = null;
            busy = false;
            loadGeneration++;
        }
    }

    private CompletableFuture<Boolean> execute(
            Ship ship, boolean force, boolean dryrun, CommandSender sender, boolean recovering) {
        if (busy) {
            problem(sender, "Another operation is running");
            return CompletableFuture.completedFuture(false);
        }
        if (ship.skipped && !recovering) {
            problem(sender, "Ship is skipped");
            return CompletableFuture.completedFuture(false);
        }
        if (!dryrun && Bukkit.getTPS()[0] < settings.minTps() && !recovering) {
            problem(sender, "TPS too low; operation postponed");
            return CompletableFuture.completedFuture(false);
        }
        busy = true;
        reply(
                sender,
                (dryrun ? "Checking " : "Restoring ") + "ship " + EndText.shortId(ship) + "...");
        final String[] backup = {null};
        final boolean[] mutated = {false};
        long previousLast = ship.lastResetAt, previousCount = ship.resetCount, previousNext = next;
        return load(ship)
                .thenCompose(
                        v ->
                                main(
                                        () -> {
                                            String reason = blocked(ship, force);
                                            if (reason != null) {
                                                ship.state = "BLOCKED(" + reason + ")";
                                                log(ship.id + " skipped: " + reason);
                                                problem(
                                                        sender,
                                                        "Reset paused: "
                                                                + EndText.reason(reason)
                                                                + ".");
                                                return false;
                                            }
                                            if (dryrun) {
                                                var rows = EndText.panel("Dry run");
                                                rows.add(
                                                        EndText.field(
                                                                "Ship", EndText.shortId(ship)));
                                                rows.add(
                                                        EndText.field(
                                                                "Footprint",
                                                                String.format(
                                                                        Locale.ROOT,
                                                                        "%,d blocks",
                                                                        footprint(ship).size())));
                                                rows.add(
                                                        EndText.field(
                                                                "Markers",
                                                                Integer.toString(
                                                                        template.markers.size())));
                                                rows.add(EndText.field("Safety", "Passed"));
                                                rows.add(
                                                        EndText.field(
                                                                "Result",
                                                                "No world or registry changes"));
                                                show(sender, rows);
                                                return false;
                                            }
                                            active = template.box(ship).expand(1);
                                            return true;
                                        }))
                .thenCompose(
                        proceed -> {
                            if (!proceed) return CompletableFuture.completedFuture(false);
                            return main(() -> snapshot(ship))
                                    .thenCompose(
                                            bytes -> {
                                                backup[0] =
                                                        ship.id
                                                                + "-"
                                                                + System.currentTimeMillis()
                                                                + ".nbt";
                                                return io(
                                                        () -> {
                                                            Store.atomic(
                                                                    store.folder
                                                                            .resolve("backups")
                                                                            .resolve(backup[0]),
                                                                    bytes,
                                                                    false);
                                                            store.write(
                                                                    "resetting.json",
                                                                    new Store.Journal(
                                                                            ship.id,
                                                                            "PREPARED",
                                                                            backup[0],
                                                                            false,
                                                                            previousLast,
                                                                            previousCount,
                                                                            previousNext));
                                                            return null;
                                                        });
                                            })
                                    .thenCompose(
                                            v ->
                                                    main(
                                                            () -> {
                                                                String reason =
                                                                        blocked(ship, force);
                                                                if (reason != null)
                                                                    throw new IOException(
                                                                            "Preconditions changed:"
                                                                                    + " "
                                                                                    + reason);
                                                                mutated[0] = true;
                                                                clearEntities(ship);
                                                                return null;
                                                            }))
                                    .thenCompose(v -> apply(ship))
                                    .thenCompose(v -> main(() -> verify(ship)))
                                    .thenCompose(
                                            result -> {
                                                if (result.equals("OK"))
                                                    return CompletableFuture.completedFuture(
                                                            result);
                                                log("Verification retry: " + result);
                                                return main(() -> {
                                                            clearEntities(ship);
                                                            return null;
                                                        })
                                                        .thenCompose(v -> apply(ship))
                                                        .thenCompose(v -> main(() -> verify(ship)));
                                            })
                                    .thenCompose(
                                            result ->
                                                    main(
                                                            () -> {
                                                                if (!result.equals("OK"))
                                                                    throw new IOException(
                                                                            "Verification failed"
                                                                                    + " twice: "
                                                                                    + result);
                                                                ship.lastResetAt =
                                                                        System.currentTimeMillis();
                                                                ship.resetCount++;
                                                                ship.state = "READY";
                                                                ship.verification = "OK";
                                                                next =
                                                                        Schedule.next(
                                                                                System
                                                                                        .currentTimeMillis(),
                                                                                settings.minHours(),
                                                                                settings.maxHours(),
                                                                                ThreadLocalRandom
                                                                                        .current());
                                                                return null;
                                                            }))
                                    .thenCompose(v -> durable(ship))
                                    .thenCompose(v -> persist())
                                    .thenCompose(
                                            v ->
                                                    io(
                                                            () -> {
                                                                store.deleteJournal();
                                                                prune(ship.id);
                                                                return null;
                                                            }))
                                    .thenCompose(
                                            v ->
                                                    announce()
                                                            .exceptionally(
                                                                    error -> {
                                                                        failure(
                                                                                "Verified reset"
                                                                                    + " completed"
                                                                                    + " but announcement"
                                                                                    + " failed",
                                                                                error);
                                                                        return null;
                                                                    }))
                                    .thenCompose(
                                            v ->
                                                    main(
                                                            () -> {
                                                                success(
                                                                        sender,
                                                                        "Ship "
                                                                                + EndText.shortId(
                                                                                        ship)
                                                                                + " restored and"
                                                                                + " verified."
                                                                                + " Backup saved.");
                                                                return true;
                                                            }));
                        })
                .handle(
                        (success, error) -> {
                            if (error == null) return CompletableFuture.completedFuture(success);
                            failure("Reset failed for " + ship.id, error);
                            if (mutated[0] && backup[0] != null && isEnabled())
                                return restoreFile(ship, backup[0])
                                        .thenCompose(
                                                v ->
                                                        main(
                                                                () -> {
                                                                    ship.lastResetAt = previousLast;
                                                                    ship.resetCount = previousCount;
                                                                    next = previousNext;
                                                                    ship.state = "FAILED";
                                                                    ship.verification =
                                                                            String.valueOf(
                                                                                    error
                                                                                            .getMessage());
                                                                    return null;
                                                                }))
                                        .thenCompose(v -> durable(ship))
                                        .thenCompose(v -> persist())
                                        .thenCompose(
                                                v ->
                                                        io(
                                                                () -> {
                                                                    store.deleteJournal();
                                                                    return false;
                                                                }));
                            return CompletableFuture.completedFuture(false);
                        })
                .thenCompose(Function.identity())
                .whenComplete(
                        (success, error) -> {
                            main(
                                    () -> {
                                        release();
                                        return null;
                                    });
                            if (error != null) {
                                ready = false;
                                failure("Recovery required; journal retained", error);
                            }
                        });
    }

    private byte[] snapshot(Ship ship) throws IOException {
        var box = template.box(ship);
        Structure structure = Bukkit.getStructureManager().createStructure();
        structure.fill(
                new Location(world, box.getMinX(), box.getMinY(), box.getMinZ()),
                new BlockVector(box.getWidthX(), box.getHeight(), box.getWidthZ()),
                true);
        var out = new ByteArrayOutputStream();
        Bukkit.getStructureManager().saveStructure(out, structure);
        var root = Nbt.read(out.toByteArray(), true);
        List<Object> removed =
                world.getNearbyEntities(template.box(ship)).stream()
                        .filter(e -> removedByReset(ship, e))
                        .map(e -> (Object) e.getUniqueId().toString())
                        .toList();
        root.put("endregen_removed_entities", new Nbt.Sequence(8, removed));
        return Nbt.write(root);
    }

    private CompletableFuture<Void> durable(Ship ship) {
        return main(() -> {
                    byte[] bytes = snapshot(ship);
                    Callable<Void> flush = durability.queue(world, tickets);
                    var box = template.box(ship);
                    var defaults = new HashMap<String, String>();
                    for (Object entry : Nbt.list(Nbt.read(bytes, true).get("palette"))) {
                        String id = RegionPersistence.state(entry).split("\\{", 2)[0];
                        defaults.computeIfAbsent(
                                id, key -> Bukkit.createBlockData(key).getAsString());
                    }
                    return new Object[] {
                        bytes,
                        flush,
                        world.getWorldPath(),
                        new Ship.Pos((int) box.getMinX(), (int) box.getMinY(), (int) box.getMinZ()),
                        defaults
                    };
                })
                .thenCompose(
                        data ->
                                io(
                                        () -> {
                                            @SuppressWarnings("unchecked")
                                            Callable<Void> flush = (Callable<Void>) data[1];
                                            @SuppressWarnings("unchecked")
                                            Map<String, String> defaults =
                                                    (Map<String, String>) data[4];
                                            IOException last = null;
                                            for (int attempt = 0; attempt < 3; attempt++) {
                                                try {
                                                    flush.call();
                                                    new RegionPersistence(defaults)
                                                            .verify(
                                                                    (Path) data[2],
                                                                    (Ship.Pos) data[3],
                                                                    (byte[]) data[0]);
                                                    return null;
                                                } catch (IOException error) {
                                                    last = error;
                                                }
                                            }
                                            throw last;
                                        }));
    }

    private boolean removedByReset(Ship ship, Entity e) {
        return e instanceof ItemFrame
                || settings.looseElytra()
                        && e instanceof Item item
                        && item.getItemStack().getType() == Material.ELYTRA
                || e instanceof Shulker
                        && (ship.id.equals(
                                        e.getPersistentDataContainer()
                                                .get(shipKey, PersistentDataType.STRING))
                                || template.markers.stream()
                                        .filter(m -> m.type().startsWith("Sentry"))
                                        .anyMatch(m -> near(e, ship.at(m.position()), 1)));
    }

    private void clearEntities(Ship ship) {
        for (Entity e : world.getNearbyEntities(template.box(ship))) {
            if (removedByReset(ship, e)) editWithoutDrops(e::remove);
        }
    }

    private void editWithoutDrops(Runnable edit) {
        silentEdits++;
        try {
            edit.run();
        } finally {
            silentEdits--;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void suppressResetDrops(ItemSpawnEvent event) {
        if (silentEdits > 0 && locked(event.getLocation())) event.setCancelled(true);
    }

    private CompletableFuture<Void> batch(int count, IntConsumer action) {
        var future = new CompletableFuture<Void>();
        int[] cursor = {0};
        Bukkit.getScheduler()
                .runTaskTimer(
                        this,
                        task -> {
                            try {
                                int end = Math.min(count, cursor[0] + 512);
                                while (cursor[0] < end) {
                                    int index = cursor[0]++;
                                    editWithoutDrops(() -> action.accept(index));
                                }
                                if (cursor[0] >= count) {
                                    task.cancel();
                                    future.complete(null);
                                }
                            } catch (Throwable error) {
                                task.cancel();
                                future.completeExceptionally(error);
                            }
                        },
                        1,
                        1);
        return future;
    }

    private CompletableFuture<Void> apply(Ship ship) {
        return main(() -> footprint(ship))
                .thenCompose(
                        positions ->
                                batch(
                                        positions.size(),
                                        i -> block(positions.get(i)).setType(Material.AIR, false)))
                .thenCompose(
                        v ->
                                placeBatches(
                                        template.batches,
                                        new Location(world, ship.x, ship.y, ship.z),
                                        StructureRotation.valueOf(ship.rotation),
                                        Mirror.valueOf(ship.mirror),
                                        false))
                .thenCompose(
                        v ->
                                main(
                                        () -> {
                                            editWithoutDrops(() -> markers(ship));
                                            return null;
                                        }));
    }

    private CompletableFuture<Void> placeBatches(
            List<Structure> parts,
            Location at,
            StructureRotation rotation,
            Mirror mirror,
            boolean entities) {
        var future = new CompletableFuture<Void>();
        int[] index = {0};
        Bukkit.getScheduler()
                .runTaskTimer(
                        this,
                        task -> {
                            try {
                                if (index[0] < parts.size()) {
                                    Structure part = parts.get(index[0]++);
                                    Runnable place =
                                            () ->
                                                    part.place(
                                                            at,
                                                            entities,
                                                            rotation,
                                                            mirror,
                                                            0,
                                                            1,
                                                            new Random());
                                    // Entity-only backup batches may intentionally restore a saved
                                    // loose item. Block replacement must never create fresh drops.
                                    if (entities && part.getEntityCount() > 0) place.run();
                                    else editWithoutDrops(place);
                                }
                                if (index[0] == parts.size()) {
                                    task.cancel();
                                    future.complete(null);
                                }
                            } catch (Throwable e) {
                                task.cancel();
                                future.completeExceptionally(e);
                            }
                        },
                        1,
                        1);
        return future;
    }

    private void markers(Ship ship) {
        var expected = template.expected(ship);
        for (var marker : template.markers) {
            Ship.Pos p = ship.at(marker.position());
            block(p).setType(Material.AIR, false);
            if (marker.type().startsWith("Chest")) {
                Ship.Pos below = p.add(new Ship.Pos(0, -1, 0));
                BlockData data = expected.get(below);
                if (data == null || data.getMaterial() != Material.CHEST)
                    throw new IllegalStateException("No template chest below marker");
                block(below).setBlockData(data, false);
                Chest chest = (Chest) block(below).getState();
                chest.getBlockInventory().clear();
                chest.setLootTable(
                        Bukkit.getLootTable(NamespacedKey.minecraft("chests/end_city_treasure")));
                chest.setSeed(ThreadLocalRandom.current().nextLong());
                chest.update(true, false);
            } else if (marker.type().startsWith("Elytra")) {
                BlockFace facing = template.frameFacing(ship);
                var support =
                        p.add(
                                new Ship.Pos(
                                        -facing.getModX(), -facing.getModY(), -facing.getModZ()));
                if (!block(support).getType().isSolid()) {
                    BlockData wall = expected.get(support);
                    if (wall == null || !wall.getMaterial().isSolid())
                        throw new IllegalStateException("Missing vanilla supporting wall");
                    block(support).setBlockData(wall, false);
                }
                world.spawn(
                        location(p).add(.5, .5, .5),
                        ItemFrame.class,
                        frame -> {
                            frame.setFacingDirection(facing, true);
                            frame.setItem(new ItemStack(Material.ELYTRA), false);
                            frame.setFixed(false);
                            frame.setVisible(true);
                            frame.getPersistentDataContainer()
                                    .set(shipKey, PersistentDataType.STRING, ship.id);
                        });
            } else if (marker.type().startsWith("Sentry")) {
                world.spawn(
                        location(p).add(.5, 0, .5),
                        Shulker.class,
                        shulker ->
                                shulker.getPersistentDataContainer()
                                        .set(shipKey, PersistentDataType.STRING, ship.id));
            }
        }
    }

    private String verify(Ship ship) {
        var expected = template.expected(ship);
        for (Ship.Pos pos : footprint(ship)) {
            var data = expected.getOrDefault(pos, Bukkit.createBlockData(Material.AIR));
            if (!block(pos).getBlockData().equals(data))
                return ship.verification =
                        "Block mismatch at "
                                + pos
                                + ": "
                                + block(pos).getBlockData()
                                + " expected "
                                + data;
        }
        for (Ship.Pos p : chestPositions(ship)) {
            if (!(block(p).getState() instanceof Lootable chest)
                    || chest.getLootTable() == null
                    || !chest.getLootTable()
                            .getKey()
                            .equals(NamespacedKey.minecraft("chests/end_city_treasure")))
                return ship.verification = "Chest loot table mismatch at " + p;
        }
        List<ItemFrame> frames =
                world.getNearbyEntities(template.box(ship)).stream()
                        .filter(ItemFrame.class::isInstance)
                        .map(ItemFrame.class::cast)
                        .toList();
        long required =
                template.markers.stream().filter(m -> m.type().startsWith("Elytra")).count();
        if (frames.size() != required)
            return ship.verification = "Unexpected frame count: " + frames.size();
        for (var marker : template.markers)
            if (marker.type().startsWith("Elytra")) {
                long count =
                        frames.stream()
                                .filter(
                                        f ->
                                                near(f, ship.at(marker.position()), 1)
                                                        && f.getFacing()
                                                                == template.frameFacing(ship)
                                                        && f.getItem().getType() == Material.ELYTRA
                                                        && f.getItem().getAmount() == 1
                                                        && !f.isFixed()
                                                        && f.isVisible())
                                .count();
                if (count != 1) return ship.verification = "Frame mismatch at " + marker.position();
            }
        return ship.verification = "OK";
    }

    private CompletableFuture<Void> restoreFile(Ship ship, String name) {
        return io(() -> {
                    Path path = backupPath(ship, name);
                    return Nbt.read(Files.readAllBytes(path), true);
                })
                .thenCompose(
                        root ->
                                main(
                                        () -> {
                                            List<Structure> parts = new ArrayList<>();
                                            var raw = Nbt.list(root.get("blocks"));
                                            for (int i = 0; i < raw.size(); i += 512) {
                                                var part = new LinkedHashMap<>(root);
                                                part.put(
                                                        "blocks",
                                                        new Nbt.Sequence(
                                                                10,
                                                                new ArrayList<>(
                                                                        raw.subList(
                                                                                i,
                                                                                Math.min(
                                                                                        i + 512,
                                                                                        raw
                                                                                                .size())))));
                                                part.put(
                                                        "entities",
                                                        new Nbt.Sequence(10, List.of()));
                                                parts.add(
                                                        Bukkit.getStructureManager()
                                                                .loadStructure(
                                                                        new ByteArrayInputStream(
                                                                                Nbt.write(part))));
                                            }
                                            // Only respawn entities the reset removes; replaying
                                            // all snapshot entities would duplicate items/mobs.
                                            var removed = new ArrayList<Object>();
                                            var targeted =
                                                    Nbt.list(root.get("endregen_removed_entities"));
                                            for (Object entry : Nbt.list(root.get("entities"))) {
                                                var nbt =
                                                        Nbt.compound(
                                                                Nbt.compound(entry).get("nbt"));
                                                String id = String.valueOf(nbt.get("id"));
                                                Object rawUuid = nbt.get("UUID");
                                                String uuid =
                                                        rawUuid instanceof int[] a && a.length == 4
                                                                ? new UUID(
                                                                                ((long) a[0] << 32)
                                                                                        | (a[1]
                                                                                                & 0xffffffffL),
                                                                                ((long) a[2] << 32)
                                                                                        | (a[3]
                                                                                                & 0xffffffffL))
                                                                        .toString()
                                                                : "";
                                                if (targeted.contains(uuid)
                                                        || targeted.isEmpty()
                                                                && (id.equals(
                                                                                "minecraft:item_frame")
                                                                        || id.equals(
                                                                                "minecraft:glow_item_frame")))
                                                    removed.add(entry);
                                            }
                                            var entities = new LinkedHashMap<>(root);
                                            entities.put("blocks", new Nbt.Sequence(10, List.of()));
                                            entities.put("entities", new Nbt.Sequence(10, removed));
                                            parts.add(
                                                    Bukkit.getStructureManager()
                                                            .loadStructure(
                                                                    new ByteArrayInputStream(
                                                                            Nbt.write(entities))));
                                            clearEntities(ship);
                                            var box = template.box(ship);
                                            return new Object[] {
                                                parts,
                                                new Location(
                                                        world,
                                                        box.getMinX(),
                                                        box.getMinY(),
                                                        box.getMinZ())
                                            };
                                        }))
                .thenCompose(
                        data -> {
                            @SuppressWarnings("unchecked")
                            List<Structure> parts = (List<Structure>) data[0];
                            return placeBatches(
                                    parts,
                                    (Location) data[1],
                                    StructureRotation.NONE,
                                    Mirror.NONE,
                                    true);
                        });
    }

    private Path backupPath(Ship ship, String name) throws IOException {
        if (!name.startsWith(ship.id + "-") || !name.matches("[a-zA-Z0-9-]+\\.nbt"))
            throw new IOException("Invalid backup name");
        Path folder = store.folder.resolve("backups").toAbsolutePath().normalize();
        Path path = folder.resolve(name).normalize();
        if (!path.getParent().equals(folder)) throw new IOException("Backup outside plugin folder");
        return path;
    }

    private void prune(String id) throws IOException {
        Path folder = store.folder.resolve("backups");
        try (var files = Files.list(folder)) {
            var backups =
                    files.filter(p -> p.getFileName().toString().startsWith(id + "-"))
                            .sorted(Comparator.reverseOrder())
                            .toList();
            for (int i = settings.backups(); i < backups.size(); i++)
                Files.deleteIfExists(backups.get(i));
        }
        refreshBackups();
    }

    private void recover(Store.Journal journal) {
        Ship ship = ships.get(journal.shipId());
        if (ship == null) {
            ready = false;
            failure(
                    "Journal references unknown ship; intervention required",
                    new IOException(journal.shipId()));
            return;
        }
        if (!ship.world.equals(world.getName())) {
            ready = false;
            pendingRecovery = journal;
            failure(
                    "Recovery world differs from configured world; journal retained",
                    new IOException("Restore the original world setting before recovery"));
            return;
        }
        busy = true;
        active = template.box(ship).expand(1);
        io(() -> Files.isRegularFile(backupPath(ship, journal.backupFile())))
                .thenCompose(
                        exists -> {
                            if (!exists)
                                return main(() -> {
                                            release();
                                            log(
                                                    "Recovery backup missing; redoing interrupted"
                                                            + " reset for "
                                                            + ship.id);
                                            return execute(ship, true, false, null, true);
                                        })
                                        .thenCompose(Function.identity())
                                        .thenApply(
                                                ok -> {
                                                    if (!ok)
                                                        throw new CompletionException(
                                                                new IOException(
                                                                        "Recovery redo failed"));
                                                    return null;
                                                });
                            return load(ship)
                                    .thenCompose(v -> restoreFile(ship, journal.backupFile()))
                                    .thenCompose(
                                            v ->
                                                    main(
                                                            () -> {
                                                                ship.state = "READY";
                                                                ship.verification =
                                                                        "Recovered backup";
                                                                ship.lastResetAt =
                                                                        journal
                                                                                .previousLastResetAt();
                                                                ship.resetCount =
                                                                        journal
                                                                                .previousResetCount();
                                                                if (journal.previousNext() > 0)
                                                                    next =
                                                                            Math.max(
                                                                                    journal
                                                                                            .previousNext(),
                                                                                    startupAt
                                                                                            + settings
                                                                                                            .catchUp()
                                                                                                    * 1000L);
                                                                return null;
                                                            }))
                                    .thenCompose(v -> durable(ship))
                                    .thenCompose(v -> persist())
                                    .thenCompose(
                                            v ->
                                                    io(
                                                            () -> {
                                                                store.deleteJournal();
                                                                return null;
                                                            }));
                        })
                .whenComplete(
                        (v, error) ->
                                main(
                                        () -> {
                                            release();
                                            if (error != null) {
                                                ready = false;
                                                failure(
                                                        "Startup recovery failed; journal retained",
                                                        error);
                                            } else {
                                                log("Recovered interrupted reset " + ship.id);
                                                scan(null);
                                            }
                                            return null;
                                        }));
    }

    private CompletableFuture<Void> announce() {
        return main(() -> {
                    Messages.Entry entry = messages.choose(state, ThreadLocalRandom.current());
                    return persist()
                            .thenCompose(
                                    v ->
                                            this.<Void>main(
                                                    () -> {
                                                        broadcast(entry);
                                                        return null;
                                                    }));
                })
                .thenCompose(Function.identity());
    }

    private void broadcast(Messages.Entry entry) {
        if (messages.isExample()) {
            log("Announcement skipped: plugins/EndRegen/messages.yml is still the public example catalog.");
            return;
        }
        if (settings.chat()) Bukkit.broadcast(EndText.announcement(entry, settings.prefix()));
        if (settings.discord()) {
            var discord = Bukkit.getPluginManager().getPlugin("DiscordSRV");
            if (discord == null || !discord.isEnabled()) {
                getLogger().warning("DiscordSRV unavailable; chat announcement retained");
                log("DiscordSRV unavailable; chat announcement retained");
                return;
            }
            String channel = settings.channel();
            io(
                    () -> {
                        try {
                            var type = Class.forName("github.scarsz.discordsrv.DiscordSRV");
                            var instance = type.getMethod("getPlugin").invoke(null);
                            Object destination =
                                    channel.isBlank()
                                            ? type.getMethod("getMainTextChannel").invoke(instance)
                                            : type.getMethod(
                                                            "getDestinationTextChannelForGameChannelName",
                                                            String.class)
                                                    .invoke(instance, channel);
                            if (destination == null)
                                throw new IOException("Discord channel not available");
                            var channelType =
                                    Class.forName(
                                            "github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel");
                            Class.forName("github.scarsz.discordsrv.util.DiscordUtil")
                                    .getMethod("sendMessage", channelType, String.class)
                                    .invoke(null, destination, EndText.discord(entry));
                        } catch (Exception error) {
                            Throwable cause = error;
                            while (cause.getCause() != null) cause = cause.getCause();
                            getLogger().warning("Discord announcement failed: " + cause);
                            log("Discord announcement failed: " + cause);
                        }
                        return null;
                    });
        }
    }

    private void reply(CommandSender sender, String text) {
        if (sender != null) sender.sendMessage(EndText.notice(text, NamedTextColor.GRAY));
        log(text);
    }

    private void problem(CommandSender sender, String text) {
        if (sender != null) sender.sendMessage(EndText.notice(text, NamedTextColor.RED));
        log(text);
    }

    private void success(CommandSender sender, String text) {
        if (sender != null) sender.sendMessage(EndText.notice(text, NamedTextColor.GREEN));
        log(text);
    }

    private void show(CommandSender sender, List<Component> rows) {
        for (Component row : rows) {
            if (sender != null) sender.sendMessage(row);
            log(PlainTextComponentSerializer.plainText().serialize(row));
        }
    }

    private Ship findShip(String id) {
        Ship exact = ships.get(id);
        if (exact != null) return exact;
        if (id.length() < 4) return null;
        List<Ship> matches =
                ships.values().stream()
                        .filter(s -> s.id.startsWith(id.toLowerCase(Locale.ROOT)))
                        .toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private void showVerification(CommandSender sender, Ship ship) {
        String result = verify(ship);
        if (result.equals("OK"))
            success(
                    sender,
                    "Verification passed for "
                            + EndText.shortId(ship)
                            + ". Blocks, loot and frames match.");
        else {
            problem(sender, "Verification found a mismatch for " + EndText.shortId(ship) + ".");
            show(sender, List.of(EndText.field("Details", result)));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("finalstation.endregen.admin")) {
            problem(sender, "You do not have permission to use EndRegen.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            show(sender, EndText.help());
            return true;
        }
        if (!ready && !(args.length == 1 && args[0].equalsIgnoreCase("reload"))) {
            problem(sender, "EndRegen is not ready; check console");
            return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        Ship ship = args.length > 1 ? findShip(args[1]) : null;
        if (List.of("info", "verify", "restore", "skip", "unskip").contains(action)
                && args.length < 2) {
            problem(sender, "Usage: /endregen " + action + " <ship>");
            return true;
        }
        switch (action) {
            case "list" -> {
                try {
                    int page = args.length > 1 ? Integer.parseInt(args[1]) : 1;
                    show(
                            sender,
                            EndText.ships(
                                    new ArrayList<>(ships.values()),
                                    page,
                                    System.currentTimeMillis()));
                } catch (IllegalArgumentException invalid) {
                    problem(sender, "Choose a valid page. Usage: /endregen list [page]");
                }
            }
            case "info" -> {
                if (ship == null) problem(sender, "Unknown or ambiguous ship. Use /endregen list.");
                else {
                    template.describe(ship);
                    show(sender, EndText.info(ship, System.currentTimeMillis()));
                }
            }
            case "scan" -> {
                reply(sender, "Reading the saved End chunks...");
                scan(sender);
            }
            case "next" ->
                    show(
                            sender,
                            EndText.next(
                                    next,
                                    System.currentTimeMillis(),
                                    settings.enabled(),
                                    ships.values().stream()
                                            .filter(
                                                    s ->
                                                            Schedule.eligible(
                                                                    s,
                                                                    System.currentTimeMillis(),
                                                                    settings.gap()))
                                            .toList()));
            case "skip", "unskip" -> {
                if (ship == null) problem(sender, "Unknown or ambiguous ship. Use /endregen list.");
                else {
                    ship.skipped = action.equals("skip");
                    persist();
                    success(
                            sender,
                            "Ship "
                                    + EndText.shortId(ship)
                                    + (ship.skipped
                                            ? " is now excluded from resets."
                                            : " is no longer excluded from resets."));
                }
            }
            case "reset", "dryrun" -> {
                if (ship == null && (args.length < 2 || args[1].equals("random")))
                    ship =
                            Schedule.weighted(
                                    ships.values().stream()
                                            .filter(
                                                    s ->
                                                            Schedule.eligible(
                                                                    s,
                                                                    System.currentTimeMillis(),
                                                                    settings.gap()))
                                            .toList(),
                                    s -> 1,
                                    ThreadLocalRandom.current());
                if (ship == null) problem(sender, "No eligible ship");
                else
                    execute(
                            ship,
                            Arrays.asList(args).contains("--force"),
                            action.equals("dryrun"),
                            sender,
                            false);
            }
            case "verify" -> {
                if (ship == null) problem(sender, "Unknown or ambiguous ship. Use /endregen list.");
                else if (busy) problem(sender, "Another operation is running");
                else {
                    busy = true;
                    Ship target = ship;
                    reply(sender, "Verifying ship " + EndText.shortId(target) + "...");
                    load(target)
                            .thenCompose(
                                    v ->
                                            main(
                                                    () -> {
                                                        showVerification(sender, target);
                                                        return null;
                                                    }))
                            .whenComplete(
                                    (v, e) ->
                                            main(
                                                    () -> {
                                                        release();
                                                        if (e != null)
                                                            failure("Verification failed", e);
                                                        return null;
                                                    }));
                }
            }
            case "restore" -> {
                if (ship == null) problem(sender, "Unknown or ambiguous ship. Use /endregen list.");
                else if (busy) problem(sender, "Another operation is running");
                else {
                    Ship target = ship;
                    busy = true;
                    reply(sender, "Loading the backup for ship " + EndText.shortId(target) + "...");
                    String requested = args.length > 2 ? args[2] : null;
                    io(() -> {
                                if (requested != null) {
                                    backupPath(target, requested);
                                    return requested;
                                }
                                try (var files = Files.list(store.folder.resolve("backups"))) {
                                    return files.map(p -> p.getFileName().toString())
                                            .filter(n -> n.startsWith(target.id + "-"))
                                            .sorted(Comparator.reverseOrder())
                                            .findFirst()
                                            .orElseThrow();
                                }
                            })
                            .thenCompose(
                                    name ->
                                            load(target)
                                                    .thenCompose(
                                                            v ->
                                                                    main(
                                                                            () -> {
                                                                                String reason =
                                                                                        blocked(
                                                                                                target,
                                                                                                false);
                                                                                if (reason != null)
                                                                                    throw new IOException(
                                                                                            "Blocked:"
                                                                                                + " "
                                                                                                    + reason);
                                                                                active =
                                                                                        template.box(
                                                                                                        target)
                                                                                                .expand(
                                                                                                        1);
                                                                                return snapshot(
                                                                                        target);
                                                                            }))
                                                    .thenCompose(
                                                            bytes ->
                                                                    io(
                                                                            () -> {
                                                                                String safety =
                                                                                        target.id
                                                                                                + "-"
                                                                                                + System
                                                                                                        .currentTimeMillis()
                                                                                                + ".nbt";
                                                                                Store.atomic(
                                                                                        backupPath(
                                                                                                target,
                                                                                                safety),
                                                                                        bytes,
                                                                                        false);
                                                                                store.write(
                                                                                        "resetting.json",
                                                                                        new Store
                                                                                                .Journal(
                                                                                                target.id,
                                                                                                "RESTORE",
                                                                                                safety,
                                                                                                true));
                                                                                return null;
                                                                            }))
                                                    .thenCompose(v -> restoreFile(target, name)))
                            .thenCompose(v -> durable(target))
                            .thenCompose(
                                    v ->
                                            io(
                                                    () -> {
                                                        store.deleteJournal();
                                                        return null;
                                                    }))
                            .whenComplete(
                                    (v, e) ->
                                            main(
                                                    () -> {
                                                        release();
                                                        if (e != null)
                                                            failure(
                                                                    "Restore failed; check journal",
                                                                    e);
                                                        else
                                                            success(
                                                                    sender,
                                                                    "Backup restored. The safety"
                                                                        + " snapshot was"
                                                                        + " retained.");
                                                        return null;
                                                    }));
                }
            }
            case "testmessage" -> {
                Messages.Entry entry =
                        args.length < 2
                                ? messages.preview(ThreadLocalRandom.current())
                                : messages.entries.stream()
                                        .filter(e -> e.id().equals(args[1]))
                                        .findFirst()
                                        .orElse(null);
                if (entry == null)
                    problem(sender, "Unknown message. Use tab completion to choose a message ID.");
                else {
                    reply(sender, "Announcement preview - only you can see this.");
                    sender.sendMessage(EndText.announcement(entry, settings.prefix()));
                }
            }
            case "solutions" ->
                    io(() -> {
                                Store.atomic(
                                        store.folder.resolve("Docs/endregen-solutions.md"),
                                        messages.solutions()
                                                .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                                        false);
                                return null;
                            })
                            .thenCompose(
                                    v ->
                                            main(
                                                    () -> {
                                                        success(
                                                                sender,
                                                                "Private reference saved to"
                                                                    + " plugins/EndRegen/Docs/endregen-solutions.md.");
                                                        return null;
                                                    }));
            case "reload" -> {
                if (busy) problem(sender, "Wait for the current operation");
                else
                    io(() ->
                                    new Object[] {
                                        readSettings(),
                                        Messages.load(store.folder.resolve("messages.yml"))
                                    })
                            .thenCompose(
                                    data ->
                                            main(
                                                    () -> {
                                                        settings = (Settings) data[0];
                                                        messages = (Messages) data[1];
                                                        activateWorld();
                                                        success(
                                                                sender,
                                                                "Settings and messages reloaded.");
                                                        return null;
                                                    }))
                            .exceptionally(
                                    e -> {
                                        failure("Reload rejected; previous settings retained", e);
                                        return null;
                                    });
            }
            default -> {
                problem(sender, "Unknown command. Use /endregen help.");
                show(sender, EndText.help());
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("finalstation.endregen.admin")) return List.of();
        List<String> choices;
        if (args.length == 1)
            choices =
                    List.of(
                            "help",
                            "list",
                            "info",
                            "scan",
                            "next",
                            "reset",
                            "dryrun",
                            "verify",
                            "restore",
                            "skip",
                            "unskip",
                            "testmessage",
                            "solutions",
                            "reload");
        else if (args.length == 2 && args[0].equalsIgnoreCase("testmessage"))
            choices =
                    messages == null
                            ? List.of()
                            : messages.entries.stream().map(Messages.Entry::id).toList();
        else if (args.length == 2 && args[0].equalsIgnoreCase("list"))
            choices =
                    java.util.stream.IntStream.rangeClosed(
                                    1,
                                    Math.max(
                                            1,
                                            (ships.size() + EndText.PAGE_SIZE - 1)
                                                    / EndText.PAGE_SIZE))
                            .mapToObj(Integer::toString)
                            .toList();
        else if (args.length == 2
                && List.of("info", "reset", "dryrun", "verify", "restore", "skip", "unskip")
                        .contains(args[0].toLowerCase(Locale.ROOT))) {
            choices = new ArrayList<>(ships.keySet());
            if (args[0].equalsIgnoreCase("reset")) choices.add("random");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("restore")) {
            Ship target = findShip(args[1]);
            choices =
                    target == null
                            ? List.of()
                            : backupNames.stream()
                                    .filter(n -> n.startsWith(target.id + "-"))
                                    .toList();
        } else if (args.length == 3 && args[0].equalsIgnoreCase("reset"))
            choices = List.of("--force");
        else choices = List.of();
        String prefix = args[args.length - 1];
        return choices.stream().filter(s -> s.startsWith(prefix)).toList();
    }

    private boolean locked(Location at) {
        return active != null && at.getWorld() == world && active.contains(at.toVector());
    }

    @EventHandler(ignoreCancelled = true)
    public void lockBreak(BlockBreakEvent e) {
        if (locked(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockPlace(BlockPlaceEvent e) {
        if (locked(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockInteract(PlayerInteractEvent e) {
        if (e.getClickedBlock() != null && locked(e.getClickedBlock().getLocation()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockMove(PlayerMoveEvent e) {
        if (locked(e.getTo()) && !locked(e.getFrom())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockTeleport(PlayerTeleportEvent e) {
        if (locked(e.getTo())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockExplosion(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> locked(b.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void lockBlockExplosion(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> locked(b.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void lockChange(EntityChangeBlockEvent e) {
        if (locked(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockDamage(EntityDamageEvent e) {
        if (locked(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockEntityUse(PlayerInteractEntityEvent e) {
        if (locked(e.getRightClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockInventory(org.bukkit.event.inventory.InventoryOpenEvent e) {
        Location at = e.getInventory().getLocation();
        if (at != null && locked(at)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockInventoryClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        Location at = e.getView().getTopInventory().getLocation();
        if (at != null && locked(at)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockHopper(org.bukkit.event.inventory.InventoryMoveItemEvent e) {
        Location from = e.getSource().getLocation(), to = e.getDestination().getLocation();
        if (from != null && locked(from) || to != null && locked(to)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockFlow(BlockFromToEvent e) {
        if (locked(e.getBlock().getLocation()) || locked(e.getToBlock().getLocation()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockBurn(BlockBurnEvent e) {
        if (locked(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockPiston(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream()
                .anyMatch(
                        b ->
                                locked(b.getLocation())
                                        || locked(b.getRelative(e.getDirection()).getLocation())))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void lockPistonRetract(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream()
                .anyMatch(
                        b ->
                                locked(b.getLocation())
                                        || locked(b.getRelative(e.getDirection()).getLocation())))
            e.setCancelled(true);
    }

    @Override
    public void onDisable() {
        release();
        ready = false;
        disk.shutdown();
        try {
            if (!disk.awaitTermination(5, TimeUnit.SECONDS))
                getLogger().warning("Storage still finishing; recovery journal retained");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (auditFile != null) auditFile.close();
    }
}
