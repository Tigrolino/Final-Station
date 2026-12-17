package com.finalstation.endregen;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.*;

/** Never opens a region for writing and rejects copies changed during the read. */
final class RegionDiscovery {
    private RegionDiscovery() {}

    static List<Ship> scan(Path region, String world) throws IOException {
        var result = new ArrayList<Ship>();
        if (!Files.isDirectory(region)) return result;
        try (var paths = Files.list(region)) {
            for (Path path :
                    paths.filter(
                                    p ->
                                            p.getFileName()
                                                    .toString()
                                                    .matches("r\\.-?\\d+\\.-?\\d+\\.mca"))
                            .sorted()
                            .toList()) {
                result.addAll(read(path, world));
            }
        }
        return result;
    }

    static List<Ship> read(Path file, String world) throws IOException {
        IOException failure = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                var before = Files.readAttributes(file, BasicFileAttributes.class);
                if (before.size() > 512_000_000) throw new IOException("Oversize region: " + file);
                byte[] bytes = Files.readAllBytes(file);
                var after = Files.readAttributes(file, BasicFileAttributes.class);
                if (before.size() != after.size()
                        || !before.lastModifiedTime().equals(after.lastModifiedTime()))
                    throw new IOException("Region changed while copying: " + file);
                return parse(
                        bytes,
                        world,
                        slot -> {
                            String[] coordinates = file.getFileName().toString().split("\\.");
                            int x = Integer.parseInt(coordinates[1]) * 32 + slot % 32;
                            int z = Integer.parseInt(coordinates[2]) * 32 + slot / 32;
                            Path external = file.resolveSibling("c." + x + "." + z + ".mcc");
                            var first = Files.readAttributes(external, BasicFileAttributes.class);
                            if (first.size() > 32_000_000)
                                throw new IOException("Oversize external chunk");
                            byte[] payload = Files.readAllBytes(external);
                            var last = Files.readAttributes(external, BasicFileAttributes.class);
                            if (first.size() != last.size()
                                    || !first.lastModifiedTime().equals(last.lastModifiedTime()))
                                throw new IOException("External chunk changed during copy");
                            return payload;
                        });
            } catch (IOException e) {
                failure = e;
            }
        }
        throw failure;
    }

    static List<Ship> parse(byte[] bytes, String world) throws IOException {
        return parse(
                bytes,
                world,
                slot -> {
                    throw new IOException("External chunk snapshot missing");
                });
    }

    @FunctionalInterface
    interface External {
        byte[] read(int slot) throws IOException;
    }

    static List<Ship> parse(byte[] bytes, String world, External external) throws IOException {
        var ships = new ArrayList<Ship>();
        if (bytes.length < 8192) throw new IOException("Truncated region header");
        var buffer = ByteBuffer.wrap(bytes);
        for (int i = 0; i < 1024; i++) {
            int loc = buffer.getInt(i * 4), offset = (loc >>> 8) * 4096, count = loc & 255;
            if (offset == 0) continue;
            if (offset < 8192 || (long) offset + 5 > bytes.length || count == 0)
                throw new IOException("Invalid chunk offset");
            int length = buffer.getInt(offset), codec = bytes[offset + 4] & 255;
            if (length < 1
                    || length > (long) count * 4096 - 4
                    || (long) offset + 4 + length > bytes.length)
                throw new IOException("Invalid chunk length");
            byte[] payload = Arrays.copyOfRange(bytes, offset + 5, offset + 4 + length);
            if ((codec & 128) != 0) {
                payload = external.read(i);
                codec &= 127;
            }
            ships.addAll(fromChunk(decode(payload, codec), world));
        }
        return ships;
    }

    static Map<String, Object> decode(byte[] payload, int codec) throws IOException {
        if (codec == 1) return Nbt.read(payload, true);
        if (codec == 3) return Nbt.read(payload, false);
        InputStream stream;
        if (codec == 2) stream = new InflaterInputStream(new ByteArrayInputStream(payload));
        else if (codec == 4) {
            try {
                stream =
                        (InputStream)
                                Class.forName("net.jpountz.lz4.LZ4BlockInputStream")
                                        .getConstructor(InputStream.class)
                                        .newInstance(new ByteArrayInputStream(payload));
            } catch (ReflectiveOperationException error) {
                throw new IOException("LZ4 decoder unavailable", error);
            }
        } else throw new IOException("Unsupported region codec: " + codec);
        try (stream) {
            return Nbt.read(stream.readNBytes(32_000_001), false);
        }
    }

    static List<Ship> fromChunk(Map<String, Object> root, String world) throws IOException {
        var ships = new ArrayList<Ship>();
        var starts = Nbt.compound(Nbt.compound(root.get("structures")).get("starts"));
        for (var entry : starts.entrySet()) {
            if (!entry.getKey().equals("minecraft:end_city") && !entry.getKey().equals("EndCity"))
                continue;
            for (Object item : Nbt.list(Nbt.compound(entry.getValue()).get("Children"))) {
                var child = Nbt.compound(item);
                String template = String.valueOf(child.get("Template"));
                if (!template.equals("end_city/ship")
                        && !template.equals("minecraft:end_city/ship")
                        && !template.equals("ship")) continue;
                for (String key : List.of("TPX", "TPY", "TPZ", "Rot"))
                    if (!child.containsKey(key))
                        throw new IOException("Missing ship piece field " + key);
                String rotation = String.valueOf(child.get("Rot"));
                Ship.transform(new Ship.Pos(0, 0, 0), rotation, "NONE");
                ships.add(
                        new Ship(
                                world,
                                Nbt.number(child, "TPX"),
                                Nbt.number(child, "TPY"),
                                Nbt.number(child, "TPZ"),
                                rotation));
            }
        }
        return ships;
    }
}
