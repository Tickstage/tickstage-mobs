package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree;
import dev.tickstage.mobs.config.EventRule;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Per-actor rule state. Duplicate declarations intentionally have independent cooldowns. */
final class EventRules {
    private final List<EventRule> rules;
    private final long[] lastApplied;
    private long hits, failures;
    private String last = "-";

    EventRules(List<EventRule> rules) {
        this.rules = List.copyOf(rules);
        lastApplied = new long[rules.size()];
        reset();
    }

    void reset() {
        Arrays.fill(lastApplied, -1);
    }

    void apply(long tick, Set<String> events, double health, double distance, long combatTicks, Memory memory) {
        if (events.isEmpty()) return;
        for (int i = 0; i < rules.size(); i++) {
            EventRule rule = rules.get(i);
            if (!events.contains(rule.event())) continue;
            if (lastApplied[i] >= 0 && tick - lastApplied[i] < rule.cooldownTicks()) continue;
            if (!matches(rule, health, distance, combatTicks, memory)) continue;
            boolean applied = memory.apply(rule.actions());
            if (applied) {
                lastApplied[i] = tick;
                hits++;
            } else {
                failures++;
            }
            last = tick + "/" + i + "/" + rule.event() + (applied ? "/ok" : "/rejected");
        }
    }

    private static boolean matches(EventRule rule, double health, double distance, long combatTicks, Memory memory) {
        for (var condition : rule.conditions()) {
            double actual = switch (condition.field()) {
                case "health" -> health;
                case "distance" -> distance;
                case "combatTicks" -> combatTicks;
                default -> memory.read(condition.field());
            };
            if (!BehaviorTree.compare(actual, condition.op(), condition.value())) return false;
        }
        return true;
    }

    String trace() {
        return rules.isEmpty() ? "" : " ruleHits=" + hits + " ruleFailures=" + failures + " lastRule=" + last;
    }
}
