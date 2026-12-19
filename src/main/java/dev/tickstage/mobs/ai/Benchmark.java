package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.Brain.*;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Single-threaded wall time for batched Brain.step calls, with observations prepared in advance.
 * Excludes world queries, pathfinding, actual casts, rendering, network and the Paper scheduler.
 */
public final class Benchmark {
    private Benchmark() {}

    public static void main(String[] args) {
        if (args.length > 3) throw new IllegalArgumentException("Usage: Benchmark [actors] [batches] [warmup]");
        int actors = count(args, 0, 500, 100_000);
        int batches = count(args, 1, 1000, 1_000_000);
        int warmup = count(args, 2, 200, 1_000_000);
        System.out.printf(Locale.ROOT, "Brain.step only, no Paper. Java %s %s %s; actors=%d batches=%d warmup=%d%n",
                System.getProperty("java.version"), System.getProperty("os.name"), System.getProperty("os.arch"),
                actors, batches, warmup);
        List<Seen> visible = IntStream.rangeClosed(1, 8)
                .mapToObj(i -> new Seen(new UUID(0, i), 4 + i, true)).toList();
        var basic = new Policy(16, 32, 20, 2, 0, 0, true, false);
        var caster = new Policy(16, 32, 20, 2, 0, 12, true, true);
        measure("idle", actors, batches, warmup, List.of(), basic, Action.WAIT);
        measure("pursuit", actors, batches, warmup, visible, basic, Action.APPROACH);
        measure("cast", actors, batches, warmup, visible, caster, Action.CAST);
    }

    private static int count(String[] args, int index, int fallback, int max) {
        if (index >= args.length) return fallback;
        int n = Integer.parseInt(args[index]);
        if (n <= 0 || n > max) throw new IllegalArgumentException("Argument " + (index + 1) + " outside [1," + max + "]");
        return n;
    }

    private static void measure(String name, int actors, int batches, int warmup,
                                List<Seen> seen, Policy policy, Action expected) {
        var brains = new Brain[actors];
        Arrays.setAll(brains, i -> new Brain());
        long[] elapsed = new long[batches];
        long matches = 0;
        // Count only the action observed at each step. No action is submitted to a world.
        for (int batch = 0; batch < warmup + batches; batch++) {
            int matched = 0;
            long start = System.nanoTime();
            for (var brain : brains) {
                Decision result = brain.step(5L * batch, 0, seen, policy);
                if (result.action() == expected) matched++;
            }
            long nanos = System.nanoTime() - start;
            if (batch >= warmup) {
                matches += matched;
                elapsed[batch - warmup] = nanos;
            }
        }
        Arrays.sort(elapsed);
        long decisions = (long) actors * batches;
        System.out.printf(Locale.ROOT,
                "%s targets=%d decisions=%d %s=%d batch_ms p50=%.4f p95=%.4f p99=%.4f max=%.4f%n",
                name, seen.size(), decisions, expected, matches, percentileMs(elapsed, 50),
                percentileMs(elapsed, 95), percentileMs(elapsed, 99), percentileMs(elapsed, 100));
        if (matches != decisions) throw new IllegalStateException(name + " produced unexpected actions");
    }

    private static double percentileMs(long[] sorted, int percent) {
        return sorted[Math.ceilDiv(sorted.length * percent, 100) - 1] / 1_000_000.0;
    }
}
