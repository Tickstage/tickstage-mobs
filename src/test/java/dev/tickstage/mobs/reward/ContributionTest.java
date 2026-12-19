package dev.tickstage.mobs.reward;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContributionTest {
    private final UUID a = new UUID(0, 2), b = new UUID(0, 1);
    private final Contribution contributions = new Contribution();

    @Test void accumulatesInFirstHitOrderAndSkipsInvalidDamage() {
        for (double damage : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
            contributions.add(b, damage);
        assertTrue(contributions.shares().isEmpty());
        contributions.add(a, .1);
        contributions.add(b, .2);
        contributions.add(a, .2);
        var shares = contributions.shares();
        assertEquals(List.of(a, b), List.copyOf(shares.keySet()));
        assertEquals(Map.of(a, .6, b, .4), shares);
    }

    @Test void snapshotsRemainReadOnlyAcrossResets() {
        contributions.add(a, 10);
        var first = contributions.shares();
        assertThrows(UnsupportedOperationException.class, first::clear);
        contributions.clear();
        assertEquals(Map.of(a, 1d), first);
        assertTrue(contributions.shares().isEmpty());
        contributions.add(b, 5);
        assertEquals(Map.of(b, 1d), contributions.shares());
    }

    @Test void largeFiniteDamageDoesNotOverflow() {
        contributions.add(a, Double.MAX_VALUE);
        contributions.add(a, Double.MAX_VALUE);
        contributions.add(b, Double.MAX_VALUE);
        assertEquals(Map.of(a, 2d / 3, b, 1d / 3), contributions.shares());
    }
}
