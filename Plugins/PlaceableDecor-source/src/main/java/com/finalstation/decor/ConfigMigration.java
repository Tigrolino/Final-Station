package com.finalstation.decor;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.*;

final class ConfigMigration {
    private ConfigMigration() {}

    static void upgrade(YamlConfiguration config, Path path) throws IOException {
        if (config.getInt("config-version", 0) >= 3) return;
        Files.copy(
                path, path.resolveSibling("config.yml.bak"), StandardCopyOption.REPLACE_EXISTING);
        if (!config.contains("defaults.rotation-snap")) config.set("defaults.rotation-snap", 8);
        config.set("config-version", 3);
        Path temporary = path.resolveSibling("config.yml.tmp");
        Files.writeString(temporary, config.saveToString());
        try {
            Files.move(
                    temporary,
                    path,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
