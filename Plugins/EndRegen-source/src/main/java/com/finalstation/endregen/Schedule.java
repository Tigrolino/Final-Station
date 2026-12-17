package com.finalstation.endregen;

import java.util.*;
import java.util.random.RandomGenerator;

final class Schedule {
    private Schedule() {}

    static long startupDeadline(long now, long stored, int catchUpSeconds) {
        return stored <= now ? Math.addExact(now, catchUpSeconds * 1000L) : stored;
    }

    static long next(long now, double minHours, double maxHours, RandomGenerator random) {
        long min = Math.round(minHours * 3_600_000), max = Math.round(maxHours * 3_600_000);
        if (min <= 0 || max < min || max > 365L * 86_400_000)
            throw new IllegalArgumentException("Invalid interval");
        return Math.addExact(now, min == max ? min : random.nextLong(min, max + 1));
    }

    static boolean eligible(Ship ship, long now, double gapDays) {
        return !ship.skipped
                && !ship.state.equals("FAILED")
                && (ship.lastResetAt == 0 || now - ship.lastResetAt >= gapDays * 86_400_000);
    }

    static <T> T weighted(
            List<T> values, java.util.function.ToDoubleFunction<T> weight, RandomGenerator random) {
        if (values.isEmpty()) return null;
        double total = values.stream().mapToDouble(weight).sum();
        if (!Double.isFinite(total) || total <= 0)
            throw new IllegalArgumentException("Invalid weights");
        double choice = random.nextDouble(total);
        for (T value : values) {
            choice -= weight.applyAsDouble(value);
            if (choice < 0) return value;
        }
        return values.getLast();
    }
}
