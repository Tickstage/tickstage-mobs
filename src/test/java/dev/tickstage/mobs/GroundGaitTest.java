package dev.tickstage.mobs;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GroundGaitTest {
    private final GroundGait gait = new GroundGait();

    @Test void aSingleWaitDecisionDoesNotRestartTheWalkCycle() {
        assertFalse(gait.sample(0, 0, 0));
        double x = 0, z = 0;
        int starts = 0;
        for (int tick = 1; tick <= 200; tick++) {
            if ((tick - 1) % 10 < 5) {
                x += .06 * Math.sin(tick * .073);
                z += .06 * Math.cos(tick * .073);
            }
            boolean before = gait.walking();
            boolean walking = gait.sample(tick, x, z);
            if (!before && walking) starts++;
            assertTrue(walking, "tick " + tick);
        }
        assertEquals(1, starts);
        assertFalse(gait.sample(201, x, z));
        assertFalse(gait.sample(202, x, z));
        assertTrue(gait.sample(203, x, z - .05));
    }

    @Test void creepCannotStartAWalkButCanContinueOne() {
        assertFalse(gait.sample(0, 10, 10));
        assertFalse(gait.sample(1, 10.018, 10));
        assertTrue(gait.sample(2, 10.043, 10));
        for (int tick = 3; tick <= 20; tick++)
            assertTrue(gait.sample(tick, 10.043 + (tick - 2) * .016, 10));
        for (int tick = 21; tick <= 26; tick++)
            assertEquals(tick < 26, gait.sample(tick, 10.331 + (tick - 20) * .005, 10));
    }

    @Test void usesElapsedTicksAndIgnoresDuplicateSamplesFromEffects() {
        assertFalse(gait.sample(100, 1, 1));
        assertFalse(gait.sample(120, 1.2, 1));
        assertTrue(gait.sample(125, 1.3, 1.1));
        assertTrue(gait.sample(130, 1.3, 1.1));
        assertTrue(gait.sample(130, 1.3, 1.1));
        assertFalse(gait.sample(131, 1.3, 1.1));
    }
}
