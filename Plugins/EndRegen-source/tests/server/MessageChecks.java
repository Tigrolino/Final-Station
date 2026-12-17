package com.finalstation.checks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.lang.reflect.Proxy;
import java.util.*;

final class MessageChecks {
    static void run(EndChecks suite) throws Exception {
        var captured = new ArrayList<Component>();
        var sender =
                (CommandSender)
                        Proxy.newProxyInstance(
                                CommandSender.class.getClassLoader(),
                                new Class<?>[] {CommandSender.class},
                                (proxy, method, args) -> {
                                    if (method.getName().equals("hasPermission")
                                            || method.getName().equals("isOp")) return true;
                                    if (method.getName().equals("getName")) return "MessageChecks";
                                    if (method.getName().equals("sendMessage") && args != null)
                                        for (Object value : args)
                                            if (value instanceof Component c) captured.add(c);
                                    return null;
                                });
        var command = suite.plugin.getCommand("endregen");
        var plain = PlainTextComponentSerializer.plainText();
        suite.plugin.onCommand(sender, command, "endregen", new String[0]);
        suite.test.check(
                captured.stream()
                        .map(plain::serialize)
                        .anyMatch(s -> s.contains("🚂") && s.contains("Command guide")),
                "root command opens branded styled help");
        String shortId = ((String) suite.field(suite.ship, "id")).substring(0, 8);
        captured.clear();
        suite.plugin.onCommand(sender, command, "endregen", new String[] {"info", shortId});
        suite.test.check(
                captured.stream().map(plain::serialize).anyMatch(s -> s.contains("Origin")),
                "short ship ID opens readable info panel");
        suite.test.check(
                captured.stream()
                        .map(plain::serialize)
                        .noneMatch(s -> s.contains("\"lastResetAt\"")),
                "info does not dump JSON");
        captured.clear();
        suite.plugin.onCommand(sender, command, "endregen", new String[] {"list", "wrong"});
        suite.test.check(
                captured.stream()
                        .map(plain::serialize)
                        .anyMatch(s -> s.contains("🚂") && s.contains("valid page")),
                "invalid page has a branded command error");
        long before = (long) suite.field(suite.ship, "resetCount");
        Object messages = suite.field(suite.plugin, "messages");
        List<?> entries = (List<?>) suite.field(messages, "entries");
        for (Object entry : entries) {
            captured.clear();
            suite.plugin.onCommand(
                    sender,
                    command,
                    "endregen",
                    new String[] {"testmessage", (String) suite.call(entry, "id")});
            suite.test.check(
                    captured.size() == 2, "message preview has a command notice and announcement");
            String text = plain.serialize(captured.getLast());
            if (!text.contains((String) suite.call(entry, "text")) || text.contains("🚂"))
                throw new AssertionError("Incorrect styled preview");
        }
        suite.test.check(
                (long) suite.field(suite.ship, "resetCount") == before,
                "all forty styled previews leave ships unchanged");
        var config =
                YamlConfiguration.loadConfiguration(
                        suite.plugin.getDataFolder().toPath().resolve("config.yml").toFile());
        suite.test.check(
                config.getInt("announce.style-version") == 2
                        && !config.getString("announce.prefix").contains("🚂"),
                "existing branded announcement config migrated automatically");
        suite.test.check(
                !config.getBoolean("enabled"),
                "style migration preserves local automatic-reset setting");
        Bukkit.shutdown();
    }
}
