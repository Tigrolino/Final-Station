package com.finalstation.endregen;

import static org.junit.jupiter.api.Assertions.*;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;

class EndTextTest {
    private String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    private List<Component> descendants(Component text) {
        var all = new ArrayList<Component>();
        all.add(text);
        text.children().forEach(child -> all.addAll(descendants(child)));
        return all;
    }

    @Test
    void announcementsKeepLiteralCipherAndNeverExposeAdminFields(@TempDir Path directory)
            throws Exception {
        var file = directory.resolve("messages.yml");
        try (var source = getClass().getResourceAsStream("/messages.yml")) {
            Files.copy(source, file);
        }
        for (var entry : Messages.load(file).entries) {
            Component rendered = EndText.announcement(entry, EndText.OLD_FORMAT);
            String text = plain(rendered);
            assertTrue(text.contains(entry.text()), entry.id());
            assertFalse(text.contains("🚂"));
            assertFalse(text.contains(entry.id()));
            assertFalse(text.contains(entry.hint()));
            assertTrue(
                    descendants(rendered).stream()
                            .anyMatch(
                                    c ->
                                            ClickEvent.copyToClipboard(entry.text())
                                                    .equals(c.clickEvent())));
            assertTrue(EndText.discord(entry).contains("```\n" + entry.text() + "\n```"));
            assertFalse(EndText.discord(entry).contains("🚂"));
        }
        var literal =
                new Messages.Entry(
                        "private-id",
                        "example",
                        "&6 literal  /  0101",
                        "PRIVATE SOLUTION",
                        "PRIVATE HINT");
        String text = plain(EndText.announcement(literal, EndText.DEFAULT_FORMAT));
        assertTrue(text.contains(literal.text()));
        assertFalse(text.contains(literal.solution()));
        assertFalse(text.contains(literal.hint()));
    }

    @Test
    void styleMigrationPreservesConfigAndOriginalBackup(@TempDir Path directory) throws Exception {
        var file = directory.resolve("config.yml");
        String original =
                "# Personal settings\n"
                    + "world: my_end\n"
                    + "announce:\n"
                    + "  prefix: '&7[&6🚂&r&7]&r &5{message}'\n"
                    + "  chat: false\n"
                    + "interval:\n"
                    + "  min-hours: 48\n";
        Files.writeString(file, original);
        var config = new YamlConfiguration();
        config.options().parseComments(true);
        config.load(file.toFile());
        assertTrue(MessageStyleMigration.upgrade(config, file));
        assertEquals(original, Files.readString(directory.resolve("config.yml.bak")));
        assertEquals(EndText.DEFAULT_FORMAT, config.getString("announce.prefix"));
        assertFalse(config.getBoolean("announce.chat"));
        assertEquals(48, config.getInt("interval.min-hours"));
        assertTrue(Files.readString(file).contains("# Personal settings"));
        assertFalse(MessageStyleMigration.upgrade(config, file));
        assertEquals("&b{message}", EndText.cleanFormat("&b{message}"));
    }

    @Test
    void commandPanelsPaginateWithoutRawJsonOrEpochTimes() {
        long now = 1_800_000_000_000L;
        var ships = new ArrayList<Ship>();
        for (int i = 0; i < 6; i++) ships.add(new Ship("end", i, 80, 100, "NONE"));
        Ship ship = ships.getFirst();
        ship.lastResetAt = now - 3_600_000;
        ship.resetCount = 2;
        String first =
                String.join("\n", EndText.ships(ships, 1, now).stream().map(this::plain).toList());
        assertTrue(first.contains("🚂"));
        assertTrue(first.contains("1h ago"));
        assertFalse(first.contains(EndText.shortId(ships.getLast())));
        assertTrue(
                EndText.ships(ships, 2, now).stream()
                        .map(this::plain)
                        .anyMatch(s -> s.contains(EndText.shortId(ships.getLast()))));
        assertThrows(IllegalArgumentException.class, () -> EndText.ships(ships, 3, now));
        String info = String.join("\n", EndText.info(ship, now).stream().map(this::plain).toList());
        assertFalse(info.contains(Long.toString(ship.lastResetAt)));
        assertFalse(info.contains("{\""));
        assertTrue(
                EndText.help().stream()
                        .flatMap(c -> descendants(c).stream())
                        .anyMatch(
                                c ->
                                        c.clickEvent() != null
                                                && c.clickEvent().action()
                                                        == ClickEvent.Action.SUGGEST_COMMAND));
        assertEquals("1d 2h 3m", EndText.duration((86400 + 7200 + 180) * 1000L));
        assertEquals("now", EndText.duration(-1));
    }
}
