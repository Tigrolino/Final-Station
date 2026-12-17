package com.finalstation.endregen;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.*;

final class EndText {
    static final String DEFAULT_FORMAT = "{message}";
    static final String OLD_FORMAT = "&7[&6🚂&r&7]&r &5{message}";
    static final int PAGE_SIZE = 5;
    private static final Component PREFIX =
            LegacyComponentSerializer.legacyAmpersand().deserialize("&7[&6🚂&r&7]&r ");
    private static final String[] TITLES = {
        "THE VOID WHISPERS", "AN ANCIENT ECHO", "BEYOND THE STARS"
    };
    private static final String[] WHISPERS = {
        "A forgotten whisper brushes against the silence.",
        "Something stirs where the light falls quiet.",
        "The silence carries a curious murmur."
    };
    private static final int[] COLORS = {0xd6b5ff, 0xbecbff, 0xe8b8ec};

    private EndText() {}

    static Component notice(String text, NamedTextColor tone) {
        return PREFIX.append(Component.text(text, tone));
    }

    static Component field(String name, String value) {
        return Component.text("  " + name + "  ", NamedTextColor.GRAY)
                .append(Component.text(value, NamedTextColor.WHITE));
    }

    static List<Component> panel(String title) {
        var rows = new ArrayList<Component>();
        rows.add(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_GRAY));
        rows.add(
                PREFIX.append(Component.text("EndRegen", NamedTextColor.GOLD, TextDecoration.BOLD))
                        .append(Component.text("  /  ", NamedTextColor.DARK_GRAY))
                        .append(Component.text(title, NamedTextColor.LIGHT_PURPLE)));
        return rows;
    }

    static Component command(String syntax, String description) {
        return Component.text("  /endregen " + syntax, NamedTextColor.YELLOW)
                .clickEvent(ClickEvent.suggestCommand("/endregen " + syntax))
                .hoverEvent(Component.text("Fill in this command", NamedTextColor.GRAY))
                .append(Component.text("  - " + description, NamedTextColor.GRAY));
    }

    static List<Component> help() {
        var rows = panel("Command guide");
        rows.add(command("list [page]", "Browse registered ships"));
        rows.add(command("info <ship>", "Inspect a ship"));
        rows.add(command("scan", "Discover ships in saved chunks"));
        rows.add(command("next", "View the next reset and candidates"));
        rows.add(command("dryrun [ship]", "Check a reset without changing the world"));
        rows.add(command("reset [ship|random] [--force]", "Request a backed-up reset"));
        rows.add(command("verify <ship>", "Check blocks, loot and frames"));
        rows.add(command("restore <ship> [backup]", "Restore a saved backup"));
        rows.add(command("skip <ship>", "Exclude a ship from resets"));
        rows.add(command("unskip <ship>", "Remove that exclusion"));
        rows.add(command("testmessage [message-id]", "Preview an announcement privately"));
        rows.add(command("solutions", "Export the private solution reference"));
        rows.add(command("reload", "Reload settings and messages"));
        rows.add(
                Component.text(
                        "  Tip: click a command to fill it in; ship IDs accept unique prefixes.",
                        NamedTextColor.DARK_GRAY));
        return rows;
    }

    static String duration(long millis) {
        long seconds = Math.max(0, millis / 1000);
        if (seconds < 1) return "now";
        long days = seconds / 86400, hours = seconds / 3600 % 24, minutes = seconds / 60 % 60;
        var parts = new ArrayList<String>();
        if (days > 0) parts.add(days + "d");
        if (hours > 0) parts.add(hours + "h");
        if (minutes > 0) parts.add(minutes + "m");
        if (parts.isEmpty()) parts.add(seconds + "s");
        return String.join(" ", parts);
    }

    static String ago(long timestamp, long now) {
        if (timestamp == 0) return "Never";
        String time = duration(now - timestamp);
        return time.equals("now") ? "Just now" : time + " ago";
    }

    static String shortId(Ship ship) {
        return ship.id.substring(0, Math.min(8, ship.id.length()));
    }

    static Component shipLink(Ship ship) {
        return Component.text(shortId(ship), NamedTextColor.AQUA)
                .hoverEvent(
                        Component.text(
                                "Ship " + ship.id + "\nClick to inspect", NamedTextColor.GRAY))
                .clickEvent(ClickEvent.suggestCommand("/endregen info " + ship.id));
    }

    static String reason(String reason) {
        return switch (reason) {
            case "players" -> "Players are too close";
            case "player-containers" -> "Player storage is inside the ship";
            case "world-mismatch" -> "This ship belongs to another world";
            default -> reason.replace('-', ' ');
        };
    }

    static Component status(Ship ship) {
        if (ship.skipped) return Component.text("Skipped", NamedTextColor.DARK_GRAY);
        if (ship.state.startsWith("BLOCKED("))
            return Component.text(
                    "Blocked - " + reason(ship.state.substring(8, ship.state.length() - 1)),
                    NamedTextColor.YELLOW);
        if (ship.state.equals("FAILED"))
            return Component.text("Needs attention", NamedTextColor.RED);
        return Component.text("Ready", NamedTextColor.GREEN);
    }

    static List<Component> ships(List<Ship> ships, int page, long now) {
        int pages = Math.max(1, (ships.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page < 1 || page > pages)
            throw new IllegalArgumentException("Choose a page from 1 to " + pages + ".");
        var rows = panel("Ships  " + page + " / " + pages);
        if (ships.isEmpty()) rows.add(field("Registry", "No ships yet. Use /endregen scan."));
        for (int i = (page - 1) * PAGE_SIZE; i < Math.min(page * PAGE_SIZE, ships.size()); i++) {
            Ship ship = ships.get(i);
            rows.add(
                    Component.text("  ◆ ", NamedTextColor.DARK_PURPLE)
                            .append(shipLink(ship))
                            .append(Component.text("  •  ", NamedTextColor.DARK_GRAY))
                            .append(status(ship)));
            rows.add(
                    field(
                            "     Position",
                            ship.x + ", " + ship.y + ", " + ship.z + "  •  " + ship.world));
            rows.add(
                    field(
                            "     History",
                            ship.resetCount + " resets  •  " + ago(ship.lastResetAt, now)));
        }
        if (pages > 1)
            rows.add(
                    command(
                            "list " + (page < pages ? page + 1 : 1),
                            page < pages ? "Next page" : "Back to first page"));
        return rows;
    }

    static List<Component> info(Ship ship, long now) {
        var rows = panel("Ship " + shortId(ship));
        rows.add(
                field("ID", ship.id)
                        .clickEvent(ClickEvent.copyToClipboard(ship.id))
                        .hoverEvent(Component.text("Copy full ship ID", NamedTextColor.GRAY)));
        rows.add(Component.text("  Status  ", NamedTextColor.GRAY).append(status(ship)));
        rows.add(field("World", ship.world));
        rows.add(field("Origin", ship.x + ", " + ship.y + ", " + ship.z));
        rows.add(field("Rotation", ship.rotation.toLowerCase(Locale.ROOT).replace('_', ' ')));
        rows.add(field("Discovered", ago(ship.discoveredAt, now)));
        rows.add(
                field(
                        "Last reset",
                        ago(ship.lastResetAt, now) + "  •  " + ship.resetCount + " total"));
        rows.add(field("Verification", ship.verification));
        if (ship.footprint != null) {
            int[] b = ship.footprint;
            rows.add(
                    field(
                            "Footprint",
                            b[0] + ", " + b[1] + ", " + b[2] + "  →  " + b[3] + ", " + b[4] + ", "
                                    + b[5]));
        }
        for (Ship.Marker marker : ship.markers)
            rows.add(
                    field(
                            marker.type(),
                            marker.x()
                                    + ", "
                                    + marker.y()
                                    + ", "
                                    + marker.z()
                                    + (marker.facing().isEmpty()
                                            ? ""
                                            : "  •  " + marker.facing().toLowerCase(Locale.ROOT))));
        rows.add(command("dryrun " + ship.id, "Preview safely"));
        return rows;
    }

    static List<Component> next(long deadline, long now, boolean enabled, List<Ship> candidates) {
        var rows = panel("The next awakening");
        rows.add(field("Automatic resets", enabled ? "Enabled" : "Paused in config"));
        rows.add(field("Next reset", duration(deadline - now)));
        rows.add(
                field(
                        "Candidates",
                        candidates.size() + " ships; safety is checked before resetting"));
        Component links = Component.text("  Ships  ", NamedTextColor.GRAY);
        for (int i = 0; i < Math.min(6, candidates.size()); i++) {
            if (i > 0) links = links.append(Component.text("  ", NamedTextColor.DARK_GRAY));
            links = links.append(shipLink(candidates.get(i)));
        }
        if (!candidates.isEmpty()) rows.add(links);
        if (candidates.size() > 6)
            rows.add(
                    field(
                            "More",
                            (candidates.size() - 6)
                                    + " additional candidates; use /endregen list"));
        return rows;
    }

    static String cleanFormat(String format) {
        if (format == null
                || format.isBlank()
                || format.contains("🚂")
                || format.toLowerCase(Locale.ROOT).contains("final station")) return DEFAULT_FORMAT;
        return format.contains("{message}") ? format : format + " {message}";
    }

    private static int style(Messages.Entry entry) {
        return Math.floorMod(entry.method().hashCode(), TITLES.length);
    }

    static Component announcement(Messages.Entry entry, String format) {
        int style = style(entry);
        TextColor color = TextColor.color(COLORS[style]);
        Component line = Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━", TextColor.color(0x4d385e));
        String cleaned = cleanFormat(format);
        Component payload =
                Component.text(entry.text(), cleaned.equals(DEFAULT_FORMAT) ? color : null)
                        .clickEvent(ClickEvent.copyToClipboard(entry.text()))
                        .hoverEvent(Component.text("Copy the whisper", NamedTextColor.GRAY));
        Component body =
                LegacyComponentSerializer.legacyAmpersand()
                        .deserialize(cleaned)
                        .replaceText(
                                builder -> builder.matchLiteral("{message}").replacement(payload));
        return Component.newline()
                .append(line)
                .append(Component.newline())
                .append(Component.text("  ✦  ", NamedTextColor.DARK_PURPLE))
                .append(Component.text(TITLES[style], color, TextDecoration.BOLD))
                .append(Component.text("  ✦", NamedTextColor.DARK_PURPLE))
                .append(Component.newline())
                .append(
                        Component.text(
                                "  " + WHISPERS[style],
                                TextColor.color(0x9c8aa9),
                                TextDecoration.ITALIC))
                .append(Component.newline())
                .append(Component.text("  "))
                .append(body)
                .append(Component.newline())
                .append(line);
    }

    static String discord(Messages.Entry entry) {
        int style = style(entry);
        return "✦ **"
                + TITLES[style]
                + "** ✦\n*"
                + WHISPERS[style]
                + "*\n```\n"
                + entry.text().replace("```", "'''")
                + "\n```";
    }
}
