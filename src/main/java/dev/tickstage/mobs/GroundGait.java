package dev.tickstage.mobs;

/** Keep a walking cycle through a brief pause at the edge of melee reach. */
final class GroundGait {
    // The previous start threshold was about 0.11 blocks per five-tick decision.
    private static final double START_SPEED = .022, KEEP_SPEED = .012;
    private static final int STOP_TICKS = 6;
    private long sampled = -1, moved;
    private double x, z;
    private boolean walking;

    boolean walking() { return walking; }

    boolean sample(long tick, double x, double z) {
        if (tick == sampled) return walking;
        if (sampled >= 0) {
            double dx = x - this.x, dz = z - this.z;
            double threshold = (walking ? KEEP_SPEED : START_SPEED) * (tick - sampled);
            if (dx * dx + dz * dz >= threshold * threshold) {
                moved = tick;
                walking = true;
            } else if (tick - moved >= STOP_TICKS) {
                walking = false;
            }
        }
        sampled = tick;
        this.x = x;
        this.z = z;
        return walking;
    }
}
