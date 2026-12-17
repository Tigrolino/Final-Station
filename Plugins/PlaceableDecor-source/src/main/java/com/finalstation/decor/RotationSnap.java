package com.finalstation.decor;

final class RotationSnap {
    private RotationSnap() {}

    static int directions(Object value) {
        if (!(value instanceof Number n) || n.doubleValue() != n.intValue())
            throw new IllegalArgumentException("rotation-snap must be 0, 4, 8, 16 or 32");
        int count = n.intValue();
        if (count != 0 && count != 4 && count != 8 && count != 16 && count != 32)
            throw new IllegalArgumentException("rotation-snap must be 0, 4, 8, 16 or 32");
        return count;
    }

    static float yaw(double facing, double offset, int directions, boolean bypass) {
        double yaw = facing + offset;
        if (!Double.isFinite(yaw)) throw new IllegalArgumentException("Non-finite yaw");
        if (directions == 0 || bypass) return (float) yaw;
        double normalized = (yaw % 360 + 360) % 360;
        double step = 360.0 / directions;
        return (float) ((Math.floor(normalized / step + .5) * step) % 360);
    }
}
