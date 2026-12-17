package com.finalstation.endregen;

import org.bukkit.Chunk;
import org.bukkit.World;

import java.lang.reflect.*;
import java.util.Collection;
import java.util.concurrent.Callable;

/** Paper 26.3 adapter: snapshot on the tick thread, wait/fsync only on the storage executor. */
final class NativeDurability {
    private final Method handle, scheduler, getHolder, save, flush, fsync;
    private final Field manager;

    NativeDurability() throws ReflectiveOperationException {
        Class<?> level = Class.forName("net.minecraft.server.level.ServerLevel");
        handle = Class.forName("org.bukkit.craftbukkit.CraftWorld").getMethod("getHandle");
        scheduler = level.getMethod("moonrise$getChunkTaskScheduler");
        manager = scheduler.getReturnType().getField("chunkHolderManager");
        getHolder = manager.getType().getMethod("getChunkHolder", int.class, int.class);
        save = getHolder.getReturnType().getMethod("save", boolean.class);
        Class<?> io =
                Class.forName(
                        "ca.spottedleaf.moonrise.patches.chunk_system.io.MoonriseRegionFileIO");
        flush = io.getMethod("flush", level);
        fsync = io.getMethod("flushRegionStorages", level);
    }

    Callable<Void> queue(World world, Collection<Chunk> chunks)
            throws ReflectiveOperationException {
        Object level = handle.invoke(world), holders = manager.get(scheduler.invoke(level));
        for (Chunk chunk : chunks) {
            Object holder = getHolder.invoke(holders, chunk.getX(), chunk.getZ());
            if (holder == null)
                throw new IllegalStateException("Ticketed chunk holder disappeared");
            save.invoke(holder, false);
        }
        return () -> {
            flush.invoke(null, level);
            fsync.invoke(null, level);
            return null;
        };
    }
}
