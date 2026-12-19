package dev.tickstage.mobs.ai;

import java.util.List;

/** Short-range 3D velocities in blocks/tick. The host checks the swept volume before moving. */
public final class Steering {
    private static final int HORIZON = 5;
    private static final double DIAGONAL = Math.sqrt(0.5);

    private Steering() {}

    public record Vector(double x, double y, double z) {
        private Vector scaled(double factor) {
            return new Vector(x * factor, y * factor, z * factor);
        }

        private Vector diagonal(Vector other) {
            return new Vector((x + other.x) * DIAGONAL, (y + other.y) * DIAGONAL,
                    (z + other.z) * DIAGONAL);
        }
    }

    /**
     * Try the direct velocity first, then four 45-degree detours, then four pure sidesteps.
     * Limit the travel in one decision interval to the remaining distance. Empty means stop.
     */
    public static List<Vector> candidates(Vector delta, double speed) {
        if (delta == null || !Double.isFinite(speed) || speed <= 0) return List.of();
        double horizontal = Math.hypot(delta.x, delta.z);
        double distance = Math.hypot(horizontal, delta.y);
        if (!Double.isFinite(distance) || distance == 0) return List.of();
        double step = Math.min(speed, distance / HORIZON);
        if (step == 0) return List.of();

        // Choose a stable eastward tangent at the poles. There both sidestep axes are horizontal.
        double east = horizontal == 0 ? 1 : delta.z / horizontal;
        double south = horizontal == 0 ? 0 : -delta.x / horizontal;
        double pitch = delta.y / distance;
        Vector forward = new Vector(delta.x / distance, pitch, delta.z / distance).scaled(step);
        Vector right = new Vector(east, 0, south).scaled(step);
        Vector up = new Vector(pitch * south, horizontal / distance, -pitch * east).scaled(step);
        Vector left = right.scaled(-1);
        Vector down = up.scaled(-1);
        return List.of(forward, forward.diagonal(up), forward.diagonal(right), forward.diagonal(left),
                forward.diagonal(down), right, left, up, down);
    }
}
