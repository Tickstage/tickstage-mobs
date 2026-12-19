package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.config.SkillRule;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToLongFunction;

/**
 * One planner per actor and combat phase. Supply the full phase pool in authored order.
 * Selection is a preview. Report actual submissions with attempted and confirmed releases
 * with released, in the same tick domain. Reset on phase change or encounter end.
 */
public final class SkillPlanner {
    private enum Reason { READY, DISTANCE, HEALTH, AFTER, WINDOW, INTERVAL, COOLDOWN, UNAVAILABLE }

    private final Map<Integer, String> cursor = new HashMap<>();
    private final Map<String, Long> releases = new HashMap<>();
    private String previous;
    private long previousTick;
    private List<SkillRule> pool = List.of();
    private Reason[] reasons = new Reason[0];
    private SkillRule selected;

    public SkillRule select(long tick, double distance, double healthFraction, List<SkillRule> rules,
                            ToLongFunction<String> cooldown) {
        if (tick < 0 || !Double.isFinite(distance) || distance < 0 ||
                !Double.isFinite(healthFraction) || healthFraction < 0 || healthFraction > 1)
            throw new IllegalArgumentException("Invalid skill observation");
        Objects.requireNonNull(cooldown, "cooldown");
        pool = List.copyOf(rules);
        if (reasons.length != pool.size()) reasons = new Reason[pool.size()];
        selected = null;
        for (int i = 0; i < pool.size(); i++) {
            SkillRule rule = pool.get(i);
            reasons[i] = check(rule, tick, distance, healthFraction, cooldown);
            if (reasons[i] == Reason.READY && (selected == null || rule.priority() > selected.priority()))
                selected = rule;
        }
        if (selected == null) return null;

        // A higher priority interruption must not restart lower tiers from their first rule.
        String last = cursor.get(selected.priority());
        if (last != null) {
            boolean passed = false;
            for (int i = 0; i < pool.size(); i++) {
                SkillRule rule = pool.get(i);
                if (rule.priority() != selected.priority()) continue;
                if (passed && reasons[i] == Reason.READY) {
                    selected = rule;
                    break;
                }
                if (rule.id().equals(last)) passed = true;
            }
        }
        return selected;
    }

    private Reason check(SkillRule rule, long tick, double distance, double health, ToLongFunction<String> cooldown) {
        if (distance < rule.minRange() || distance > rule.range()) return Reason.DISTANCE;
        if (health < rule.minHealth() || health > rule.maxHealth()) return Reason.HEALTH;
        if (!rule.after().isEmpty()) {
            if (!rule.after().equals(previous)) return Reason.AFTER;
            if (tick < previousTick || tick - previousTick > rule.windowTicks()) return Reason.WINDOW;
        }
        Long last = releases.get(rule.id());
        if (last != null && tick - last < rule.intervalTicks()) return Reason.INTERVAL;
        long remaining = cooldown.applyAsLong(rule.id());
        return remaining < 0 ? Reason.UNAVAILABLE : remaining > 0 ? Reason.COOLDOWN : Reason.READY;
    }

    /** An attempted but rejected cast rotates ties only. */
    public void attempted(SkillRule rule) {
        cursor.put(rule.priority(), rule.id());
    }

    public void released(SkillRule rule, long tick) {
        if (tick < 0 || tick < previousTick) throw new IllegalArgumentException("Out-of-order release");
        attempted(rule);
        previous = rule.id();
        previousTick = tick;
        releases.put(previous, tick);
    }

    public void reset() {
        cursor.clear();
        releases.clear();
        previous = null;
        previousTick = 0;
        pool = List.of();
        reasons = new Reason[0];
        selected = null;
    }

    /** Render only on demand. Never query the external provider again for diagnostics. */
    public String trace() {
        StringBuilder out = new StringBuilder("selected=").append(selected == null ? "-" : selected.id());
        for (int i = 0; i < pool.size(); i++) {
            SkillRule rule = pool.get(i);
            out.append(' ').append(rule.id()).append('@').append(rule.priority()).append('=');
            if (reasons[i] != Reason.READY) out.append(reasons[i]);
            else if (rule == selected) out.append("SELECTED");
            else out.append(rule.priority() < selected.priority() ? "PRIORITY" : "ROTATION");
        }
        return out.toString();
    }
}
