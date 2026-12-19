package dev.tickstage.mobs.ai;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LiveTuningTest {
    private final LiveTuning tuning = new LiveTuning();
    private static final Weights BASE = new Weights(2, 3, 4, 5, 6);

    @Test void independentDeadlinesAndAbsoluteValuesSurvivePhaseChanges() {
        assertSame(BASE, tuning.apply(BASE, 0));
        tuning.set("cast", .5, 1, 5);
        tuning.set("melee", 0, 3, 1);
        assertEquals(new Weights(0, .5, 4, 5, 6), tuning.apply(BASE, 3));
        assertEquals("melee=0.0@1t,cast=0.5@3t", tuning.describe(3));
        assertEquals(new Weights(1, .5, 1, 1, 1), tuning.apply(Weights.DEFAULT, 4));
        assertEquals("cast=0.5@1t", tuning.describe(5));
        assertSame(BASE, tuning.apply(BASE, 6));
        assertEquals("none", tuning.describe(6));
    }

    @Test void replacingOneActionLeavesOthersUntouched() {
        tuning.set("approach", 7, 1, 5);
        tuning.set("retreat", 8, 1, 5);
        tuning.set("wait", 9, 1, 5);
        tuning.set("approach", 10, 4, 4);
        assertEquals(new Weights(2, 3, 10, 8, 9), tuning.apply(BASE, 5));
        assertEquals(new Weights(2, 3, 10, 5, 6), tuning.apply(BASE, 6));
        tuning.clear();
        assertEquals("none", tuning.describe(6));
        assertSame(BASE, tuning.apply(BASE, 6));
    }

    @Test void invalidWritesCannotEraseAnActiveOverride() {
        tuning.set("wait", 0, 0, 12000);
        for (String key : new String[]{null, "", "WAIT", "attack", "return_home"})
            assertThrows(IllegalArgumentException.class, () -> tuning.set(key, 1, 1, 1));
        for (double value : new double[]{-1, 10.1, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> tuning.set("wait", value, 1, 1));
        for (int duration : new int[]{-1, 0, 12001})
            assertThrows(IllegalArgumentException.class, () -> tuning.set("wait", 1, 1, duration));
        assertThrows(IllegalArgumentException.class, () -> tuning.set("wait", 1, -1, 5));
        assertEquals("wait=0.0@1t", tuning.describe(11999));
        assertEquals("none", tuning.describe(12000));
    }

    @Test void clockBoundaryDoesNotWrapAndInstancesAreIndependent() {
        tuning.set("cast", 10, Long.MAX_VALUE - 1, 20);
        assertEquals("none", tuning.describe(0));
        assertEquals(BASE, tuning.apply(BASE, 0));
        assertEquals("cast=10.0@19t", tuning.describe(Long.MAX_VALUE));
        assertEquals(10, tuning.apply(BASE, Long.MAX_VALUE).cast());
        assertSame(BASE, new LiveTuning().apply(BASE, Long.MAX_VALUE));
    }

    @Test void runtimeWeightChangesNeverBypassCooldown() {
        var brain = new Brain();
        var seen = List.of(new Brain.Seen(UUID.randomUUID(), 1, true));
        var ready = new Brain.Policy(16, 32, 5, 2, 0, 10, true, true);
        var cooling = new Brain.Policy(16, 32, 5, 2, 0, 10, false, true);
        tuning.set("melee", 10, 1, 10);
        assertEquals(Brain.Action.MELEE, brain.step(1, 0, seen, ready, tuning.apply(BASE, 1)).action());
        assertEquals(Brain.Action.CAST, brain.step(6, 0, seen, cooling, tuning.apply(BASE, 6)).action());
        assertEquals(Brain.Action.CAST, brain.step(11, 0, seen, ready, tuning.apply(BASE, 11)).action());
    }
}
