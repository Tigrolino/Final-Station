package com.finalstation.endregen;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.*;
import java.util.*;

class LogicTest {
    @Test
    void scheduleBoundsAndDistribution() {
        var random = new Random(42);
        long now = 1000;
        double sum = 0;
        long low = Long.MAX_VALUE, high = 0;
        for (int i = 0; i < 100_000; i++) {
            long delay = Schedule.next(now, 24, 168, random) - now;
            assertTrue(delay >= 86_400_000L && delay <= 604_800_000L);
            sum += delay;
            low = Math.min(low, delay);
            high = Math.max(high, delay);
        }
        assertEquals(96, sum / 100_000 / 3_600_000, .5);
        assertTrue(low < 87_000_000 && high > 604_000_000);
        assertEquals(now + 86_400_000, Schedule.next(now, 24, 24, random));
        assertEquals(now + 120_000, Schedule.startupDeadline(now, now - 1, 120));
        assertEquals(now + 1, Schedule.startupDeadline(now, now + 1, 120));
        assertThrows(IllegalArgumentException.class, () -> Schedule.next(now, 168, 24, random));
        Ship s = new Ship("world_the_end", 10, 80, 20, "NONE");
        assertTrue(Schedule.eligible(s, 1000, 14));
        s.lastResetAt = 1000;
        assertFalse(Schedule.eligible(s, 1001, 14));
        s.skipped = true;
        assertFalse(Schedule.eligible(s, Long.MAX_VALUE, 0));
    }

    @Test
    void transforms() {
        var p = new Ship.Pos(2, 3, 4);
        assertEquals(new Ship.Pos(-4, 3, 2), Ship.transform(p, "CLOCKWISE_90", "NONE"));
        assertEquals(new Ship.Pos(-2, 3, -4), Ship.transform(p, "CLOCKWISE_180", "NONE"));
        assertEquals(new Ship.Pos(4, 3, -2), Ship.transform(p, "COUNTERCLOCKWISE_90", "NONE"));
        assertEquals(new Ship.Pos(2, 3, -4), Ship.transform(p, "NONE", "LEFT_RIGHT"));
        assertEquals(new Ship.Pos(-2, 3, 4), Ship.transform(p, "NONE", "FRONT_BACK"));
    }

    @Test
    void nbtRoundTripAndDiscovery() throws Exception {
        var piece = new LinkedHashMap<String, Object>();
        piece.put("Template", "end_city/ship");
        piece.put("TPX", 16);
        piece.put("TPY", 80);
        piece.put("TPZ", -32);
        piece.put("Rot", "CLOCKWISE_90");
        var root =
                Map.<String, Object>of(
                        "structures",
                        Map.of(
                                "starts",
                                Map.of(
                                        "minecraft:end_city",
                                        Map.of("Children", new Nbt.Sequence(10, List.of(piece))))));
        var decoded = Nbt.read(Nbt.write(root), true);
        var ships = RegionDiscovery.fromChunk(decoded, "world_the_end");
        assertEquals(1, ships.size());
        assertEquals(16, ships.getFirst().x);
        assertEquals(-32, ships.getFirst().z);
        assertEquals(
                ships.getFirst().id,
                RegionDiscovery.fromChunk(decoded, "world_the_end").getFirst().id);
        byte[] gz = Nbt.write(root);
        byte[] raw;
        try (var input = new java.util.zip.GZIPInputStream(new ByteArrayInputStream(gz))) {
            raw = input.readAllBytes();
        }
        var compressed = new ByteArrayOutputStream();
        try (var deflate = new java.util.zip.DeflaterOutputStream(compressed)) {
            deflate.write(raw);
        }
        byte[] data = compressed.toByteArray(), region = new byte[12288];
        var buffer = java.nio.ByteBuffer.wrap(region);
        buffer.putInt(0, (2 << 8) | 1);
        buffer.putInt(8192, data.length + 1);
        region[8196] = 2;
        System.arraycopy(data, 0, region, 8197, data.length);
        assertEquals(
                ships.getFirst().id, RegionDiscovery.parse(region, "world_the_end").getFirst().id);
        buffer.putInt(8192, 1);
        region[8196] = (byte) 130;
        assertEquals(
                ships.getFirst().id,
                RegionDiscovery.parse(region, "world_the_end", slot -> data).getFirst().id);
        var lz4Bytes = new ByteArrayOutputStream();
        try (var lz4 =
                (OutputStream)
                        Class.forName("net.jpountz.lz4.LZ4BlockOutputStream")
                                .getConstructor(OutputStream.class)
                                .newInstance(lz4Bytes)) {
            lz4.write(raw);
        }
        assertEquals(
                ships.getFirst().id,
                RegionDiscovery.fromChunk(
                                RegionDiscovery.decode(lz4Bytes.toByteArray(), 4), "world_the_end")
                        .getFirst()
                        .id);
        assertThrows(IOException.class, () -> Nbt.read(new byte[] {1, 2, 3}, true));
        assertThrows(IOException.class, () -> RegionDiscovery.parse(new byte[8], "end"));
        var types =
                Map.<String, Object>of(
                        "byte",
                        (byte) 1,
                        "short",
                        (short) 2,
                        "long",
                        3L,
                        "float",
                        4f,
                        "double",
                        5d,
                        "bytes",
                        new byte[] {6},
                        "ints",
                        new int[] {7},
                        "longs",
                        new long[] {8});
        var values = Nbt.read(Nbt.write(types), true);
        assertEquals((byte) 1, values.get("byte"));
        assertArrayEquals(new int[] {7}, (int[]) values.get("ints"));
    }

