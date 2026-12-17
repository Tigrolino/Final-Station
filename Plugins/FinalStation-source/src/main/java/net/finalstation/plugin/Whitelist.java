package net.finalstation.plugin;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Who may join, as the bot last said. Saved to disk so the server keeps
 * enforcing it while the bot is unreachable. Until the bot has answered once,
 * nobody is blocked (so a fresh install can't lock everyone out).
 */
final class Whitelist {
    private final Path file;
    private volatile boolean known = false;
    private volatile boolean enforce = false;
    private volatile String kickMessage = "This is the Final Station SMP. Apply in our Discord to play here!";
    private volatile Set<String> javaNames = Set.of();
    private volatile Set<String> javaUuids = Set.of();
    private volatile Set<String> bedrockNames = Set.of();

    Whitelist(Path file) {
        this.file = file;
    }

    void load() {
        try {
            if (Files.exists(file)) apply(new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class), false);
        } catch (Exception ignored) {
            // A broken cache just means waiting for the bot.
        }
    }

    /** Returns false when the update was ignored because it would lock everyone out. */
    boolean update(JsonObject json) {
        return apply(json, true);
    }

    private boolean apply(JsonObject json, boolean save) {
        if (json == null) return false;
        Set<String> names = new HashSet<>();
        Set<String> uuids = new HashSet<>();
        Set<String> bedrock = new HashSet<>();
        for (JsonElement e : array(json, "java")) {
            JsonObject o = e.getAsJsonObject();
            boolean hasUuid = o.has("uuid") && !o.get("uuid").isJsonNull() && !o.get("uuid").getAsString().isBlank();
            // A known UUID is the only key for that member, so a renamed account's old name can't be reused.
            if (hasUuid) uuids.add(o.get("uuid").getAsString().toLowerCase(Locale.ROOT).replace("-", ""));
            else if (o.has("name") && !o.get("name").isJsonNull()) names.add(o.get("name").getAsString().toLowerCase(Locale.ROOT));
        }
        for (JsonElement e : array(json, "bedrock")) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("name") && !o.get("name").isJsonNull()) bedrock.add(o.get("name").getAsString().toLowerCase(Locale.ROOT));
        }
        boolean wantsEnforce = json.has("enforce") && json.get("enforce").getAsBoolean();
        if (wantsEnforce && names.isEmpty() && uuids.isEmpty() && bedrock.isEmpty()) {
            // An empty list while enforcing is almost certainly a bot-side problem: keep the last good list.
            return false;
        }
        javaNames = names;
        javaUuids = uuids;
        bedrockNames = bedrock;
        enforce = wantsEnforce;
        if (json.has("kickMessage")) kickMessage = json.get("kickMessage").getAsString();
        known = true;
        if (save) {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, json.toString(), StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // Not fatal: the list is still used from memory.
            }
        }
        return true;
    }

    private static JsonArray array(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonArray() ? json.getAsJsonArray(key) : new JsonArray();
    }

    boolean enforcing() {
        return known && enforce;
    }

    String kickMessage() {
        return kickMessage;
    }

    int size() {
        return javaNames.size() + javaUuids.size() + bedrockNames.size();
    }

    /** Bedrock players: match the gamertag (without the Floodgate prefix). */
    boolean allows(UUID uuid, String name, boolean bedrock, String bedrockPrefix) {
        if (!enforcing()) return true;
        String lower = name.toLowerCase(Locale.ROOT);
        if (bedrock) {
            String tag = lower.startsWith(bedrockPrefix) ? lower.substring(bedrockPrefix.length()) : lower;
            return bedrockNames.contains(tag) || bedrockNames.contains(lower);
        }
        String id = uuid.toString().replace("-", "");
        return javaUuids.contains(id) || javaNames.contains(lower);
    }
}
