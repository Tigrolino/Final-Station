package com.finalstation.endregen;

import org.bukkit.configuration.file.YamlConfiguration;

import java.util.function.Consumer;

record Settings(
        boolean enabled,
        String world,
        double minHours,
        double maxHours,
        int catchUp,
        double gap,
        double preferLooted,
        double safety,
        boolean containers,
        boolean looseElytra,
        double minTps,
        int backups,
        int timeout,
        boolean chat,
        boolean discord,
        String prefix,
        String channel) {
    static Settings load(YamlConfiguration c, Consumer<String> warn) {
        double min = number(c, "interval.min-hours", 24, 0.001, 8760, warn);
        double max = number(c, "interval.max-hours", 168, 0.001, 8760, warn);
        if (max < min) {
            warn.accept("Invalid interval order; using defaults");
            min = 24;
            max = 168;
        }
        return new Settings(
                bool(c, "enabled", true, warn),
                c.getString("world", "world_the_end"),
                min,
                max,
                (int) number(c, "catch-up-delay-seconds", 120, 1, 86400, warn),
                number(c, "min-reset-gap-days", 14, 0, 36500, warn),
                number(c, "prefer-looted", 2, 1, 100, warn),
                number(c, "player-safety-radius", 96, 0, 4096, warn),
                bool(c, "protect-player-containers", true, warn),
                bool(c, "remove-loose-elytra", false, warn),
                number(c, "min-tps", 17, 0, 20, warn),
                (int) number(c, "backups-keep", 5, 1, 1000, warn),
                (int) number(c, "chunk-load-timeout-seconds", 30, 1, 600, warn),
                bool(c, "announce.chat", true, warn),
                bool(c, "announce.discord", true, warn),
                EndText.cleanFormat(c.getString("announce.prefix", EndText.DEFAULT_FORMAT)),
                c.getString("discord-channel", ""));
    }

    private static boolean bool(
            YamlConfiguration c, String key, boolean fallback, Consumer<String> warn) {
        if (!c.contains(key)) return fallback;
        if (c.get(key) instanceof Boolean value) return value;
        warn.accept("Invalid " + key + "; using " + fallback);
        return fallback;
    }

    private static double number(
            YamlConfiguration c,
            String key,
            double fallback,
            double min,
            double max,
            Consumer<String> warn) {
        if (!c.contains(key)) return fallback;
        Object v = c.get(key);
        if (v instanceof Number n
                && Double.isFinite(n.doubleValue())
                && n.doubleValue() >= min
                && n.doubleValue() <= max) return n.doubleValue();
        warn.accept("Invalid " + key + "; using " + fallback);
        return fallback;
    }
}
