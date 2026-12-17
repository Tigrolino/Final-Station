package com.finalstation.endregen;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

final class MessageStyleMigration {
    private MessageStyleMigration() {}

    static boolean upgrade(YamlConfiguration config, Path file) throws IOException {
        if (config.getInt("announce.style-version", 0) >= 2) return false;
        Files.copy(
                file, file.resolveSibling("config.yml.bak"), StandardCopyOption.REPLACE_EXISTING);
        config.set(
                "announce.prefix",
                EndText.cleanFormat(config.getString("announce.prefix", EndText.DEFAULT_FORMAT)));
        config.set("announce.style-version", 2);
        Store.atomic(file, config.saveToString().getBytes(StandardCharsets.UTF_8), false);
        return true;
    }
}
