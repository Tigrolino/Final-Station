package com.finalstation.endregen;

import java.util.*;

final class Ship {
    String id, world, rotation, mirror = "NONE", state = "READY", verification = "Not checked";
    int x, y, z;
    long discoveredAt = System.currentTimeMillis(), lastResetAt, resetCount;
    boolean skipped;
    int[] footprint;
    List<Marker> markers = List.of();

    record Marker(String type, int x, int y, int z, String facing) {}

    Ship(String world, int x, int y, int z, String rotation) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.rotation = rotation;
        id =
                UUID.nameUUIDFromBytes(
                                (world + ":" + x + ":" + y + ":" + z)
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .toString();
    }

    record Pos(int x, int y, int z) {
        Pos add(Pos b) {
            return new Pos(x + b.x, y + b.y, z + b.z);
        }
    }

    static Pos transform(Pos p, String rotation, String mirror) {
        int x = p.x, y = p.y, z = p.z;
        if (mirror.equals("LEFT_RIGHT")) z = -z;
        else if (mirror.equals("FRONT_BACK")) x = -x;
        return switch (rotation) {
            case "CLOCKWISE_90" -> new Pos(-z, y, x);
            case "CLOCKWISE_180" -> new Pos(-x, y, -z);
            case "COUNTERCLOCKWISE_90" -> new Pos(z, y, -x);
            case "NONE" -> new Pos(x, y, z);
            default -> throw new IllegalArgumentException("Unknown rotation: " + rotation);
        };
    }

    Pos at(Pos local) {
        return transform(local, rotation, mirror).add(new Pos(x, y, z));
    }
}
