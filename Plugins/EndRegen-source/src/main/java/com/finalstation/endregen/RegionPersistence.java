package com.finalstation.endregen;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/**
 * Independent read-back of saved blocks/inventories/entities before discarding a rollback journal.
 */
final class RegionPersistence {
    private final Map<String, String> defaults;

    RegionPersistence(Map<String, String> defaults) {
        this.defaults = Map.copyOf(defaults);
    }

    private final Map<Path, byte[]> regions = new HashMap<>();
    private final Map<String, Map<String, Object>> chunks = new HashMap<>();

    Map<String, Object> chunk(Path folder, int x, int z) throws IOException {
        String key = folder + ":" + x + ":" + z;
        if (chunks.containsKey(key)) return chunks.get(key);
        Path region =
                folder.resolve("r." + Math.floorDiv(x, 32) + "." + Math.floorDiv(z, 32) + ".mca");
        byte[] bytes = regions.get(region);
        if (bytes == null) {
            var before = Files.getLastModifiedTime(region);
            bytes = Files.readAllBytes(region);
            if (!before.equals(Files.getLastModifiedTime(region)))
                throw new IOException("Region changed during durability read-back");
            regions.put(region, bytes);
        }
        if (bytes.length < 8192) throw new IOException("Truncated region");
        var buffer = ByteBuffer.wrap(bytes);
        int index = Math.floorMod(x, 32) + 32 * Math.floorMod(z, 32);
        int loc = buffer.getInt(index * 4), offset = (loc >>> 8) * 4096;
        if (offset < 8192 || (long) offset + 5 > bytes.length)
            throw new IOException("Missing persisted chunk");
        int length = buffer.getInt(offset), codec = bytes[offset + 4] & 255;
        if (length < 1 || (long) offset + 4 + length > bytes.length)
            throw new IOException("Invalid chunk stream");
        byte[] payload = Arrays.copyOfRange(bytes, offset + 5, offset + 4 + length);
        if ((codec & 128) != 0) {
            payload = Files.readAllBytes(folder.resolve("c." + x + "." + z + ".mcc"));
            codec &= 127;
        }
        Map<String, Object> root = RegionDiscovery.decode(payload, codec);
        chunks.put(key, root);
        return root;
    }

    static String state(Object raw) throws IOException {
        if (raw instanceof String s) return s;
        var map = Nbt.compound(raw);
        if (map.containsKey("")) return state(map.get(""));
        Object id = map.getOrDefault("id", map.get("Name"));
        if (!(id instanceof String)) throw new IOException("Unknown palette entry: " + map);
        var properties =
                new TreeMap<>(Nbt.compound(map.getOrDefault("properties", map.get("Properties"))));
        return id + properties.toString();
    }

    private String canonical(Object raw) throws IOException {
        String encoded = state(raw), id = encoded.split("\\{", 2)[0];
        String defaultData = defaults.get(id);
        if (defaultData == null) throw new IOException("Unrecognized persisted block: " + id);
        var properties = new TreeMap<String, String>();
        int start = defaultData.indexOf('[');
        if (start >= 0)
            for (String field :
                    defaultData.substring(start + 1, defaultData.length() - 1).split(",")) {
                String[] pair = field.split("=", 2);
                properties.put(pair[0], pair[1]);
            }
        var map = Nbt.compound(raw);
        while (map.containsKey("")) map = Nbt.compound(map.get(""));
        Nbt.compound(map.getOrDefault("properties", map.get("Properties")))
                .forEach((key, value) -> properties.put(key, String.valueOf(value)));
        return id + properties;
    }

    private Object block(Path folder, Ship.Pos pos) throws IOException {
        var root = chunk(folder, pos.x() >> 4, pos.z() >> 4);
        for (Object section : Nbt.list(root.get("sections"))) {
            var data = Nbt.compound(section);
            if (Nbt.number(data, "Y") != (pos.y() >> 4)) continue;
            var blocks = Nbt.compound(data.get("block_states"));
            var palette = Nbt.list(blocks.get("palette"));
            if (palette.isEmpty()) throw new IOException("Empty section palette");
            if (palette.size() == 1) return palette.getFirst();
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
            int perLong = 64 / bits,
                    index = (pos.y() & 15) * 256 + (pos.z() & 15) * 16 + (pos.x() & 15);
            if (!(blocks.get("data") instanceof long[] packed) || index / perLong >= packed.length)
                throw new IOException("Invalid packed block states");
            int entry =
                    (int)
                            ((packed[index / perLong] >>> ((index % perLong) * bits))
                                    & ((1L << bits) - 1));
            if (entry >= palette.size()) throw new IOException("Packed palette index out of range");
            return palette.get(entry);
        }
        return "minecraft:air";
    }

    void verify(Path worldPath, Ship.Pos origin, byte[] snapshot) throws IOException {
        var structure = Nbt.read(snapshot, true);
        var palette = Nbt.list(structure.get("palette"));
        Path folder = worldPath.resolve("region");
        for (Object raw : Nbt.list(structure.get("blocks"))) {
            var cell = Nbt.compound(raw);
            Ship.Pos at = origin.add(ShipTemplate.position(cell.get("pos")));
            String expected = canonical(palette.get(Nbt.number(cell, "state"))),
                    actual = canonical(block(folder, at));
            // Property-less entries can be represented as strings or id compounds.
            if (!expected.replace("{}", "").equals(actual.replace("{}", "")))
                throw new IOException(
                        "Persisted block differs at " + at + ": " + actual + " != " + expected);
            var nbt = Nbt.compound(cell.get("nbt"));
            if (nbt.containsKey("Items") || nbt.containsKey("LootTable")) {
                Map<String, Object> entity = null;
                for (Object candidate :
                        Nbt.list(chunk(folder, at.x() >> 4, at.z() >> 4).get("block_entities"))) {
                    var b = Nbt.compound(candidate);
                    if (Nbt.number(b, "x") == at.x()
                            && Nbt.number(b, "y") == at.y()
                            && Nbt.number(b, "z") == at.z()) {
                        entity = b;
                        break;
                    }
                }
                if (entity == null) throw new IOException("Missing persisted inventory at " + at);
                for (String key : List.of("Items", "LootTable", "LootTableSeed"))
                    if (!Objects.equals(
                            Store.JSON.toJson(nbt.get(key)), Store.JSON.toJson(entity.get(key))))
                        throw new IOException(
                                "Persisted inventory differs at " + at + " field " + key);
            }
        }
        // Frame persistence is in the separate entity region storage.
        for (Object raw : Nbt.list(structure.get("entities"))) {
            var nbt = Nbt.compound(Nbt.compound(raw).get("nbt"));
            String id = String.valueOf(nbt.get("id"));
            if (!id.equals("minecraft:item_frame") && !id.equals("minecraft:glow_item_frame"))
                continue;
            var pos = Nbt.list(nbt.get("Pos"));
            if (pos.size() != 3) throw new IOException("Frame has no saved position");
            // Structure snapshots retain absolute entity Pos in NBT; the separate pos is relative.
            int x = (int) Math.floor(((Number) pos.get(0)).doubleValue()),
                    z = (int) Math.floor(((Number) pos.get(2)).doubleValue());
            String uuid = Store.JSON.toJson(nbt.get("UUID"));
            boolean found =
                    Nbt.list(chunk(worldPath.resolve("entities"), x >> 4, z >> 4).get("Entities"))
                            .stream()
                            .map(Nbt::compound)
                            .anyMatch(e -> uuid.equals(Store.JSON.toJson(e.get("UUID"))));
            if (!found) throw new IOException("Frame was not durably saved");
        }
    }
}
