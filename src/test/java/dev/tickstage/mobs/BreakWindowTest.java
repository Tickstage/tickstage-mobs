package dev.tickstage.mobs;

import dev.tickstage.mobs.skill.SkillBridge;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BreakWindowTest {
    private static SkillBridge.Snapshot state(String phase, long released, long ended) {
        return new SkillBridge.Snapshot(phase, "ACCEPTED", 0, 0, 0, 0, released, ended);
    }
    private final SkillBridge.Snapshot prep = state("PREPARING", -1, -1);

    @Test void cumulativeDamageIsLocalToOneCastAndCanIncludeRangedHits() {
        var window = new BreakWindow();
        assertFalse(window.hit(prep, 2.5, false, 5));
        assertFalse(window.hit(prep, 2, true, 5));
        assertTrue(window.hit(prep, .5, false, 5));
        assertFalse(new BreakWindow().hit(prep, 1, true, 5));
    }

    @Test void invalidDamageAndReleasedOrFailedCastsAreIgnored() {
        var window = new BreakWindow();
        for (var amount : new double[]{-2, 0, Double.NaN, Double.POSITIVE_INFINITY})
            assertFalse(window.hit(prep, amount, true, 5));
        assertFalse(window.hit(null, 5, true, 5));
        assertFalse(window.hit(state("ENDED", -1, 1), 5, true, 5));
        assertFalse(window.hit(state("PREPARING", 1, -1), 5, true, 5));
        assertFalse(window.hit(state("INTERRUPTED", -1, -1), 5, true, 5));
        assertEquals(0, window.damage());
    }

    @Test void noThresholdKeepsDirectMeleeOnly() {
        var window = new BreakWindow();
        assertFalse(window.hit(prep, 5, false, 0));
        assertTrue(window.hit(prep, .01, true, 0));
    }
}
