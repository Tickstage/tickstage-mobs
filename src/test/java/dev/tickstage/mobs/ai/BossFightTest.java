package dev.tickstage.mobs.ai;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BossFightTest {
    private static final UUID A = new UUID(0, 2), B = new UUID(0, 1);
    private final BossFight pool = new BossFight();

    @Test void membershipIsIndependentOfCombatAndSnapshotsRemainStable() {
        pool.join(A);
        pool.join(A);
        pool.join(B);
        var before = pool.members();
        assertEquals(List.of(A, B), List.copyOf(before));
        assertThrows(UnsupportedOperationException.class, () -> before.remove(B));
        assertFalse(pool.active());
        pool.damage(1, 30, 120);
        pool.leave(A);
        pool.leave(A);
        assertEquals(Set.of(B), pool.members());
        assertEquals(Set.of(A, B), before);
        pool.leave(B);
        assertTrue(pool.members().isEmpty());
        assertTrue(pool.active());
        pool.join(B);
        assertEquals(.75, pool.fraction());
    }

    @Test void differentMaxHealthValuesContributeProportionalLoss() {
        assertEquals(1, pool.fraction());
        pool.damage(0, 20, 100);
        pool.damage(1, 60, 200);
        assertTrue(pool.active());
        assertEquals(.5, pool.fraction());
        pool.damage(2, 600, 100);
        assertEquals(0, pool.fraction());
        pool.damage(3, 1, 10);
        assertEquals(0, pool.fraction());
    }

    @Test void fractionalDamageDoesNotLeavePhantomHealth() {
        for (int i = 0; i < 10; i++) pool.damage(i, 10, 100);
        assertEquals(0, pool.fraction());
        assertTrue(pool.active());
    }

    @Test void invalidHitsDoNotStartCombatOrChangeHealth() {
        for (double bad : new double[] {0, -1, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
            pool.damage(0, bad, 100);
            pool.damage(0, 10, bad);
        }
        assertFalse(pool.active());
        assertEquals(1, pool.fraction());
        pool.damage(1, Double.MAX_VALUE, Double.MIN_NORMAL);
        assertEquals(0, pool.fraction());
    }

    @Test void repeatedEngageAndDamageNeverRestartEnrageClock() {
        assertFalse(pool.enraged(999, 1));
        pool.engage(1000);
        pool.engage(1009);
        pool.damage(1010, 10, 100);
        assertFalse(pool.enraged(1019, 20));
        assertTrue(pool.enraged(1020, 20));
        assertFalse(pool.enraged(1020, 0));
        assertTrue(pool.enraged(1030, 30));
    }

    @Test void wipeRequiresOneContinuousAbsenceAfterEngagement() {
        assertFalse(pool.shouldReset(0, false, 10));
        assertFalse(pool.shouldReset(100, false, 10));
        pool.engage(101);
        assertFalse(pool.shouldReset(101, false, 10));
        assertFalse(pool.shouldReset(110, false, 10));
        assertFalse(pool.shouldReset(111, true, 10));
        assertFalse(pool.shouldReset(112, false, 10));
        assertFalse(pool.shouldReset(121, false, 10));
        assertTrue(pool.shouldReset(122, false, 10));
        assertTrue(pool.active());
    }

    @Test void resetRetainsMembersAndClearsDamageAndBothTimers() {
        pool.join(A);
        pool.damage(0, 8, 10);
        pool.shouldReset(1, false, 5);
        assertTrue(pool.enraged(5, 5));
        pool.reset();
        assertEquals(Set.of(A), pool.members());
        assertFalse(pool.active());
        assertFalse(pool.enraged(10, 5));
        assertEquals(1, pool.fraction());
        pool.damage(10, 2, 10);
        assertFalse(pool.enraged(10, 5));
        assertFalse(pool.shouldReset(10, false, 5));
        assertTrue(pool.shouldReset(15, false, 5));
        assertEquals(.8, pool.fraction());
    }

    @Test void poolsDoNotShareMembershipOrTiming() {
        var other = new BossFight();
        pool.join(A);
        other.join(B);
        pool.damage(1, 3, 10);
        assertFalse(other.active());
        assertEquals(1, other.fraction());
        assertEquals(Set.of(B), other.members());
    }

    @Test void guardBelongsToAnEncounterPhaseEvenWhenMembersReengage() {
        pool.join(A);
        pool.join(B);
        assertFalse(pool.claimSummons("sunder"));
        pool.damage(0, 80, 160);
        assertTrue(pool.claimSummons("sunder"));
        assertFalse(pool.shouldReset(1, false, 60));
        assertFalse(pool.shouldReset(59, true, 60));
        pool.engage(60);
        assertFalse(pool.claimSummons("sunder"));
        assertEquals(.5, pool.fraction());
        pool.leave(A);
        assertFalse(pool.claimSummons("sunder"));
        assertTrue(pool.claimSummons("final"));
        assertFalse(pool.shouldReset(61, false, 60));
        assertTrue(pool.shouldReset(121, false, 60));
        pool.reset();
        assertEquals(1, pool.fraction());
        pool.engage(122);
        assertTrue(pool.claimSummons("sunder"));
    }
}
