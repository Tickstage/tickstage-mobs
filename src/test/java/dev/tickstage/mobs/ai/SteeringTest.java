package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.Steering.Vector;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SteeringTest {
    private static final double EPS = 1e-12;

    private static double length(Vector v) {
        return Math.hypot(Math.hypot(v.x(), v.z()), v.y());
    }

    private static double dot(Vector a, Vector b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    @Test void stationaryAndInvalidInputsStop() {
        assertTrue(Steering.candidates(new Vector(0, 0, 0), .2).isEmpty());
        for (double speed : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
            assertTrue(Steering.candidates(new Vector(1, 0, 0), speed).isEmpty());
        assertTrue(Steering.candidates(null, 1).isEmpty());
        assertTrue(Steering.candidates(new Vector(Double.NaN, 2, 1), 1).isEmpty());
        assertTrue(Steering.candidates(new Vector(1, Double.NEGATIVE_INFINITY, 0), 1).isEmpty());
    }

    @Test void directVelocitySlowsContinuouslyWithoutOvershoot() {
        for (double range : new double[] {1e-9, .1, .99, 1, 1.01, 30}) {
            var delta = new Vector(.6 * range, -.8 * range, 0);
            Vector first = Steering.candidates(delta, .2).getFirst();
            double expected = Math.min(range / 5, .2);
            assertEquals(expected * .6, first.x(), EPS);
            assertEquals(expected * -.8, first.y(), EPS);
            assertEquals(0, first.z(), EPS);
            assertTrue(5 * length(first) <= range + EPS);
        }
    }

    @Test void verticalTargetOffersFourPureHorizontalEscapes() {
        for (double y : new double[]{-8, 8}) {
            var candidates = Steering.candidates(new Vector(0, y, 0), .5);
            assertEquals(Math.copySign(.5, y), candidates.getFirst().y(), EPS);
            var escapes = candidates.stream().filter(v -> v.y() == 0).toList();
            assertEquals(4, escapes.size());
            assertTrue(escapes.stream().anyMatch(v -> v.x() > 0));
            assertTrue(escapes.stream().anyMatch(v -> v.x() < 0));
            assertTrue(escapes.stream().anyMatch(v -> v.z() > 0));
            assertTrue(escapes.stream().anyMatch(v -> v.z() < 0));
        }
    }

    @Test void horizontalFlightOffersClimbDiveAndBothLateralDetours() {
        var choices = Steering.candidates(new Vector(0, 0, -10), .5);
        assertTrue(choices.stream().anyMatch(v -> v.z() < 0 && v.y() > 0));
        assertTrue(choices.stream().anyMatch(v -> v.z() < 0 && v.y() < 0));
        assertTrue(choices.stream().anyMatch(v -> v.z() < 0 && v.x() > 0));
        assertTrue(choices.stream().anyMatch(v -> v.z() < 0 && v.x() < 0));
    }

    @Test void finiteUniqueAndBoundedForObliqueAndNearVerticalPaths() {
        for (var delta : List.of(new Vector(-2, 3, -4), new Vector(-.001, .01, .003),
                new Vector(1e-14, -5, 1e-13), new Vector(2, 0, 2))) {
            var candidates = Steering.candidates(delta, .6);
            assertEquals(9, candidates.size());
            assertEquals(9, new HashSet<>(candidates).size());
            double step = Math.min(.6, length(delta) / 5);
            double progress = step * length(delta);
            assertEquals(progress, dot(candidates.getFirst(), delta), EPS);
            for (Vector v : candidates) {
                assertEquals(step, length(v), EPS);
                assertTrue(dot(v, delta) >= -EPS);
                assertTrue(dot(v, delta) <= progress + EPS);
            }
            assertEquals(candidates, Steering.candidates(delta, .6));
        }
    }
}
