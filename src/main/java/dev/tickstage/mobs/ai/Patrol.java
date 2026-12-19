package dev.tickstage.mobs.ai;

/** One actor's cyclic patrol. The host checks arrival against index() before each decision. */
public final class Patrol {
    private static final int TIMEOUT = 200;
    private int index;
    private long started = -1;
    private long arrivedAt = -1;
    private long lastTick = -1;

    public int index() { return index; }

    public void reset() {
        index = 0;
        started = arrivedAt = lastTick = -1;
    }

    /** Returns a destination index, or -1 while resting or without a route. */
    public int step(long tick, int size, boolean arrived, int pauseTicks) {
        if (tick < 0 || tick < lastTick || size < 0 || pauseTicks < 0)
            throw new IllegalArgumentException("Expected monotonic ticks, nonnegative route size and pause");
        if (size == 0) {
            reset();
            return -1;
        }
        if (index >= size) {
            reset();
            arrived = false;
        }
        if (tick == lastTick) return arrivedAt < 0 ? index : -1;
        lastTick = tick;
        if (started < 0) started = tick;
        if (arrived && arrivedAt < 0) arrivedAt = tick;
        if (arrivedAt >= 0) {
            if (tick - arrivedAt < pauseTicks) return -1;
        } else if (tick - started < TIMEOUT) {
            return index;
        }
        index = (index + 1) % size;
        started = tick;
        arrivedAt = -1;
        return index;
    }

    /** Minecraft yaw in degrees: 0 faces +Z and +90 faces -X. Visibility and range are host checks. */
    public static boolean detects(double yaw, double dx, double dz, double distance, double fov, double hearing) {
        if (!Double.isFinite(yaw) || !Double.isFinite(dx) || !Double.isFinite(dz)
                || !Double.isFinite(distance) || distance < 0 || !Double.isFinite(fov)
                || fov < 0 || fov > 360 || !Double.isFinite(hearing) || hearing < 0) return false;
        if (distance <= hearing || fov == 360 || (dx == 0 && dz == 0)) return true;
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        double difference = Math.IEEEremainder(bearing - yaw % 360, 360);
        return Math.abs(difference) <= fov / 2 + 1e-10;
    }
}
