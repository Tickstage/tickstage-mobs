package dev.tickstage.mobs.ai;

import static dev.tickstage.mobs.ai.Cadence.Tier.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class CadenceTest {
    @Test void noSleepBeforeFirstObservationAndNoStarvationOnRepeatedPolls() {
        var cadence = new Cadence(17);
        for (long now = 0; now < 17; now++) {
            assertFalse(cadence.due(now));
            cadence.schedule(now, false, false, 15, 60);
            assertEquals(IDLE, cadence.tier());
            assertEquals(17, cadence.next());
        }
        assertTrue(cadence.due(17));
        cadence.schedule(17, false, false, 15, 60);
        assertEquals(SLEEP, cadence.tier());
        assertEquals(77, cadence.next());
        assertFalse(cadence.due(76));
        assertTrue(cadence.due(77));
    }

    @Test void activeOverridesProximityAndIntervalsFollowTheActualDecision() {
        var cadence = new Cadence(0);
        cadence.schedule(0, true, false, 20, 100);
        assertEquals(ACTIVE, cadence.tier());
        assertEquals(5, cadence.next());
        cadence.schedule(5, true, true, 20, 100);
        assertEquals(10, cadence.next());
        cadence.schedule(60, false, true, 20, 100);
        assertEquals(IDLE, cadence.tier());
        assertEquals(80, cadence.next());
        assertFalse(cadence.due(60));
    }

    @Test void wakeCanOnlyAdvanceDeadlineAndNeverDelaysAnOverdueDecision() {
        var cadence = new Cadence(0);
        cadence.schedule(0, false, false, 15, 60);
        cadence.wake(2);
        cadence.wake(3);
        assertEquals(2, cadence.next());
        assertTrue(cadence.due(3));
        cadence.schedule(3, true, false, 15, 60);
        cadence.wake(100);
        assertEquals(8, cadence.next());
    }

    @Test void saturatesInsteadOfWrapping() {
        var cadence = new Cadence(Long.MAX_VALUE - 2);
        cadence.schedule(Long.MAX_VALUE - 2, true, true, 15, 60);
        assertEquals(Long.MAX_VALUE, cadence.next());
        assertFalse(cadence.due(Long.MAX_VALUE - 1));
        assertTrue(cadence.due(Long.MAX_VALUE));
    }

    @Test void rejectsInvalidIntervalsWithoutChangingState() {
        assertThrows(IllegalArgumentException.class, () -> new Cadence(-1));
        var cadence = new Cadence(0);
        assertThrows(IllegalArgumentException.class, () -> cadence.wake(-1));
        assertThrows(IllegalArgumentException.class, () -> cadence.schedule(0, false, false, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> cadence.schedule(0, false, true, -1, 5));
        assertEquals(0, cadence.next());
    }
}
