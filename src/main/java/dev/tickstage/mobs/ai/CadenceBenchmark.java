package dev.tickstage.mobs.ai;

import java.util.Locale;

/** Deterministic CPU-only decision counts. Does not run Brain, Paper or movement. */
public final class CadenceBenchmark {
    private CadenceBenchmark() {}

    enum Scenario { ACTIVE, MIXED, SLEEP }
    record Counts(long active, long idle, long sleep, int peak) {
        long total() { return active + idle + sleep; }
    }

    public static void main(String[] args) {
        if (args.length > 3) throw new IllegalArgumentException("Usage: CadenceBenchmark [ticks] [idleTicks] [sleepTicks]");
        int ticks = args.length > 0 ? Integer.parseInt(args[0]) : 1200;
        int idle = args.length > 1 ? Integer.parseInt(args[1]) : 15;
        int sleep = args.length > 2 ? Integer.parseInt(args[2]) : Math.max(60, idle);
        if (ticks < 5 || ticks > 100000 || idle < 5 || idle > 100 || sleep < idle || sleep > 400)
            throw new IllegalArgumentException("Expected 5..100000 ticks, idleTicks 5..100, sleepTicks idleTicks..400");
        System.out.printf(Locale.ROOT, "Cadence only, no Paper or AI execution. ticks=%d idleTicks=%d sleepTicks=%d%n",
                ticks, idle, sleep);
        System.out.println("MIXED: 25% active, 25% idle, 50% sleep. Fixed roles, no wake events.");
        for (int actors : new int[]{512, 2000}) {
            long baseline = simulate(actors, ticks, idle, sleep, Scenario.ACTIVE).total();
            for (var scenario : Scenario.values()) {
                var result = simulate(actors, ticks, idle, sleep, scenario);
                System.out.printf(Locale.ROOT, "actors=%d scenario=%s decisions=%d active=%d idle=%d sleep=%d "
                                + "peakPerTick=%d reduction=%.2f%%%n", actors, scenario, result.total(),
                        result.active, result.idle, result.sleep, result.peak, 100.0 * (baseline - result.total()) / baseline);
            }
        }
    }

    static Counts simulate(int actors, int ticks, int idle, int sleep, Scenario scenario) {
        var instances = new Cadence[actors];
        for (int i = 0; i < actors; i++) instances[i] = new Cadence(i % 5);
        long activeCount = 0, idleCount = 0, sleepCount = 0;
        int peak = 0;
        for (int tick = 0; tick < ticks; tick++) {
            int decisions = 0;
            for (int i = 0; i < actors; i++) {
                var cadence = instances[i];
                if (!cadence.due(tick)) continue;
                boolean active = scenario == Scenario.ACTIVE || (scenario == Scenario.MIXED && i % 4 == 0);
                boolean near = scenario == Scenario.MIXED && i % 4 == 1;
                cadence.schedule(tick, active, near, idle, sleep);
                switch (cadence.tier()) {
                    case ACTIVE -> activeCount++;
                    case IDLE -> idleCount++;
                    case SLEEP -> sleepCount++;
                }
                decisions++;
            }
            peak = Math.max(peak, decisions);
        }
        return new Counts(activeCount, idleCount, sleepCount, peak);
    }
}
