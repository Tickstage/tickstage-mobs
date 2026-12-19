package dev.tickstage.mobs.ai;

import static dev.tickstage.mobs.ai.CadenceBenchmark.Scenario.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CadenceBenchmarkTest {
    @ParameterizedTest
    @ValueSource(ints = {512, 2000})
    void countsMatchFixedTierPopulation(int n) {
        var combat = CadenceBenchmark.simulate(n, 1200, 15, 60, ACTIVE);
        var mixed = CadenceBenchmark.simulate(n, 1200, 15, 60, MIXED);
        var sleep = CadenceBenchmark.simulate(n, 1200, 15, 60, SLEEP);
        assertEquals(n * 240L, combat.total());
        assertEquals(n * 60L, mixed.active());
        assertEquals(n * 20L, mixed.idle());
        assertEquals(n * 10L, mixed.sleep());
        assertEquals(n * 90L, mixed.total());
        assertEquals(n * 20L, sleep.total());
        assertEquals(Math.ceilDiv(n, 5), combat.peak());
        assertEquals(combat.peak(), mixed.peak());
        assertEquals(combat.peak(), sleep.peak());
    }

    @Test void staggeredStartsAndPartialWindows() {
        assertEquals(2, CadenceBenchmark.simulate(8, 1, 15, 60, ACTIVE).total());
        assertEquals(10, CadenceBenchmark.simulate(8, 6, 15, 60, ACTIVE).total());
        assertEquals(8, CadenceBenchmark.simulate(8, 6, 15, 60, SLEEP).total());
    }

    @Test void validatesCliParameters() {
        assertThrows(IllegalArgumentException.class, () -> CadenceBenchmark.main(new String[]{"0"}));
        assertThrows(IllegalArgumentException.class, () -> CadenceBenchmark.main(new String[]{"1200", "4"}));
        assertThrows(IllegalArgumentException.class, () -> CadenceBenchmark.main(new String[]{"1200", "20", "19"}));
    }
}
