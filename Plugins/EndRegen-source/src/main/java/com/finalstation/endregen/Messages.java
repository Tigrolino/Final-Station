package com.finalstation.endregen;

import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Path;
import java.util.*;
import java.util.random.RandomGenerator;

final class Messages {
    record Entry(String id, String method, String text, String solution, String hint) {}

    final List<Entry> entries;

    Messages(List<Entry> entries) {
        this.entries = List.copyOf(entries);
    }

    static Messages load(Path file) throws Exception {
        var yaml = new YamlConfiguration();
        yaml.load(file.toFile());
        var entries = new ArrayList<Entry>();
        var ids = new HashSet<String>();
        var methods = new HashSet<String>();
        for (var map : yaml.getMapList("messages")) {
            for (String key : List.of("id", "method", "text", "solution", "hint"))
                if (!(map.get(key) instanceof String s) || s.isBlank())
                    throw new IllegalArgumentException("Missing message field " + key);
            var entry =
                    new Entry(
                            (String) map.get("id"),
                            (String) map.get("method"),
                            (String) map.get("text"),
                            (String) map.get("solution"),
                            (String) map.get("hint"));
            if (!ids.add(entry.id)) throw new IllegalArgumentException("Duplicate message id");
            if (!Ciphers.matches(entry.method, entry.text, entry.solution))
                throw new IllegalArgumentException("Invalid cipher " + entry.id);
            if (entry.text.toLowerCase(Locale.ROOT).contains("elytra")
                    || entry.text.contains("```"))
                throw new IllegalArgumentException("Unsafe broadcast text");
            methods.add(entry.method);
            entries.add(entry);
        }
        if (entries.size() < 40 || methods.size() < 25)
            throw new IllegalArgumentException("At least 40 messages and 25 methods required");
        return new Messages(entries);
    }

    /** The catalog shipped in the jar and repository only contains "example-" entries. */
    boolean isExample() {
        return entries.stream().allMatch(e -> e.id().startsWith("example-"));
    }

    Entry preview(RandomGenerator random) {
        return entries.get(random.nextInt(entries.size()));
    }

    Entry choose(Store.State state, RandomGenerator random) {
        if (state.messageBag == null) state.messageBag = new ArrayList<>();
        state.messageBag.removeIf(id -> entries.stream().noneMatch(e -> e.id.equals(id)));
        if (state.messageBag.isEmpty()) {
            var groups = new LinkedHashMap<String, List<Entry>>();
            entries.forEach(e -> groups.computeIfAbsent(e.method, k -> new ArrayList<>()).add(e));
            while (groups.values().stream().anyMatch(g -> !g.isEmpty())) {
                var methods =
                        new ArrayList<>(
                                groups.keySet().stream()
                                        .filter(m -> !groups.get(m).isEmpty())
                                        .toList());
                for (int i = methods.size() - 1; i > 0; i--)
                    Collections.swap(methods, i, random.nextInt(i + 1));
                for (String method : methods) {
                    var group = groups.get(method);
                    state.messageBag.add(group.remove(random.nextInt(group.size())).id);
                }
            }
            if (state.messageBag.size() > 1
                    && entries.stream()
                            .filter(e -> e.id.equals(state.messageBag.getFirst()))
                            .findFirst()
                            .orElseThrow()
                            .method
                            .equals(state.lastMethod)) Collections.swap(state.messageBag, 0, 1);
        }
        String id = state.messageBag.removeFirst();
        Entry result = entries.stream().filter(e -> e.id.equals(id)).findFirst().orElseThrow();
        state.lastMethod = result.method;
        return result;
    }

    String solutions() {
        var text = new StringBuilder("# EndRegen solutions (administrators only)\n\n");
        entries.forEach(
                e ->
                        text.append("## ")
                                .append(e.id)
                                .append("\n\nMethod: ")
                                .append(e.method)
                                .append("\n\n")
                                .append(e.text)
                                .append("\n\nSolution: ")
                                .append(e.solution)
                                .append("\n\nHint: ")
                                .append(e.hint)
                                .append("\n\n"));
        return text.toString();
    }
}
