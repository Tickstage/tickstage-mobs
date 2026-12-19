package dev.tickstage.mobs;

import java.util.Arrays;

final class PulseStats {
    private final long[] window = new long[400];
    private long samples, peak, peakTick, overBudget;
    private String breakdown = "-";

    void record(long tick, long start, long prepared, long spawned, long ready, long end,
                long picking, long creation, int due, int executed, long budgetMicros) {
        long elapsed = end - start;
        window[(int)(samples++ % window.length)] = elapsed;
        if (budgetMicros > 0 && end - ready > budgetMicros * 1000) overBudget++;
        if (elapsed <= peak) return;
        peak = elapsed;
        peakTick = tick;
        breakdown = "maintenance:" + (prepared - start) / 1000 + ",spawn:" + (spawned - prepared) / 1000
                + ",pick:" + picking / 1000 + ",create:" + creation / 1000 + ",schedule:" + (ready - spawned) / 1000
                + ",decide:" + (end - ready) / 1000 + ",due:" + due + ",executed:" + executed;
    }

    String report() {
        long[] sorted = Arrays.copyOf(window, (int)Math.min(samples, window.length));
        Arrays.sort(sorted);
        long p95 = sorted.length == 0 ? 0 : sorted[(int)Math.ceil(sorted.length * .95) - 1];
        return "samples=" + samples + " p95Micros=" + p95 / 1000 + " peakMicros=" + peak / 1000
                + " peakTick=" + peakTick + " peakPartsUs=" + breakdown + " overDecisionBudget=" + overBudget;
    }
}
