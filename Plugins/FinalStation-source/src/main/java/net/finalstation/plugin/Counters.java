package net.finalstation.plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Activity counted since the last report, per player. Only numbers: what
 * someone wrote in chat is never stored or sent.
 *
 * Events arrive on different threads (chat and voice packets are async),
 * so every counter is a LongAdder.
 */
final class Counters {

    static final class Player {
        final String name;
        final boolean bedrock;
        final LongAdder playSeconds = new LongAdder();
        final LongAdder messages = new LongAdder();
        final LongAdder voiceGroupSeconds = new LongAdder();
        final LongAdder talkMillis = new LongAdder();
        final LongAdder deaths = new LongAdder();
        final LongAdder mobKills = new LongAdder();
        final LongAdder blocksPlaced = new LongAdder();
        final LongAdder blocksBroken = new LongAdder();

        Player(String name, boolean bedrock) {
            this.name = name;
            this.bedrock = bedrock;
        }

        boolean isEmpty() {
            return playSeconds.sum() == 0 && messages.sum() == 0 && voiceGroupSeconds.sum() == 0
                && talkMillis.sum() == 0 && deaths.sum() == 0 && mobKills.sum() == 0
                && blocksPlaced.sum() == 0 && blocksBroken.sum() == 0;
        }
    }

    private volatile Map<UUID, Player> current = new ConcurrentHashMap<>();

    Player of(UUID uuid, String name, boolean bedrock) {
        return current.computeIfAbsent(uuid, u -> new Player(name, bedrock));
    }

    /** Hands over everything counted so far and starts fresh. */
    Map<UUID, Player> takeAll() {
        Map<UUID, Player> taken = current;
        current = new ConcurrentHashMap<>();
        return taken;
    }
}
