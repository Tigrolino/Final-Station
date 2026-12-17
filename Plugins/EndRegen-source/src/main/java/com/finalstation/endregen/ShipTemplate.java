package com.finalstation.endregen;

import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.structure.Structure;
import org.bukkit.util.BoundingBox;

import java.io.*;
import java.util.*;

final class ShipTemplate {
    record Marker(String type, Ship.Pos position) {}

    record Cell(Ship.Pos position, int state) {}

    final Map<String, Object> root;
    final List<Marker> markers = new ArrayList<>();
    final List<Cell> cells = new ArrayList<>();
    final List<BlockData> palette = new ArrayList<>();
    final List<Structure> batches = new ArrayList<>();
    final Map<Ship.Pos, Map<Integer, ItemStack>> inventories = new HashMap<>();
    final Ship.Pos size;

    ShipTemplate(Map<String, Object> root) throws IOException {
        this.root = root;
        size = position(root.get("size"));
        if (size.x() < 1
                || size.y() < 1
                || size.z() < 1
                || (long) size.x() * size.y() * size.z() > 250_000)
            throw new IOException("Unsafe template size");
        for (Object entry : Nbt.list(root.get("palette"))) {
            var state = Nbt.compound(entry);
            StringBuilder data =
                    new StringBuilder(String.valueOf(state.getOrDefault("id", state.get("Name"))));
            var properties =
                    Nbt.compound(state.getOrDefault("properties", state.get("Properties")));
            if (!properties.isEmpty()) {
                data.append('[');
                data.append(
                        String.join(
                                ",",
                                properties.entrySet().stream()
                                        .map(e -> e.getKey() + "=" + e.getValue())
                                        .toList()));
                data.append(']');
            }
            palette.add(Bukkit.createBlockData(data.toString()));
        }
        var raw = Nbt.list(root.get("blocks"));
        for (Object entry : raw) {
            var block = Nbt.compound(entry);
            Ship.Pos pos = position(block.get("pos"));
            if (pos.x() < 0
                    || pos.y() < 0
                    || pos.z() < 0
                    || pos.x() >= size.x()
                    || pos.y() >= size.y()
                    || pos.z() >= size.z()) throw new IOException("Template block out of bounds");
            int state = Nbt.number(block, "state");
            if (state < 0 || state >= palette.size())
                throw new IOException("Invalid template palette index");
            cells.add(new Cell(pos, state));
            var nbt = Nbt.compound(block.get("nbt"));
            if (nbt.containsKey("Items") && palette.get(state).getMaterial() != Material.CHEST) {
                var items = new HashMap<Integer, ItemStack>();
                for (Object rawItem : Nbt.list(nbt.get("Items"))) {
                    var item = Nbt.compound(rawItem);
                    StringBuilder spec = new StringBuilder(String.valueOf(item.get("id")));
                    var components = Nbt.compound(item.get("components"));
                    if (!components.isEmpty())
                        spec.append('[')
                                .append(
                                        String.join(
                                                ",",
                                                components.entrySet().stream()
                                                        .map(
                                                                e ->
                                                                        e.getKey()
                                                                                + "="
                                                                                + Store.JSON.toJson(
                                                                                        e
                                                                                                .getValue()))
                                                        .toList()))
                                .append(']');
                    ItemStack stack = Bukkit.getItemFactory().createItemStack(spec.toString());
                    stack.setAmount(((Number) item.getOrDefault("count", 1)).intValue());
                    items.put(Nbt.number(item, "Slot"), stack);
                }
                inventories.put(pos, items);
            }
            if (palette.get(state).getMaterial() == Material.STRUCTURE_BLOCK) {
                if (!"DATA".equals(nbt.get("mode")))
                    throw new IOException("Unsupported structure marker");
                String type = String.valueOf(nbt.get("metadata"));
                if (!type.startsWith("Chest")
                        && !type.startsWith("Elytra")
                        && !type.startsWith("Sentry"))
                    throw new IOException("Unknown vanilla marker: " + type);
                markers.add(new Marker(type, pos));
            }
        }
        if (markers.stream().noneMatch(m -> m.type.startsWith("Elytra")))
            throw new IOException("No elytra marker in ship");
        // Keep original coordinates/palette/NBT while limiting each placement to 512 entries.
        for (int i = 0; i < raw.size(); i += 512) {
            var part = new LinkedHashMap<>(root);
            part.put(
                    "blocks",
                    new Nbt.Sequence(
                            10, new ArrayList<>(raw.subList(i, Math.min(i + 512, raw.size())))));
            part.put("entities", new Nbt.Sequence(10, List.of()));
            batches.add(
                    Bukkit.getStructureManager()
                            .loadStructure(new ByteArrayInputStream(Nbt.write(part))));
        }
    }

    static Ship.Pos position(Object value) throws IOException {
        var numbers = Nbt.list(value);
        if (numbers.size() != 3 || numbers.stream().anyMatch(x -> !(x instanceof Number)))
            throw new IOException("Invalid block position");
        return new Ship.Pos(
                ((Number) numbers.get(0)).intValue(),
                ((Number) numbers.get(1)).intValue(),
                ((Number) numbers.get(2)).intValue());
    }

    BoundingBox box(Ship ship) {
        Ship.Pos a = ship.at(new Ship.Pos(0, 0, 0)),
                b = ship.at(new Ship.Pos(size.x() - 1, size.y() - 1, size.z() - 1));
        return new BoundingBox(
                Math.min(a.x(), b.x()),
                Math.min(a.y(), b.y()),
                Math.min(a.z(), b.z()),
                Math.max(a.x(), b.x()) + 1,
                Math.max(a.y(), b.y()) + 1,
                Math.max(a.z(), b.z()) + 1);
    }

    void describe(Ship ship) {
        var box = box(ship);
        ship.footprint =
                new int[] {
                    (int) box.getMinX(),
                    (int) box.getMinY(),
                    (int) box.getMinZ(),
                    (int) box.getMaxX() - 1,
                    (int) box.getMaxY() - 1,
                    (int) box.getMaxZ() - 1
                };
        ship.markers =
                markers.stream()
                        .map(
                                marker -> {
                                    Ship.Pos at = ship.at(marker.position);
                                    if (marker.type.startsWith("Chest"))
                                        at = at.add(new Ship.Pos(0, -1, 0));
                                    return new Ship.Marker(
                                            marker.type,
                                            at.x(),
                                            at.y(),
                                            at.z(),
                                            marker.type.startsWith("Elytra")
                                                    ? frameFacing(ship).name()
                                                    : "");
                                })
                        .toList();
    }

    BlockFace frameFacing(Ship ship) {
        Ship.Pos direction = Ship.transform(new Ship.Pos(0, 0, 1), ship.rotation, ship.mirror);
        if (direction.x() == 1) return BlockFace.EAST;
        if (direction.x() == -1) return BlockFace.WEST;
        return direction.z() == 1 ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    Map<Ship.Pos, BlockData> expected(Ship ship) {
        var expected = new LinkedHashMap<Ship.Pos, BlockData>();
        for (Cell cell : cells) {
            BlockData data = palette.get(cell.state).clone();
            if (data.getMaterial() == Material.STRUCTURE_VOID) continue;
            if (data.getMaterial() == Material.STRUCTURE_BLOCK)
                data = Bukkit.createBlockData(Material.AIR);
            else {
                data.mirror(Mirror.valueOf(ship.mirror));
                data.rotate(StructureRotation.valueOf(ship.rotation));
            }
            expected.put(ship.at(cell.position), data);
        }
        return expected;
    }
}