    @Test
    void validatesSettingsWithoutReplacingUserValues() {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("interval.min-hours", 100);
        yaml.set("interval.max-hours", 10);
        yaml.set("player-safety-radius", -2);
        yaml.set("min-tps", 30);
        yaml.set("announce.chat", "bad");
        var warnings = new ArrayList<String>();
        var settings = Settings.load(yaml, warnings::add);
        assertEquals(24, settings.minHours());
        assertEquals(168, settings.maxHours());
        assertEquals(96, settings.safety());
        assertEquals(17, settings.minTps());
        assertTrue(settings.chat());
        assertEquals(-2, yaml.getInt("player-safety-radius"));
        assertEquals(4, warnings.size());
    }

    @Test
    void atomicRegistryAndJournal(@TempDir Path folder) throws Exception {
        var store = new Store(folder);
        var registry = new Store.Registry();
        registry.ships.add(new Ship("world_the_end", 1, 2, 3, "NONE"));
        store.write("ships.json", registry);
        registry.ships.getFirst().resetCount = 5;
        store.write("ships.json", registry);
        assertTrue(Files.exists(folder.resolve("ships.json.bak")));
        assertEquals(
                5,
                store.read("ships.json", Store.Registry.class, null).ships.getFirst().resetCount);
        Files.writeString(folder.resolve("ships.json"), "broken");
        assertEquals(
                0,
                store.read("ships.json", Store.Registry.class, null).ships.getFirst().resetCount);
        var journal =
                new Store.Journal(registry.ships.getFirst().id, "PREPARED", "backup.nbt", false);
        store.write("resetting.json", journal);
        assertEquals(journal, store.read("resetting.json", Store.Journal.class, null));
        store.deleteJournal();
        assertNull(store.read("resetting.json", Store.Journal.class, null));
    }

    @Test
    void allMessagesDecodeAndShuffleSurvivesRestart(@TempDir Path folder) throws Exception {
        Path catalog = folder.resolve("messages.yml");
        try (var input = getClass().getResourceAsStream("/messages.yml")) {
            Files.copy(input, catalog);
        }
        Messages messages = Messages.load(catalog);
        assertEquals(40, messages.entries.size());
        assertEquals(40, messages.entries.stream().map(Messages.Entry::method).distinct().count());
        for (var entry : messages.entries)
            assertTrue(Ciphers.matches(entry.method(), entry.text(), entry.solution()), entry.id());
        var state = new Store.State();
        var seen = new HashSet<String>();
        var store = new Store(folder);
        var random = new Random(3);
        for (int i = 0; i < 40; i++) {
            assertTrue(seen.add(messages.choose(state, random).id()));
            store.write("state.json", state);
            state = store.read("state.json", Store.State.class, null);
        }
        String last = state.lastMethod;
        assertNotEquals(last, messages.choose(state, random).method());
    }
}
