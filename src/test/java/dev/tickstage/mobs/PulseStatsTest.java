package dev.tickstage.mobs;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PulseStatsTest {
    @Test void keepsPeakPartsTogetherWithoutChargingSpawnsToDecisionBudget() {
        var stats = new PulseStats();
        stats.record(1,0,1000,139001000,139002000,139004000,138000000,1000,1,1,5);
        for (int tick = 2; tick < 403; tick++)
            stats.record(tick,0,0,0,0,6000,0,0,2,2,5);
        assertTrue(stats.report().contains("p95Micros=6 peakMicros=139004 peakTick=1"));
        assertTrue(stats.report().contains("pick:138000,create:1"));
        assertTrue(stats.report().contains("overDecisionBudget=401"));
    }
}
