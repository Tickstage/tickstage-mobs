package dev.tickstage.mobs.ai;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

/** Instance-local, absolute overrides. Supply the current phase's weights on every decision. */
public final class LiveTuning {
    private static final List<String> ACTIONS = List.of("melee", "cast", "approach", "retreat", "wait");

    private record Entry(double value, long start, int duration) {
        long remaining(long tick) {
            // Compare elapsed ticks rather than adding duration to a near-limit clock.
            return tick < start ? 0 : Math.max(0, duration - (tick - start));
        }
    }

    private final Map<String, Entry> entries = new HashMap<>();

    public void set(String action, double value, long tick, int durationTicks) {
        if (action == null || !ACTIONS.contains(action))
            throw new IllegalArgumentException("Expected melee, cast, approach, retreat or wait");
        if (!Double.isFinite(value) || value < 0 || value > 10)
            throw new IllegalArgumentException("Weight must be in [0, 10]");
        if (tick < 0 || durationTicks < 1 || durationTicks > 12000)
            throw new IllegalArgumentException("Expected nonnegative tick and duration in [1, 12000]");
        entries.put(action, new Entry(value, tick, durationTicks));
    }

    public Weights apply(Weights base, long tick) {
        Objects.requireNonNull(base);
        expire(tick);
        if (entries.isEmpty()) return base;
        return new Weights(value("melee", base.melee(), tick), value("cast", base.cast(), tick),
                value("approach", base.approach(), tick), value("retreat", base.retreat(), tick),
                value("wait", base.waitWeight(), tick));
    }

    private double value(String action, double fallback, long tick) {
        var entry = entries.get(action);
        return entry == null || tick < entry.start ? fallback : entry.value;
    }

    public void clear() { entries.clear(); }

    private void expire(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Negative tick");
        if (!entries.isEmpty()) entries.values().removeIf(e -> tick >= e.start && e.remaining(tick) == 0);
    }

    public String describe(long tick) {
        expire(tick);
        if (entries.isEmpty()) return "none";
        var result = new StringJoiner(",").setEmptyValue("none");
        for (String action : ACTIONS) {
            var entry = entries.get(action);
            if (entry != null && entry.remaining(tick) > 0)
                result.add(action + "=" + entry.value + "@" + entry.remaining(tick) + "t");
        }
        return result.toString();
    }
}
