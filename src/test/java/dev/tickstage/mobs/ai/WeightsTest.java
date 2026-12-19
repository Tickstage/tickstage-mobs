package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.Brain.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static dev.tickstage.mobs.ai.Brain.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class WeightsTest {
    private static final UUID TARGET = new UUID(0, 42);
    private static final Policy READY = new Policy(20, 30, 10, 2, 0, 12, true, true);
    private static final Weights OFF = new Weights(0, 0, 0, 0, 0);

    private static Decision choose(double distance, Policy policy, Weights weights) {
        return new Brain().step(1, 0, List.of(new Seen(TARGET, distance, true)), policy, weights);
    }

    @Test void defaultProducesLegacyTraceAndWeightFlipsPreference() {
        var legacy = new Brain().step(1, 0, List.of(new Seen(TARGET, 1, true)), READY);
        assertEquals(CAST, legacy.action());
        assertEquals(legacy, choose(1, READY, Weights.DEFAULT));
        var preferred = choose(1, READY, new Weights(2, 1, 1, 1, 1));
        assertEquals(MELEE, preferred.action());
        assertTrue(preferred.trace().contains(new Score(MELEE, 1.8, "melee_ready*2.0")));
        assertEquals(WAIT, choose(1, READY, new Weights(1, 1, 1, 1, 10)).action());
    }

    @Test void disabledCastDoesNotHoldPositionInsideItsRange() {
        var disabled = new Weights(1, 0, 1, 1, 1);
        for (boolean ready : new boolean[]{true, false}) {
            var ranged = new Policy(20, 30, 10, 2, 4, 12, true, ready);
            var choice = choose(7, ranged, disabled);
            assertEquals(APPROACH, choice.action());
            assertTrue(choice.trace().contains(new Score(CAST, 0, "disabled")));
        }
        assertEquals(MELEE, choose(1, READY, disabled).action());
    }

    @Test void zeroScoresNeverPromoteARejectedCandidate() {
        var choice = choose(1, READY, OFF);
        assertEquals(WAIT, choice.action());
        assertTrue(choice.trace().stream().allMatch(score -> score.value() == 0 && score.reason().equals("disabled")));
        var cooldown = new Policy(20, 30, 10, 2, 0, 12, false, false);
        var attacks = new Weights(10, 10, 0, 0, 0);
        assertEquals(WAIT, choose(1, cooldown, attacks).action());
        assertEquals(WAIT, choose(16, READY, attacks).action());
    }

    @Test void keepDistanceRemainsAnIndependentMovementConstraint() {
        var close = new Policy(20, 30, 10, 2, 5, 12, true, true);
        assertEquals(RETREAT, choose(3, close, Weights.DEFAULT).action());
        assertEquals(CAST, choose(3, close, new Weights(1, 1, 10, 0.5, 1)).action());
        assertEquals(WAIT, choose(3, close, new Weights(1, 0, 10, 0, 0)).action());
    }

    @Test void weightsDoNotOverrideOcclusionOrLeash() {
        var brain = new Brain();
        var seen = List.of(new Seen(TARGET, 1, true));
        brain.step(1, 0, seen, READY, OFF);
        assertEquals(WAIT, brain.step(2, 0, List.of(new Seen(TARGET, 1, false)), READY,
                new Weights(10, 10, 10, 10, 0)).action());
        assertEquals(RETURN_HOME, brain.step(3, 31, seen, READY, OFF).action());
    }

    @Test void acceptsOnlyBoundedFiniteNumbers() {
        for (double n : new double[]{-0.01, 10.01, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new Weights(n, 1, 1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Weights(1, n, 1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Weights(1, 1, n, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Weights(1, 1, 1, n, 1));
            assertThrows(IllegalArgumentException.class, () -> new Weights(1, 1, 1, 1, n));
        }
    }
}
