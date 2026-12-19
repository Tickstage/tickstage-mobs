package dev.tickstage.mobs.ai;

import java.util.List;

/** Horizontal waypoints only. The host must validate terrain, leash and navigation. */
public final class TacticalMotion {
    public record Point(double x, double z) {}

    private TacticalMotion() {}

    /** Clockwise on a north-up map (+X east, +Z south). Direction reversal belongs to the host. */
    public static List<Point> strafe(Point self, Point target, double radius, boolean clockwise) {
        if (!Double.isFinite(radius) || radius <= 0) return List.of();
        Frame frame = frame(self, target);
        if (frame == null) return List.of();
        double d = frame.distance();
        if (d == 0) return retreat(self, target);
        double step = Math.clamp(d, 2, 2.5);
        // Damp changes in radius. Correct for chord length so orbiting doesn't spiral outward.
        double next = Math.max(2, d + Math.clamp((radius - d) * 0.65, -1.3, 1.3));
        double delta = next - d;
        double radial = delta + (delta - step) * (delta + step) / (2 * d);
        double fraction = Math.clamp(radial / step, -0.72, 0.72);
        double side = clockwise ? 1 : -1;
        return List.of(frame.arc(step, fraction, side),
                frame.arc(step, fraction + 0.24, side),
                frame.arc(step, fraction - 0.24, side));
    }

    /** Prefer straight back, then diagonals, then sidesteps that still increase separation. */
    public static List<Point> retreat(Point self, Point target) {
        Frame frame = frame(self, target);
        if (frame == null) return List.of();
        return List.of(frame.move(2.5, 0), frame.move(2, 1.5), frame.move(2, -1.5),
                frame.move(0, 2.5), frame.move(0, -2.5));
    }

    private static Frame frame(Point self, Point target) {
        if (self == null || target == null) return null;
        double dx = self.x() - target.x();
        double dz = self.z() - target.z();
        double d = Math.hypot(dx, dz);
        if (!Double.isFinite(d)) return null;
        // No direction at overlap. Choose a deterministic eastward escape.
        return d == 0 ? new Frame(self, 0, 1, 0) : new Frame(self, d, dx / d, dz / d);
    }

    /** Unit basis formed by the outward radius and its clockwise perpendicular. */
    private record Frame(Point position, double distance, double x, double z) {
        Point move(double outward, double lateral) {
            return new Point(position.x() + outward * x - lateral * z,
                    position.z() + outward * z + lateral * x);
        }

        Point arc(double step, double fraction, double side) {
            return move(step * fraction, side * step * Math.sqrt(1 - fraction * fraction));
        }
    }
}
