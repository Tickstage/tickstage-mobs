package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.TacticalMotion.Point;
import org.junit.jupiter.api.Test;

import static dev.tickstage.mobs.ai.TacticalMotion.*;
import static org.junit.jupiter.api.Assertions.*;

class TacticalMotionTest {
    private static final Point ORIGIN = new Point(0, 0);
    private static final double EPS = 1e-8;

    private static double distance(Point a, Point b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    @Test void bothDirectionsPreserveRadiusOverRepeatedSteps() {
        var center = new Point(-12, 45);
        for (double radius : new double[]{2, 2.4, 5, 30}) {
            for (boolean clockwise : new boolean[]{true, false}) {
                var self = new Point(center.x() + radius, center.z());
                for (int i = 0; i < 100; i++) {
                    var options = strafe(self, center, radius, clockwise);
                    assertEquals(3, options.stream().distinct().count());
                    for (Point next : options) {
                        double cross = (self.x() - center.x()) * (next.z() - center.z())
                                - (self.z() - center.z()) * (next.x() - center.x());
                        assertTrue(clockwise ? cross > 0 : cross < 0);
                        double step = distance(self, next);
                        assertTrue(step >= 2 - EPS && step <= 2.5 + EPS);
                    }
                    self = options.getFirst();
                    assertEquals(radius, distance(self, center), EPS);
                }
            }
        }
    }

    @Test void primaryConvergesFromInsideAndOutsideWithoutOvershoot() {
        for (double start : new double[]{0.1, 1, 2, 4.9, 5.1, 8, 35}) {
            Point self = new Point(0, start);
            for (int i = 0; i < 80; i++) {
                Point next = strafe(self, ORIGIN, 5, true).getFirst();
                double before = distance(self, ORIGIN) - 5;
                double after = distance(next, ORIGIN) - 5;
                assertTrue(Math.abs(after) <= Math.abs(before) + EPS);
                assertTrue(before * after >= -EPS);
                self = next;
            }
            assertEquals(5, distance(self, ORIGIN), EPS);
        }
    }

    @Test void retreatProvidesSymmetricEscapeOptions() {
        var self = new Point(-3, -4);
        var options = retreat(self, ORIGIN);
        assertEquals(5, options.stream().distinct().count());
        assertEquals(new Point(-4.5, -6), options.getFirst());
        for (Point next : options) {
            assertEquals(2.5, distance(self, next), EPS);
            assertTrue(distance(next, ORIGIN) > 5);
        }
        assertEquals(distance(options.get(1), ORIGIN), distance(options.get(2), ORIGIN), EPS);
        assertEquals(distance(options.get(3), ORIGIN), distance(options.get(4), ORIGIN), EPS);
    }

    @Test void overlapHasAStableEscapeAndInvalidInputsHaveNone() {
        assertEquals(new Point(2.5, 0), retreat(ORIGIN, ORIGIN).getFirst());
        assertEquals(retreat(ORIGIN, ORIGIN), strafe(ORIGIN, ORIGIN, 4, false));
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertTrue(strafe(new Point(invalid, 2), ORIGIN, 5, true).isEmpty());
            assertTrue(retreat(ORIGIN, new Point(3, invalid)).isEmpty());
            assertTrue(strafe(ORIGIN, ORIGIN, invalid, false).isEmpty());
        }
        assertTrue(strafe(ORIGIN, ORIGIN, 0, true).isEmpty());
        assertTrue(retreat(new Point(-Double.MAX_VALUE, 0), new Point(Double.MAX_VALUE, 0)).isEmpty());
    }
}
