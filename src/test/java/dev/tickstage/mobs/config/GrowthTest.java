package dev.tickstage.mobs.config;

import java.util.Random;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GrowthTest {
    private static final RandomGenerator NO_DRAWS = () -> {
        throw new AssertionError("Fixed results must not draw random values");
    };

    @Test void defaultPreservesBaseAndRandomStream() {
        assertEquals(new Growth.Roll(1, false, 32.5, 0), Growth.DEFAULT.roll(32.5, 0, NO_DRAWS));
    }

    @Test void additiveGrowthComesBeforeEliteMultiplier() {
        var growth = new Growth(5, 5, 2.5, .5, 1, 3, 1.5);
        assertEquals(new Growth.Roll(5, true, 90, 9), growth.roll(20, 4, NO_DRAWS));
        var ordinary = new Growth(5, 5, 2.5, .5, 0, 3, 1.5);
        assertEquals(new Growth.Roll(5, false, 30, 6), ordinary.roll(20, 4, NO_DRAWS));
    }

    @Test void bothLevelBoundsAreReachableAndChanceIsStrict() {
        var growth = new Growth(1, 1000, 0, 0, .25, 2, 2);
        var source = new RandomGenerator() {
            int draw;
            @Override public long nextLong() { throw new AssertionError("Unexpected random draw"); }
            @Override public int nextInt(int origin, int bound) {
                assertEquals(1, origin);
                assertEquals(1001, bound);
                return draw == 0 ? origin : bound - 1;
            }
            @Override public double nextDouble() { return draw++ == 0 ? .25 : Math.nextDown(.25); }
        };
        assertEquals(new Growth.Roll(1, false, 20, 3), growth.roll(20, 3, source));
        assertEquals(new Growth.Roll(1000, true, 40, 6), growth.roll(20, 3, source));
    }

    @Test void extremesClampIndependently() {
        assertEquals(new Growth.Roll(1000, true, 1024, 2048),
                new Growth(1000, 1000, 100, 100, 1, 10, 10).roll(20, 2, NO_DRAWS));
        assertEquals(new Growth.Roll(1, true, 1024, 2),
                new Growth(1, 1, 0, 0, 1, 10, 1).roll(200, 2, NO_DRAWS));
        assertEquals(new Growth.Roll(1, true, 20, 2048),
                new Growth(1, 1, 0, 0, 1, 1, 10).roll(20, 500, NO_DRAWS));
    }

    @Test void reproducibleWithExternalSeed() {
        var growth = new Growth(10, 14, 2, 4, .5, 2, 2);
        var a = new Random(17);
        var b = new Random(17);
        for (int i = 0; i < 100; i++) assertEquals(growth.roll(20, 3, a), growth.roll(20, 3, b));
    }

    @Test void rejectsInvalidConfig() {
        assertThrows(IllegalArgumentException.class, () -> new Growth(0, 1, 0, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Growth(2, 1, 0, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Growth(1, 1001, 0, 0, 0, 1, 1));
        for (double v : new double[]{-1, 101, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new Growth(1, 1, v, 0, 0, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Growth(1, 1, 0, v, 0, 1, 1));
        }
        for (double v : new double[]{-.1, 1.1, Double.NaN})
            assertThrows(IllegalArgumentException.class, () -> new Growth(1, 1, 0, 0, v, 1, 1));
        for (double v : new double[]{.99, 10.1, Double.NaN}) {
            assertThrows(IllegalArgumentException.class, () -> new Growth(1, 1, 0, 0, 1, v, 1));
            assertThrows(IllegalArgumentException.class, () -> new Growth(1, 1, 0, 0, 1, 1, v));
        }
    }

    @Test void rejectsInvalidBaseStatsBeforeRandomDraws() {
        var growth = new Growth(1, 2, 0, 0, .5, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> growth.roll(0, 2, NO_DRAWS));
        assertThrows(IllegalArgumentException.class, () -> growth.roll(10, -1, NO_DRAWS));
        assertThrows(IllegalArgumentException.class, () -> growth.roll(Double.NaN, 2, NO_DRAWS));
        assertThrows(IllegalArgumentException.class, () -> growth.roll(10, Double.POSITIVE_INFINITY, NO_DRAWS));
    }
}
