package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.config.SkillRule;
import dev.tickstage.mobs.config.CastSpec;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToLongFunction;

public final class SkillPlanner {
    private enum Reason { READY, CONDITION, DISTANCE, HEALTH, AFTER, WINDOW, INTERVAL, COOLDOWN, UNAVAILABLE }

    private final Map<Integer, String> cursor = new HashMap<>();
    private final Map<String, Long> releases = new HashMap<>();
    private String previous;
    private long previousTick;
    private List<SkillRule> pool = List.of();
    private Reason[] reasons = new Reason[0];
    private SkillRule selected;

    public SkillRule select(long tick, double distance, double healthFraction, List<SkillRule> rules,
                            ToLongFunction<String> cooldown) {
        return select(tick, distance, healthFraction, rules, cooldown, ignored -> Double.NaN);
    }

    public SkillRule select(long tick, double distance, double healthFraction, List<SkillRule> rules,
                            ToLongFunction<String> cooldown, java.util.function.ToDoubleFunction<String> facts) {
        if (tick < 0 || !Double.isFinite(distance) || distance < 0 ||
                !Double.isFinite(healthFraction) || healthFraction < 0 || healthFraction > 1)
            throw new IllegalArgumentException("Invalid skill observation");
        Objects.requireNonNull(cooldown, "cooldown");
        pool = List.copyOf(rules);
        if (reasons.length != pool.size()) reasons = new Reason[pool.size()];
        selected = null;
        for (int i = 0; i < pool.size(); i++) {
            SkillRule rule = pool.get(i);
            reasons[i] = check(rule, tick, distance, healthFraction, cooldown, facts);
            if (reasons[i] == Reason.READY && (selected == null || rule.priority() > selected.priority()))
                selected = rule;
        }
        if (selected == null) return null;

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

    private Reason check(SkillRule rule, long tick, double distance, double health, ToLongFunction<String> cooldown, java.util.function.ToDoubleFunction<String> facts) {
        if (distance < rule.minRange() || distance > rule.range()) return Reason.DISTANCE;
        if (health < rule.minHealth() || health > rule.maxHealth()) return Reason.HEALTH;
        if (!rule.after().isEmpty()) {
            if (!rule.after().equals(previous)) return Reason.AFTER;
            if (tick < previousTick || tick - previousTick > rule.windowTicks()) return Reason.WINDOW;
        }
        Long last = releases.get(rule.id());
        if (last != null && tick - last < rule.intervalTicks()) return Reason.INTERVAL;
        for (var c : rule.conditions()) {
            double value = switch (c.field()) {
                case "distance" -> distance;
                case "health" -> health;
                default -> facts.applyAsDouble(c.field());
            };
            if (!BehaviorTree.compare(value, c.op(), c.value())) return Reason.CONDITION;
        }
        long remaining = cooldown.applyAsLong(rule.id());
        return remaining < 0 ? Reason.UNAVAILABLE : remaining > 0 ? Reason.COOLDOWN : Reason.READY;
    }

    public void attempted(CastSpec cast) {
        if (!(cast instanceof SkillRule rule)) return;
        cursor.put(rule.priority(), rule.id());
    }

    public void released(CastSpec cast, long tick) {
        if (!(cast instanceof SkillRule rule)) return;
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
