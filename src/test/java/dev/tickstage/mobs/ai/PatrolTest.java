package dev.tickstage.mobs.ai;

import org.junit.jupiter.api.Test;
import static dev.tickstage.mobs.ai.Patrol.detects;
import static org.junit.jupiter.api.Assertions.*;

class PatrolTest {
    private final Patrol patrol = new Patrol();

    @Test void cyclicRoutePausesFromFirstArrivalUntilDeadline() {
        assertEquals(0, patrol.index());
        assertEquals(0, patrol.step(800, 2, false, 10));
        assertEquals(-1, patrol.step(850, 2, true, 10));
        assertEquals(-1, patrol.step(859, 2, true, 10));
        assertEquals(0, patrol.index());
        assertEquals(1, patrol.step(860, 2, true, 10));
        assertEquals(1, patrol.step(870, 2, false, 10));
        assertEquals(-1, patrol.step(881, 2, true, 10));
        assertEquals(0, patrol.step(900, 2, true, 10));
    }

    @Test void staleArrivalIsNotConsumedTwiceInOneTick() {
        assertEquals(1, patrol.step(0, 3, true, 0));
        assertEquals(1, patrol.step(0, 3, true, 0));
        assertEquals(2, patrol.step(1, 3, true, 0));
        assertEquals(0, patrol.step(2, 3, true, 0));
    }

    @Test void unreachablePointSkippedAfterTwoHundredTicksWithoutCatchUpBurst() {
        assertEquals(0, patrol.step(2000, 3, false, 50));
        assertEquals(0, patrol.step(2199, 3, false, 50));
        assertEquals(1, patrol.step(2200, 3, false, 50));
        assertEquals(2, patrol.step(3000, 3, false, 50));
        assertEquals(2, patrol.step(3199, 3, false, 50));
        assertEquals(0, patrol.step(3200, 3, false, 50));
    }

    @Test void arrivedPointCannotTimeOutWhileResting() {
        assertEquals(0, patrol.step(0, 2, false, 500));
        assertEquals(-1, patrol.step(200, 2, true, 500));
        assertEquals(-1, patrol.step(699, 2, false, 500));
        assertEquals(1, patrol.step(700, 2, true, 500));
    }

    @Test void resetAndEmptyOrShorterRoutesRemainInBounds() {
        assertEquals(1, patrol.step(1, 4, true, 0));
        assertEquals(0, patrol.step(2, 1, false, 0));
        assertEquals(0, patrol.step(3, 1, true, 0));
        assertEquals(-1, patrol.step(4, 0, false, 0));
        assertEquals(-1, patrol.step(5, 3, true, 20));
        patrol.reset();
        assertEquals(0, patrol.step(1000, 3, false, 20));
        assertThrows(IllegalArgumentException.class, () -> patrol.step(999, 3, false, 20));
    }

    @Test void highTicksDoNotOverflow() {
        assertEquals(0, patrol.step(Long.MAX_VALUE - 1, 2, false, 10));
        assertEquals(0, patrol.step(Long.MAX_VALUE, 2, false, 10));
    }

    @Test void yawCardinalsAndConeBoundary() {
        assertTrue(detects(0, 0, 10, 10, 10, 0));
        assertTrue(detects(90, -10, 0, 10, 10, 0));
        assertFalse(detects(90, 10, 0, 10, 10, 0));
        assertTrue(detects(-90, 10, 0, 10, 10, 0));
        assertTrue(detects(180, 0, -10, 10, 10, 0));
        assertTrue(detects(0, 1, 1, 2, 90, 0));
        assertTrue(detects(0, -1, 1, 2, 90, 0));
        assertFalse(detects(0, 1.01, 1, 2, 90, 0));
    }

    @Test void wrapsYawAndHearsBehindAtTheThreshold() {
        assertTrue(detects(719, 0, 10, 10, 2, 0));
        assertTrue(detects(-541, 0, -10, 10, 2, 0));
        assertTrue(detects(0, 0, -2, 2, 20, 2));
        assertFalse(detects(0, 0, -2, 2.01, 20, 2));
        assertTrue(detects(0, 0, -10, 10, 360, 0));
        assertTrue(detects(90, 0, 0, 10, 20, 0));
    }

    @Test void invalidObservationsNeverMatch() {
        assertFalse(detects(Double.NaN, 1, 1, 2, 360, 2));
        assertFalse(detects(0, Double.POSITIVE_INFINITY, 1, 2, 360, 2));
        assertFalse(detects(0, 0, 1, -1, 360, 2));
        assertFalse(detects(0, 0, 1, 1, 361, 2));
        assertFalse(detects(0, 0, 1, 1, 90, -1));
    }
}
