package com.finalstation.decor;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;

class RotationSnapTest {
    @Test
    void angles() {
        assertEquals(-17, RotationSnap.yaw(-17, 0, 0, false));
        for (int n : new int[] {4, 8, 16, 32}) {
            double step = 360.0 / n;
            assertEquals(0, RotationSnap.yaw(359.99, 0, n, false));
            assertEquals((float) step, RotationSnap.yaw(step / 2, 0, n, false));
            assertEquals((float) step, RotationSnap.yaw(step, 0, n, false));
            assertEquals(0, RotationSnap.yaw(-.01, 0, n, false));
            assertEquals((float) (360 - step), RotationSnap.yaw(-step, 0, n, false));
        }
        assertEquals(90, RotationSnap.yaw(10, 800, 8, false));
        assertEquals(45, RotationSnap.yaw(10, 30, 8, false));
        assertEquals(40, RotationSnap.yaw(10, 30, 8, true));
        assertThrows(IllegalArgumentException.class, () -> RotationSnap.directions(7));
        assertThrows(IllegalArgumentException.class, () -> RotationSnap.directions(8.5));
    }

    @Test
    void migrationPreservesUserSettingsAndBackup(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.yml");
        String original =
                "# My settings\n"
                        + "config-version: 2\n"
                        + "defaults:\n"
                        + "  scale: 2.5\n"
                        + "variants:\n"
                        + "  frog:\n"
                        + "    rotation-snap: 16\n";
        Files.writeString(file, original);
        var config = new YamlConfiguration();
        config.options().parseComments(true);
        config.load(file.toFile());
        ConfigMigration.upgrade(config, file);
        assertEquals(original, Files.readString(dir.resolve("config.yml.bak")));
        assertEquals(3, config.getInt("config-version"));
        assertEquals(8, config.getInt("defaults.rotation-snap"));
        assertEquals(16, config.getInt("variants.frog.rotation-snap"));
        assertEquals(2.5, config.getDouble("defaults.scale"));
        assertTrue(Files.readString(file).contains("# My settings"));
        config.set("config-version", 2);
        config.set("defaults.rotation-snap", 0);
        ConfigMigration.upgrade(config, file);
        assertEquals(0, config.getInt("defaults.rotation-snap"));
    }
}
