package dev.tickstage.mobs.ai;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CombatControlTest {
    private static final UUID TARGET = new UUID(0, 1);
    private final CombatControl control = new CombatControl();

    @Test void independentReapplicationsKeepLaterExpiry() {
        assertEquals("none", control.describe(0));
        assertTrue(control.apply("silence", 10, 0));
        assertTrue(control.apply("root", 20, 5));
        assertTrue(control.apply("root", 1, 6));
        assertTrue(control.apply("silence", 10, 8));
        assertEquals("root@15t,silence@8t", control.describe(10));
        assertTrue(control.active("silence", 17));
        assertFalse(control.active("silence", 18));
        assertTrue(control.active("root", 24));
        assertFalse(control.active("root", 25));
        assertEquals("none", control.describe(25));
    }

    @Test void unstoppableCleansesAndDoesNotQueueRejectedEffects() {
        for (String kind : List.of("root", "stun", "silence")) assertTrue(control.apply(kind, 100, 0));
        assertTrue(control.apply("unstoppable", 20, 3));
        assertTrue(control.apply("unstoppable", 1, 5));
        assertEquals("unstoppable@18t", control.describe(5));
        control.begin(TARGET, 6, 20);
        for (String kind : List.of("root", "stun", "silence")) {
            assertFalse(control.active(kind, 6));
            assertFalse(control.apply(kind, 1200, 6));
            assertFalse(control.active(kind, 23));
        }
        assertEquals(TARGET, control.pending());
        assertTrue(control.apply("stun", 1, 23));
        assertNull(control.pending());
        assertFalse(control.active("stun", 24));
    }

    @Test void windupBecomesDueAndRecoveryConsumesIt() {
        control.begin(TARGET, 30, 10);
        assertEquals(TARGET, control.pending());
        assertFalse(control.due(39));
        assertTrue(control.due(40));
        assertTrue(control.due(42));
        control.recover(42, 10);
        assertNull(control.pending());
        assertFalse(control.due(42));
        assertTrue(control.recovering(42));
        control.interrupt();
        control.begin(TARGET, 51, 0);
        assertNull(control.pending());
        assertFalse(control.recovering(52));
        control.begin(TARGET, 52, 0);
        assertTrue(control.due(52));
        control.recover(52, 0);
        assertNull(control.pending());
        assertFalse(control.recovering(52));
    }

    @Test void onlyAcceptedStunInterruptsMelee() {
        control.begin(TARGET, 0, 20);
        assertTrue(control.apply("root", 100, 10));
        assertTrue(control.apply("silence", 100, 11));
        assertTrue(control.due(20));
        assertFalse(control.apply("stun", 0, 20));
        assertTrue(control.due(20));
        assertTrue(control.apply("stun", 5, 21));
        assertNull(control.pending());
        control.begin(TARGET, 22, 0);
        assertNull(control.pending());
        assertFalse(control.due(26));
        control.begin(TARGET, 26, 1);
        assertTrue(control.due(27));
        control.interrupt();
        assertFalse(control.due(28));
        assertFalse(control.recovering(28));
    }

    @Test void clearResetsEffectsPendingAndRecovery() {
        control.apply("root", 1200, 0);
        control.begin(TARGET, 1, 20);
        control.clear();
        assertEquals("none", control.describe(2));
        assertNull(control.pending());
        control.recover(5, 100);
        control.apply("unstoppable", 10, 6);
        control.clear();
        assertFalse(control.recovering(7));
        assertFalse(control.active("unstoppable", 7));
        assertTrue(control.apply("stun", 5, 7));
    }

    @Test void invalidInputsCannotMutateState() {
        control.begin(TARGET, 0, 5);
        for (String kind : new String[]{null, "", "STUN", "other"})
            assertFalse(control.apply(kind, 10, 1));
        for (int invalid : new int[]{-5, 0, 1201})
            assertFalse(control.apply("stun", invalid, 1));
        assertFalse(control.apply("stun", 10, -1));
        assertThrows(IllegalArgumentException.class, () -> control.begin(TARGET, 1, -1));
        assertThrows(IllegalArgumentException.class, () -> control.recover(2, -1));
        assertEquals(TARGET, control.pending());
        assertTrue(control.due(5));
        assertEquals("none", control.describe(5));
    }

    @Test void deadlinesDoNotWrap() {
        long nearEnd = Long.MAX_VALUE - 1;
        control.apply("root", 1200, nearEnd);
        assertTrue(control.active("root", Long.MAX_VALUE));
        control.begin(TARGET, nearEnd, 20);
        assertFalse(control.due(Long.MAX_VALUE));
        control.recover(nearEnd, 15);
        assertTrue(control.recovering(Long.MAX_VALUE));
    }
}
