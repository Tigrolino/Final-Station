package com.finalstation.decor;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

class ItemMenuTest {
    @Test
    void readsRewardItem() {
        String stack =
                "minecraft:flint[minecraft:custom_name={text:\"Red Pikmin with bud\",color:\"red\","
                        + "italic:false},minecraft:item_model=\"seedling:pikmin/red_bud\"]";
        List<String> lines =
                List.of(
                        "give @s " + stack + " 1",
                        "tellraw @s [{\"text\":\"Discovered \"}]",
                        "playsound minecraft:entity.item.pickup player @s ~ ~ ~ 0.8 1.2");
        assertEquals(stack, ItemMenu.itemStack(lines, ItemMenu.givePattern()));
    }

    @Test
    void readsSeedlingItem() {
        String stack = "minecraft:flint[minecraft:item_model=\"seedling:seedling\"]";
        assertEquals(
                stack,
                ItemMenu.itemStack(
                        List.of("item replace entity @s contents with " + stack),
                        ItemMenu.replacePattern()));
    }

    @Test
    void findsDatapacksAboveDimensionFolder(@TempDir Path root) throws Exception {
        Path world = root.resolve("world");
        Path overworld = Files.createDirectories(world.resolve("dimensions/minecraft/overworld"));
        Path datapacks = Files.createDirectories(world.resolve("datapacks"));
        assertEquals(datapacks.toAbsolutePath(), ItemMenu.datapacksFolder(overworld));
        assertEquals(datapacks.toAbsolutePath(), ItemMenu.datapacksFolder(world));
    }

    @Test
    void singlePageUsesEverySlot() {
        assertEquals(1, ItemMenu.pages(54));
        assertEquals(0, ItemMenu.itemIndex(54, 0, 0));
        assertEquals(45, ItemMenu.itemIndex(54, 0, 45));
        assertEquals(53, ItemMenu.itemIndex(54, 0, 53));
        assertEquals(-1, ItemMenu.itemIndex(10, 0, 10));
    }

    @Test
    void pagesKeepCornersForArrows() {
        assertEquals(2, ItemMenu.pages(56));
        assertEquals(-1, ItemMenu.itemIndex(56, 0, ItemMenu.PREVIOUS));
        assertEquals(-1, ItemMenu.itemIndex(56, 0, ItemMenu.NEXT));
        assertEquals(44, ItemMenu.itemIndex(56, 0, 44));
        assertEquals(45, ItemMenu.itemIndex(56, 0, 46));
        assertEquals(51, ItemMenu.itemIndex(56, 0, 52));
        assertEquals(52, ItemMenu.itemIndex(56, 1, 0));
        assertEquals(55, ItemMenu.itemIndex(56, 1, 3));
        assertEquals(-1, ItemMenu.itemIndex(56, 1, 4));
        // Every item appears exactly once across the pages.
        boolean[] seen = new boolean[56];
        for (int page = 0; page < 2; page++) {
            for (int slot = 0; slot < ItemMenu.SIZE; slot++) {
                int index = ItemMenu.itemIndex(56, page, slot);
                if (index >= 0) {
                    assertFalse(seen[index]);
                    seen[index] = true;
                }
            }
        }
        for (boolean s : seen) assertTrue(s);
    }

    @Test
    void ignoresOtherCommands() {
        assertNull(
                ItemMenu.itemStack(
                        List.of("give @s minecraft:flint 1", "say hi"), ItemMenu.givePattern()));
    }
}
