package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.Brain.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.tickstage.mobs.ai.Brain.Action.*;
import static dev.tickstage.mobs.ai.Brain.State.*;
import static org.junit.jupiter.api.Assertions.*;

class BrainTest {
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final Policy BASIC = new Policy(12, 30, 20, 2, 0, 0, true, false, 0, 1.25);
    private final Brain brain = new Brain(0);

    private Decision see(long tick, double distance, Policy policy) {
        return brain.step(tick, 0, List.of(new Seen(A, distance, true)), policy);
    }

    @Test void visionAndAggroAreRequiredEvenAfterDamage() {
        assertEquals(WAIT, see(1, 13, BASIC).action());
        brain.damage(1, A, 1);
        assertNull(brain.step(2, 0, List.of(new Seen(A, 13, false)), BASIC).target());
        assertEquals(APPROACH, see(3, 13, BASIC).action());
        assertEquals(COMBAT, brain.state());
        assertEquals(MELEE, see(4, 2, BASIC).action());
    }

    @Test void stableOrderAndMarginAvoidTargetFlapping() {
        var a = new Seen(A, 4, true);
        var b = new Seen(B, 4, true);
        assertEquals(A, brain.step(0, 0, List.of(b, a), BASIC).target());
        brain.damage(1, A, 8);
        brain.damage(1, B, 9);
        assertEquals(A, brain.step(1, 0, List.of(b, a), BASIC).target());
        brain.damage(2, B, 2);
        assertEquals(B, brain.step(2, 0, List.of(a, b), BASIC).target());
        assertEquals(A, brain.step(3, 0, List.of(a), BASIC).target());
    }

    @Test void occlusionWaitsWithoutAttackingThenBreaksCombat() {
        see(10, 1, BASIC);
        var hidden = List.of(new Seen(A, 1, false));
        assertEquals(WAIT, brain.step(29, 6, hidden, BASIC).action());
        assertEquals(A, brain.target());
        assertEquals(RETURN_HOME, brain.step(30, 6, hidden, BASIC).action());
        assertNull(brain.target());
        assertEquals(RETURNING, brain.state());
        brain.damage(31, B, 20);
        assertTrue(brain.threat().isEmpty());
        assertEquals(RETURN_HOME, brain.step(31, 4, List.of(new Seen(B, 1, true)), BASIC).action());
        assertEquals(WAIT, brain.step(32, 1, List.of(), BASIC).action());
        assertEquals(IDLE, brain.state());
    }

    @Test void losingTargetAtHomeAndLeashingBothClearThreat() {
        brain.damage(1, A, 100);
        see(1, 1, BASIC);
        brain.step(2, 0, List.of(), BASIC);
        assertEquals(IDLE, brain.state());
        assertTrue(brain.threat().isEmpty());
        var actors = List.of(new Seen(A, 1, true));
        brain.step(3, 29, actors, BASIC);
        assertEquals(RETURN_HOME, brain.step(4, 31, actors, BASIC).action());
    }

    @Test void decayUsesElapsedTicksAndSnapshotIsIndependent() {
        var policy = new Policy(12, 30, 20, 2, 0, 0, true, false, 0.75, 1.25);
        see(0, 2, policy);
        brain.damage(0, A, 12);
        var snapshot = brain.threat();
        brain.damage(10, B, 2);
        see(20, 2, policy);
        assertEquals(3, brain.threat().get(A), 1e-10);
        assertEquals(1, brain.threat().get(B), 1e-10);
        assertEquals(Map.of(A, 12.0), snapshot);
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        brain.reset();
        assertNull(brain.target());
        assertTrue(brain.threat().isEmpty());
    }

    @Test void deathAndRemovalAreTerminalEvenWhenCallbacksArriveLate() {
        see(1, 1, BASIC);
        brain.die();
        brain.reset();
        assertEquals(DEAD, brain.state());
        brain.damage(2, B, 123);
        assertEquals(WAIT, see(3, 1, BASIC).action());
        assertTrue(brain.threat().isEmpty());
        assertNull(brain.target());
        brain.remove();
        brain.die();
        assertEquals(REMOVED, brain.state());
    }

    @Test void rangedPolicyHoldsItsDistanceAndExplainsRejectedChoices() {
        var ranged = new Policy(18, 30, 20, 2, 5, 10, true, true);
        var cooldown = new Policy(18, 30, 20, 2, 5, 10, true, false);
        assertEquals(APPROACH, see(0, 12, ranged).action());
        assertEquals(CAST, see(1, 10, ranged).action());
        assertEquals(RETREAT, see(2, 4, ranged).action());
        var paused = see(3, 7, cooldown);
        assertEquals(WAIT, paused.action());
        assertTrue(paused.trace().contains(new Score(CAST, 0, "unavailable")));
        assertThrows(UnsupportedOperationException.class, paused.trace()::clear);
    }

    @Test void malformedInputsCannotPolluteState() {
        assertThrows(IllegalArgumentException.class, () -> new Brain(1.01));
        assertThrows(IllegalArgumentException.class, () -> new Seen(A, Double.NaN, true));
        assertThrows(IllegalArgumentException.class, () -> brain.damage(10, A, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> brain.damage(0, A, -1));
        brain.damage(0, A, 0);
        assertTrue(brain.threat().isEmpty());
        see(2, 4, BASIC);
        assertThrows(IllegalArgumentException.class, () -> see(1, 4, BASIC));
    }
}
