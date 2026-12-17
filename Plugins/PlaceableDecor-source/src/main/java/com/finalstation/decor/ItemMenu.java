package com.finalstation.decor;

import io.papermc.paper.datacomponent.DataComponentTypes;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Creative-only chest menu with every custom item: seedlings and Pikmin read from the Seedling
 * Pikmin datapack, the decor config's other variants (hats, the Stocking), custom paintings from
 * the world's datapacks and the config's {@code menu-items}.
 */
final class ItemMenu implements CommandExecutor, Listener {
    static final String DATA_KEY = "seedling_pikmin";
    static final int SIZE = 54, PREVIOUS = 45, NEXT = 53;
    /** With more items than slots, the bottom corners hold the page arrows. */
    static final int PAGED_SIZE = SIZE - 2;
    private static final List<String> SEEDLING_ORDER =
            List.of(
                    "seedling",
                    "huge_seedling",
                    "gold_seedling",
                    "old_gold_seedling",
                    "christmas_seedling",
                    "winter_seedling",
                    "christmas_winter_seedling");
    private static final Pattern GIVE = Pattern.compile("^give @s (\\S+\\[.*]) \\d+$");
    private static final Pattern REPLACE =
            Pattern.compile("^item replace entity @s contents with (\\S+\\[.*])$");

    private final PlaceableDecor plugin;
    private final Supplier<List<PlaceableDecor.Variant>> variants;

    ItemMenu(PlaceableDecor plugin, Supplier<List<PlaceableDecor.Variant>> variants) {
        this.plugin = plugin;
        this.variants = variants;
    }

