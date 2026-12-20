package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.config.SkillRule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkillPlannerTest {
    private final SkillPlanner planner = new SkillPlanner();
    private static final SkillRule A = rule("a", -1, "");
    private static final SkillRule B = rule("b", -1, "");
    private static final SkillRule NEXT = rule("next", 9, "a");
    private static final List<SkillRule> POOL = List.of(A, B, NEXT);

    private static SkillRule rule(String id, int priority, String after) {
        return new SkillRule(id, 1, "enemy", 2, 6, priority, 5, 0.25, 0.75, after, 10);
    }

    private SkillRule choose(long tick) {
        return planner.select(tick, 3, .5, POOL, id -> 0);
    }

    @Test void closedRangesSkipProviderForBlockedCandidates() {
        assertEquals(A, planner.select(1, 2, .25, POOL, id -> 0));
        assertEquals(A, planner.select(2, 6, .75, POOL, id -> 0));
        assertNull(planner.select(3, 6.01, .5, POOL, id -> fail()));
        assertTrue(planner.trace().contains("DISTANCE"));
        assertNull(planner.select(4, 3, .24, POOL, id -> fail()));
        assertTrue(planner.trace().contains("HEALTH"));
        assertNull(planner.select(5, 1.99, .5, POOL, id -> fail()));
        assertNull(planner.select(6, 3, .751, POOL, id -> fail()));
    }

    @Test void onlySubmissionsRotateAndOnlyReleaseStartsAChain() {
        assertEquals(A, choose(0));
        assertTrue(planner.trace().contains("b@-1=ROTATION"));
        assertEquals(A, choose(1));
        planner.attempted(A);
        assertEquals(B, choose(1));
        assertTrue(planner.trace().contains("next@9=AFTER"));
        planner.attempted(B);
        assertEquals(A, choose(1));
        planner.released(A, 3);
        assertEquals(NEXT, choose(3));
        assertTrue(planner.trace().contains("a@-1=INTERVAL"));
        assertTrue(planner.trace().contains("b@-1=PRIORITY"));
        planner.attempted(NEXT);
        assertEquals(NEXT, choose(13));
        assertEquals(B, choose(14));
        assertTrue(planner.trace().contains("next@9=WINDOW"));
    }

    @Test void latestReleaseReplacesPredecessorAndTiersRotateIndependently() {
        planner.released(A, 1);
        assertEquals(NEXT, choose(6));
        planner.released(NEXT, 6);
        assertEquals(B, choose(11));
        assertTrue(planner.trace().contains("next@9=AFTER"));
        planner.released(B, 12);
        assertEquals(A, choose(17));
    }

    @Test void providerCannotOverrideIntervalOrMissingSkill() {
        planner.released(B, 7);
        assertNull(planner.select(11, 3, .5, POOL, id -> {
            assertEquals("a", id);
            return -1;
        }));
        assertTrue(planner.trace().contains("a@-1=UNAVAILABLE"));
        assertTrue(planner.trace().contains("b@-1=INTERVAL"));
        assertEquals(B, planner.select(12, 3, .5, POOL, id -> id.equals("a") ? 1 : 0));
        assertTrue(planner.trace().contains("a@-1=COOLDOWN"));
    }

    @Test void reactiveCastsCannotStartOrReplaceChainsRotateSlotsOrRefreshIntervals() {
        var reactive = new dev.tickstage.mobs.config.CastSpec.Reaction("a", 1, "enemy", 6);
        planner.attempted(reactive);
        planner.released(reactive, 1);
        assertEquals(A, choose(1));
        planner.released(A, 2);
        var counter = new dev.tickstage.mobs.config.CastSpec.Reaction("b", 1, "enemy", 6);
        planner.attempted(counter);
        planner.released(counter, 10);
        assertEquals(NEXT, choose(12));
        assertEquals(B, choose(13));
        assertTrue(planner.trace().contains("next@9=WINDOW"));
        assertTrue(planner.trace().contains("b@-1=SELECTED"));
    }

    @Test void resetClearsEveryScopeAndTrace() {
        planner.released(A, 10);
        assertEquals(NEXT, choose(11));
        planner.reset();
        assertEquals("selected=-", planner.trace());
        assertEquals(A, choose(0));
        assertNull(planner.select(1, 3, .5, List.of(), id -> fail()));
        assertEquals("selected=-", planner.trace());
    }

    @Test void rejectInvalidClockAndNonFiniteObservation() {
        planner.released(A, 42);
        assertThrows(IllegalArgumentException.class, () -> planner.released(B, 41));
        assertEquals(NEXT, choose(43));
        assertThrows(IllegalArgumentException.class, () -> planner.select(44, Double.NaN, .5, POOL, id -> 0));
        assertThrows(IllegalArgumentException.class, () -> planner.select(44, 3, Double.NaN, POOL, id -> 0));
    }
}
