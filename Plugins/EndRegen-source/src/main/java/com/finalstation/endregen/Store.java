package com.finalstation.endregen;

import com.google.gson.*;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class Store {
    static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    final Path folder;

    Store(Path folder) {
        this.folder = folder;
    }

    static class Registry {
        List<Ship> ships = new ArrayList<>();
    }

    static class State {
        long nextResetAtEpochMillis;
        List<String> messageBag = new ArrayList<>();
        String lastMethod = "";
    }

    record Journal(
            String shipId,
            String phase,
            String backupFile,
            boolean manualRestore,
            long previousLastResetAt,
            long previousResetCount,
            long previousNext) {
        Journal(String shipId, String phase, String backupFile, boolean manualRestore) {
            this(shipId, phase, backupFile, manualRestore, 0, 0, 0);
        }
    }

    synchronized <T> T read(String name, Class<T> type, T fallback) throws IOException {
        Path path = folder.resolve(name);
        if (!Files.exists(path)) return fallback;
        try {
            return decode(Files.readString(path), type);
        } catch (Exception e) {
            Path backup = folder.resolve(name + ".bak");
            if (Files.exists(backup)) {
                try {
                    return decode(Files.readString(backup), type);
                } catch (Exception invalidBackup) {
                    e.addSuppressed(invalidBackup);
                }
            }
            throw new IOException("Cannot read " + name + " or its backup", e);
        }
    }

    private <T> T decode(String json, Class<T> type) throws IOException {
        T value = JSON.fromJson(json, type);
        if (value == null) throw new IOException("Null JSON document");
        return value;
    }

    synchronized void write(String name, Object object) throws IOException {
        atomic(
                folder.resolve(name),
                (JSON.toJson(object) + "\n").getBytes(StandardCharsets.UTF_8),
                true);
    }

    static void atomic(Path path, byte[] bytes, boolean backup) throws IOException {
        Files.createDirectories(path.getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.write(temp, bytes);
        try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
        if (backup && Files.exists(path))
            Files.copy(
                    path,
                    path.resolveSibling(path.getFileName() + ".bak"),
                    StandardCopyOption.REPLACE_EXISTING);
        try {
            Files.move(
                    temp,
                    path,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    synchronized void deleteJournal() throws IOException {
        Files.deleteIfExists(folder.resolve("resetting.json"));
        Files.deleteIfExists(folder.resolve("resetting.json.bak"));
    }
}