    private record Holder(int page, int pages, List<ItemStack> items, Inventory[] inventory)
            implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return inventory[0];
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            List<ItemStack> items = loadItems();
            sender.sendMessage(
                    "Only players can open the custom items menu. It lists "
                            + items.size()
                            + " items: "
                            + items.stream()
                                    .map(i -> i.getType().getKey().getKey())
                                    .collect(java.util.stream.Collectors.groupingBy(
                                            s -> s, java.util.TreeMap::new, java.util.stream.Collectors.counting())));
            return true;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            player.sendMessage(
                    Component.text("The custom items menu only works in creative mode.", NamedTextColor.RED));
            return true;
        }
        List<ItemStack> items = loadItems();
        if (items.isEmpty()) {
            player.sendMessage(
                    Component.text(
                            "No custom items were found.",
                            NamedTextColor.RED));
            return true;
        }
        open(player, items, 0);
        return true;
    }

    static int pages(int items) {
        return items <= SIZE ? 1 : (items + PAGED_SIZE - 1) / PAGED_SIZE;
    }

    /** Index into the item list shown in a slot, or -1 for an arrow or empty slot. */
    static int itemIndex(int items, int page, int slot) {
        if (pages(items) == 1) return slot < items ? slot : -1;
        if (slot == PREVIOUS || slot == NEXT) return -1;
        int index = page * PAGED_SIZE + slot - (slot > PREVIOUS ? 1 : 0);
        return index < items ? index : -1;
    }

    private void open(Player player, List<ItemStack> items, int page) {
        int pages = pages(items.size());
        page = Math.floorMod(page, pages);
        Inventory[] ref = new Inventory[1];
        Holder holder = new Holder(page, pages, items, ref);
        Inventory inventory =
                Bukkit.createInventory(
                        holder,
                        SIZE,
                        Component.text("Custom Items" + (pages > 1 ? " (" + (page + 1) + "/" + pages + ")" : "")));
        ref[0] = inventory;
        for (int slot = 0; slot < SIZE; slot++) {
            int index = itemIndex(items.size(), page, slot);
            if (index >= 0) inventory.setItem(slot, items.get(index));
        }
        if (pages > 1) {
            inventory.setItem(PREVIOUS, button(Material.ARROW, "Previous page"));
            inventory.setItem(NEXT, button(Material.ARROW, "Next page"));
        }
        player.openInventory(inventory);
    }

    private static ItemStack button(Material material, String name) {
        ItemStack item = ItemStack.of(material);
        item.setData(
                DataComponentTypes.ITEM_NAME,
                Component.text(name, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getSlot();
        if (holder.pages() > 1 && (slot == PREVIOUS || slot == NEXT)) {
            int page = holder.page() + (slot == NEXT ? 1 : -1);
            Bukkit.getScheduler().runTask(plugin, () -> open(player, holder.items(), page));
            return;
        }
        int index = itemIndex(holder.items().size(), holder.page(), slot);
        if (index < 0) return;
        if (player.getGameMode() != GameMode.CREATIVE) {
            player.closeInventory();
            return;
        }
        player.getInventory()
                .addItem(holder.items().get(index).clone())
                .values()
                .forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) {
            event.setCancelled(true);
        }
    }

    /**
     * Seedlings, Pikmin in decor config order, the other decor variants, custom paintings and
     * finally the config's {@code menu-items}.
     */
    private List<ItemStack> loadItems() {
        List<ItemStack> items = new ArrayList<>();
        List<Path> packs = List.of();
        Path datapacks = datapacksFolder(Bukkit.getWorlds().getFirst().getWorldFolder().toPath());
        if (datapacks != null) {
            try (Stream<Path> list = Files.list(datapacks)) {
                packs = list.sorted().toList();
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "Cannot read the world's datapacks", e);
            }
        }
        for (Path pack : packs) {
            List<ItemStack> seedlingItems = readPack(pack, this::readFunctions);
            if (!seedlingItems.isEmpty()) {
                items.addAll(seedlingItems);
                break;
            }
        }
        for (PlaceableDecor.Variant variant : variants.get()) {
            if (variant.dataKey().isEmpty()) items.add(decorItem(variant));
        }
        List<String> paintings = new ArrayList<>();
        for (Path pack : packs) {
            readPack(pack, root -> paintingVariants(root, paintings));
        }
        paintings.stream().distinct().sorted().forEach(id -> add(items, "minecraft:painting[minecraft:painting/variant=\"" + id + "\"]", "painting " + id));
        for (String entry : plugin.getConfig().getStringList("menu-items")) {
            if (entry.startsWith("loot ")) {
                items.addAll(loot(entry.substring(5).strip()));
            } else {
                add(items, entry, "menu-items entry " + entry);
            }
        }
        return items;
    }

    /**
     * A decor variant without custom data, such as a hat or the Stocking. With {@code
     * menu-item-model} the menu copy uses that model and {@code menu-name} instead of the anvil
     * name.
     */
    static ItemStack decorItem(PlaceableDecor.Variant variant) {
        ItemStack item = ItemStack.of(variant.material());
        if (variant.menuModel() != null) {
            item.setData(DataComponentTypes.ITEM_MODEL, NamespacedKey.fromString(variant.menuModel()));
            if (variant.menuName() != null) {
                item.setData(DataComponentTypes.ITEM_NAME, Component.text(variant.menuName()));
            }
            return item;
        }
        if (!variant.model().equals(variant.material().getKey().asString())) {
            item.setData(DataComponentTypes.ITEM_MODEL, NamespacedKey.fromString(variant.model()));
        }
        if (variant.name() != null) item.setData(DataComponentTypes.CUSTOM_NAME, Component.text(variant.name()));
        return item;
    }

    private void add(List<ItemStack> items, String stack, String source) {
        try {
            items.add(Bukkit.getItemFactory().createItemStack(stack));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Cannot read the item for " + source + ": " + e.getMessage());
        }
    }

    private List<ItemStack> loot(String table) {
        NamespacedKey key = NamespacedKey.fromString(table);
        LootTable loot = key == null ? null : Bukkit.getLootTable(key);
        if (loot == null) {
            plugin.getLogger().warning("Unknown loot table in menu-items: " + table);
            return List.of();
        }
        try {
            Location origin = Bukkit.getWorlds().getFirst().getSpawnLocation();
            return List.copyOf(loot.populateLoot(new Random(0), new LootContext.Builder(origin).build()));
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Cannot roll loot table " + table + ": " + e.getMessage());
            return List.of();
        }
    }

    /** Adds the ids of every painting variant outside the minecraft namespace. */
    private List<ItemStack> paintingVariants(Path root, List<String> found) throws IOException {
        Path data = root.resolve("data");
        if (!Files.isDirectory(data)) return List.of();
        try (Stream<Path> namespaces = Files.list(data)) {
            for (Path namespace : namespaces.toList()) {
                String ns = namespace.getFileName().toString().replace("/", "");
                Path folder = namespace.resolve("painting_variant");
                if (ns.equals("minecraft") || !Files.isDirectory(folder)) continue;
                try (Stream<Path> files = Files.list(folder)) {
                    files.map(f -> f.getFileName().toString())
                            .filter(n -> n.endsWith(".json"))
                            .forEach(n -> found.add(ns + ":" + n.substring(0, n.length() - 5)));
                }
            }
        }
        return List.of();
    }

    /**
     * Since 26.x the overworld's folder is {@code world/dimensions/minecraft/overworld} while
     * datapacks stay in {@code world/datapacks}, so look upwards from the world folder.
     */
    static Path datapacksFolder(Path worldFolder) {
        for (Path dir = worldFolder.toAbsolutePath().normalize(); dir != null; dir = dir.getParent()) {
            Path datapacks = dir.resolve("datapacks");
            if (Files.isDirectory(datapacks)) return datapacks;
        }
        return null;
    }

    private interface PackReader {
        List<ItemStack> read(Path root) throws IOException;
    }

    private List<ItemStack> readPack(Path pack, PackReader reader) {
        try {
            if (Files.isDirectory(pack)) return reader.read(pack);
            if (!pack.getFileName().toString().endsWith(".zip")) return List.of();
            try (FileSystem zip = FileSystems.newFileSystem(pack)) {
                return reader.read(zip.getPath("/"));
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Cannot read datapack " + pack, e);
            return List.of();
        }
    }

    private List<ItemStack> readFunctions(Path root) throws IOException {
        Path functions = root.resolve("data/seedling/function");
        Path rewards = functions.resolve("reward");
        if (!Files.isDirectory(rewards)) return List.of();
        Map<String, ItemStack> seedlings = read(functions.resolve("item"), REPLACE);
        Map<String, ItemStack> pikmin = read(rewards, GIVE);
        List<ItemStack> items = new ArrayList<>();
        SEEDLING_ORDER.stream().map(seedlings::remove).filter(i -> i != null).forEach(items::add);
        seedlings.values().forEach(items::add);
        for (PlaceableDecor.Variant variant : variants.get()) {
            if (DATA_KEY.equals(variant.dataKey())) {
                ItemStack item = pikmin.remove(variant.dataValue());
                if (item != null) items.add(item);
            }
        }
        pikmin.values().forEach(items::add);
        return items;
    }

    private Map<String, ItemStack> read(Path folder, Pattern pattern) throws IOException {
        Map<String, ItemStack> found = new LinkedHashMap<>();
        if (!Files.isDirectory(folder)) return found;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file :
                    files.filter(f -> f.getFileName().toString().endsWith(".mcfunction"))
                            .sorted(Comparator.comparing(f -> f.getFileName().toString()))
                            .toList()) {
                String id = file.getFileName().toString().replaceFirst("\\.mcfunction$", "");
                String stack = itemStack(Files.readAllLines(file), pattern);
                if (stack == null) continue;
                try {
                    found.put(id, Bukkit.getItemFactory().createItemStack(stack));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Cannot read the item in " + file + ": " + e.getMessage());
                }
            }
        }
        return found;
    }

    /** Returns the item stack argument of the first matching command line, or null. */
    static String itemStack(List<String> lines, Pattern pattern) {
        for (String line : lines) {
            Matcher matcher = pattern.matcher(line.strip());
            if (matcher.matches()) return matcher.group(1);
        }
        return null;
    }

    static Pattern givePattern() {
        return GIVE;
    }

    static Pattern replacePattern() {
        return REPLACE;
    }
}
